// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.data

import android.content.Context
import com.unbolt.unpaq.BuildConfig
import com.unbolt.unpaq.SuiteLink
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The store: catalogue in, validated packs on disk, one tap to hand a pack to the host apps.
 *
 * The catalogue is read from the suite site with the bundled snapshot as the offline fallback,
 * so the first launch always shows real content. A download is only kept when its SHA-256
 * matches the catalogue row and the archive validates — the catalogue is a claim, the bytes are
 * the proof.
 */
class StoreRepository(private val context: Context) {

    data class InstalledPack(
        val id: String,
        val name: String,
        val version: String,
        val author: String,
        val license: String,
        val description: String,
        val hosts: List<String>,
        val hostMin: Map<String, String>,
        val objects: Int,
        val trust: PackArchive.Trust,
        val keyId: String?,
        val file: File,
        val installedAt: Long,
        val tokens: Map<String, String>,
        val keyFingerprint: String? = null,
    ) {
        val badge: String
            get() = when (trust) {
                PackArchive.Trust.VALID -> buildString {
                    append("verified")
                    if (!keyId.isNullOrBlank()) append(" · ").append(keyId)
                    if (!keyFingerprint.isNullOrBlank()) append(" · ").append(keyFingerprint)
                }
                PackArchive.Trust.UNKNOWN_KEY -> "unverified key" + if (keyId.isNullOrBlank()) "" else " · $keyId"
                PackArchive.Trust.INVALID -> "tampered"
                PackArchive.Trust.MALFORMED -> "malformed signature"
                PackArchive.Trust.NONE -> "unsigned"
                PackArchive.Trust.REVOKED -> "signing key revoked"
                PackArchive.Trust.EXPIRED -> "signing key expired"
                PackArchive.Trust.TOOL_TOO_OLD -> "needs a newer Unpaq"
            }
    }

    sealed class InstallResult {
        data class Ok(val pack: InstalledPack) : InstallResult()
        data class Rejected(val errors: List<String>) : InstallResult()
        data class Offline(val detail: String) : InstallResult()
    }

    private val dir: File get() = File(context.filesDir, "packs").apply { if (!isDirectory) mkdirs() }
    private val hostsCache = mutableMapOf<String, Set<String>>()
    private val hostsMinCache = mutableMapOf<String, String>()

    // Parsed once: these were re-read from assets on every installed()/catalogue() call, which
    // put a JSON parse on the main thread for every refresh.
    private val keys: Map<String, String> by lazy {
        runCatching {
            PackArchive.loadTrustedKeys(context.assets.open("pack-keys.json").bufferedReader().use { it.readText() })
        }.getOrDefault(emptyMap())
    }
    private val registryObjects: Set<String>? by lazy { registryJson()?.let(PackArchive::loadKnownObjects) }
    private val registryObjectHosts: Map<String, String>? by lazy { registryJson()?.let(PackArchive::loadObjectHosts) }

    private fun registryJson(): String? = runCatching {
        context.assets.open("objects.json").bufferedReader().use { it.readText() }
    }.getOrNull()

    fun trustedKeys(): Map<String, String> = keys

    fun keyFingerprint(keyId: String?): String? =
        PackArchive.keyFingerprint(keys, keyId)

    private fun knownObjects(): Set<String>? = registryObjects

    private fun objectHosts(): Map<String, String>? = registryObjectHosts

    // ---- catalogue ---------------------------------------------------------

    /** Where a fetched remote catalogue is kept between calls. */
    @Volatile private var remoteCatalogue: Catalogue? = null

    /**
     * The store's catalogue: the bundled one, merged with a previously fetched remote.
     *
     * The network is never awaited here. A phone with no signal used to sit on
     * "Reading the catalogue" until the HTTP timeouts expired (seen on an offline
     * emulator, 2026-12-07); now the bundled rows render immediately and
     * [refreshCatalogue] adds the published list when it answers.
     */
    suspend fun catalogue(): Catalogue? {
        val trusted = keys
        val bundled = runCatching {
            Catalogue.parse(context.assets.open("catalogue.json").bufferedReader().use { it.readText() }, trusted)
        }.onFailure { android.util.Log.w("UnpaqCatalogue", "bundled catalogue rejected", it) }
            .getOrNull()
        val cached = remoteCatalogue
        if (bundled == null) return cached ?: refreshCatalogue()
        if (cached == null) return bundled
        val byId = LinkedHashMap<String, PackEntry>()
        bundled.packs.forEach { byId[it.id] = it }
        cached.packs.forEach { byId[it.id] = it }
        return Catalogue(
            schema = cached.schema,
            updated = cached.updated,
            signers = bundled.signers + cached.signers,
            packs = byId.values.toList(),
        )
    }

    /** Fetches and caches the published catalogue; null when the network cannot answer. */
    suspend fun refreshCatalogue(): Catalogue? {
        val fetched = runCatching {
            httpGet(BuildConfig.PACK_BASE_URL + "catalogue.json", MAX_CATALOGUE_BYTES)
        }.getOrNull()?.let { Catalogue.parse(it.toString(Charsets.UTF_8), keys) }
        if (fetched != null) remoteCatalogue = fetched
        return fetched
    }

    // ---- library -----------------------------------------------------------

    fun installed(): List<InstalledPack> = runCatching {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".ubpack") }
            ?.mapNotNull { file ->
                // One unreadable file must never empty the whole library: a stray root-owned
                // archive in the store made every pack disappear and made a successful import
                // report "pack wrote but did not read back" (2026-12-07).
                val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@mapNotNull null
                val result = runCatching {
                    PackArchive.validate(bytes, keys, knownObjects(), objectHosts())
                }.getOrNull() ?: return@mapNotNull null
                val manifest = result.manifest ?: return@mapNotNull null
                InstalledPack(
                    id = manifest.id,
                    name = manifest.name,
                    version = manifest.version,
                    author = manifest.author,
                    license = manifest.license,
                    description = manifest.description,
                    hosts = manifest.hosts,
                    hostMin = manifest.hostMin,
                    objects = manifest.objects.size,
                    trust = result.trust,
                    keyId = result.keyId,
                    file = file,
                    installedAt = file.lastModified(),
                    tokens = result.tokens,
                    keyFingerprint = PackArchive.keyFingerprint(keys, result.keyId),
                )
            }
            ?.sortedByDescending { it.installedAt }
            ?: emptyList()
    }.getOrDefault(emptyList())

    /** Min host version floor for [entry] targeting [hostId], or "" when unknown. Read from the bundled pack manifest. */
    fun minHostFor(entry: PackEntry, hostId: String): String = hostsMinCache.getOrPut(entry.id + "|" + hostId) {
        runCatching {
            context.assets.open("packs/${entry.file}").use { it.readBytes() }
        }.getOrNull()?.let { bytes ->
            PackArchive.validate(bytes, keys, knownObjects(), objectHosts()).manifest?.hostMin?.get(hostId) ?: ""
        } ?: ""
    }

    fun isInstalled(id: String): Boolean = installed().any { it.id == id }

    /** Host ids this catalogue entry targets. Resolved from installed/bundled pack manifest; empty if unknown. */
    fun hostsFor(entry: PackEntry): Set<String> = hostsCache.getOrPut(entry.id) {
        installed().firstOrNull { it.id == entry.id }?.hosts?.toSet()
            ?: runCatching {
                context.assets.open("packs/${entry.file}").use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                PackArchive.validate(bytes, keys, knownObjects(), objectHosts()).manifest?.hosts?.toSet()
            } ?: emptySet()
    }

    /** Installs bytes that are already in memory (a share, or a verified download). */
    fun install(bytes: ByteArray): InstallResult {
        val result = PackArchive.validate(bytes, keys, knownObjects(), objectHosts())
        if (!result.ok) return InstallResult.Rejected(result.errors)
        val manifest = result.manifest ?: return InstallResult.Rejected(listOf("missing manifest"))
        if (result.trust == PackArchive.Trust.INVALID) {
            return InstallResult.Rejected(listOf("signature invalid: archive changed after signing"))
        }
        return runCatching {
            val safeId = manifest.id.replace(Regex("[^a-z0-9._-]"), "_")
            val target = File(dir, "$safeId.ubpack")
            val temp = File(dir, "$safeId.ubpack.tmp")
            temp.writeBytes(bytes)
            replace(temp, target)
            val pack = installed().firstOrNull { it.id == manifest.id }
                ?: return InstallResult.Rejected(listOf("pack wrote but did not read back"))
            SuiteLink.announce(context, SuiteLink.ACTION_PACK_INSTALLED, manifest.id, manifest.hosts.firstOrNull().orEmpty())
            InstallResult.Ok(pack)
        }.getOrElse { InstallResult.Rejected(listOf("write failed: ${it.javaClass.simpleName}")) }
    }

    /**
     * Replaces [target] with [temp] without a window where neither exists. A failed replace keeps
     * the previous pack: an update that cannot be written must not delete a working one.
     */
    private fun replace(temp: File, target: File) {
        val moved = runCatching {
            java.nio.file.Files.move(
                temp.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            )
        }.isSuccess
        if (moved) return
        // Some filesystems refuse ATOMIC_MOVE across rename targets; fall back to delete+rename
        // but only after the temp file is complete on disk.
        if (target.exists() && !target.delete()) error("could not replace the previous pack")
        if (!temp.renameTo(target)) error("could not write the pack")
    }

    fun delete(pack: InstalledPack): Boolean = runCatching { pack.file.delete() }.getOrDefault(false)

    /** Hands the stored archive to [hosts] (default: every installed host). Empty = nobody. */
    fun apply(pack: InstalledPack, hosts: List<SuiteLink.Host> = SuiteLink.installedHosts(context)): List<SuiteLink.Host> {
        val accepted = mutableListOf<SuiteLink.Host>()
        hosts.forEach { host ->
            if (SuiteLink.sendTo(context, pack.file, host)) accepted += host
        }
        // No PACK_APPLIED here: that receipt belongs to the host, which is the only party that
        // knows the pack rendered (spec §5, `hostApplyReceiptAction`). Unpaq announces only its
        // own PACK_INSTALLED.
        return accepted
    }

    // ---- download ----------------------------------------------------------

    /** Downloads one catalogue row, checks the advertised hash, then installs it. */
    suspend fun download(entry: PackEntry): InstallResult {
        // Prefer a bundled asset (ships offline, no network) only while it still matches the
        // catalogue row. A snapshot that has been superseded must not block the install.
        val bundled = runCatching {
            context.assets.open("packs/${entry.file}").use { it.readBytes() }
        }.getOrNull()
        if (bundled != null && mismatch(entry, bundled) == null) return install(bundled)

        var offline: String? = null
        val remote = runCatching { httpGet(BuildConfig.PACK_BASE_URL + entry.file, PackArchive.MAX_BYTES) }
            .onFailure { offline = it.javaClass.simpleName }
            .getOrNull()
        val bytes = remote ?: return when {
            bundled != null -> InstallResult.Rejected(
                listOf((mismatch(entry, bundled) ?: "bundled pack does not match the catalogue") +
                    " — and the download is unavailable"),
            )
            else -> InstallResult.Offline(offline ?: "unknown")
        }
        mismatch(entry, bytes)?.let { return InstallResult.Rejected(listOf(it)) }
        return install(bytes)
    }

    /** Catalogue claim vs the bytes on hand; null when they agree. */
    private fun mismatch(entry: PackEntry, bytes: ByteArray): String? {
        val actual = PackArchive.sha256(bytes)
        if (entry.sha256.isNotEmpty() && !actual.equals(entry.sha256, ignoreCase = true)) {
            return "hash mismatch: catalogue says ${entry.sha256.take(12)}…, file is ${actual.take(12)}…"
        }
        if (entry.bytes > 0 && bytes.size.toLong() != entry.bytes) {
            return "size mismatch: catalogue says ${entry.bytes} bytes, file is ${bytes.size}"
        }
        return null
    }

    private fun httpGet(url: String, cap: Long): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            // Short and bounded: the bundled catalogue is the offline answer, so a slow
            // or absent network must not hold the store on "Reading the catalogue"
            // (seen on a networkless emulator, 2026-12-07).
            connectTimeout = 4_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("Accept", "*/*")
        }
        try {
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            val out = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    total += n
                    if (total > cap) error("response larger than cap")
                    out.write(buffer, 0, n)
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val MAX_CATALOGUE_BYTES = 512L * 1024
    }
}
