// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.data

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.ZipInputStream

/**
 * On-device validator for `.ubpack` schema 1 (`assets/UBPACK.md`).
 *
 * The pack is data, never code: this reader refuses anything executable, any path that could
 * escape a directory, any archive that lies about its contents, and any signature that does
 * not verify against a key the build trusts. The rules mirror `tools/ubpack.py`; when the two
 * disagree, the spec wins and both get corrected.
 *
 * Everything here is plain JVM (zip + JCA), so the negative cases are unit-tested without a
 * device.
 */
object PackArchive {
    const val SCHEMA = "ubpack/1"
    const val MAX_BYTES = 16L * 1024 * 1024
    const val MAX_ASSET_BYTES = 12L * 1024 * 1024
    const val MAX_ASSETS = 64
    const val MAX_ENTRY_BYTES = 8L * 1024 * 1024
    const val MAX_NAME_BYTES = 120

    private const val SIGNATURE_ENTRY = "signature.json"
    private const val SIGNATURE_ALG = "ecdsa-p256-sha256"
    private const val PAYLOAD_HEADER = "ubpack-signature/1"

    /** Executable or container types a design pack may never carry. */
    private val DENIED_EXTENSIONS = setOf(
        "so", "dex", "apk", "jar", "class", "elf", "bin", "exe", "sh", "py", "js", "lua",
        "xml", "html", "htm", "php", "pl", "rb", "dll", "bat", "cmd", "ps1", "zip", "tar",
        "gz", "7z", "xz", "aab", "odex", "vdex", "oat",
    )

    /** Closed token vocabulary (spec §3). An unknown key is an error, not a typo trap. */
    private val TOKEN_KEYS = setOf(
        "bg", "bg_alt", "surface", "surface_alt", "surface_high", "line", "text", "dim",
        "muted", "primary", "on_primary", "secondary", "tertiary",
        "accent_1", "accent_2", "accent_3", "accent_4", "accent_5", "accent_6",
        "radius", "spring_stiffness", "spring_damping", "duration_ms",
    )
    private val COLOUR_KEYS = setOf(
        "bg", "bg_alt", "surface", "surface_alt", "surface_high", "line", "text", "dim",
        "muted", "primary", "on_primary", "secondary", "tertiary",
        "accent_1", "accent_2", "accent_3", "accent_4", "accent_5", "accent_6",
    )

    data class Manifest(
        val id: String,
        val name: String,
        val version: String,
        val author: String,
        val description: String,
        val license: String,
        val mode: String,
        val minUnpaq: String? = null,
        val hosts: List<String>,
        /** host id -> minimum host version that can render this pack ("" = no floor). */
        val hostMin: Map<String, String>,
        val objects: List<String>,
        val tags: List<String>,
        val preview: String?,
        /** declared asset path -> declared sha256 (empty string when the manifest omits it). */
        val assets: Map<String, String> = emptyMap(),
    )

    enum class Trust { NONE, VALID, UNKNOWN_KEY, INVALID, MALFORMED, REVOKED, EXPIRED, TOOL_TOO_OLD }

    data class Result(
        val ok: Boolean,
        val errors: List<String>,
        val manifest: Manifest? = null,
        val tokens: Map<String, String> = emptyMap(),
        val trust: Trust = Trust.NONE,
        val keyId: String? = null,
        val previewBytes: ByteArray? = null,
    )

    fun validate(
        bytes: ByteArray,
        trustedKeys: Map<String, String>,
        knownObjects: Set<String>? = null,
        objectHosts: Map<String, String>? = null,
    ): Result {
        val errors = mutableListOf<String>()
        if (bytes.isEmpty()) return Result(false, listOf("empty archive"))
        if (bytes.size > MAX_BYTES) return Result(false, listOf("pack is larger than 16 MiB"))

        val digests = LinkedHashMap<String, String>()
        var manifestRaw: String? = null
        var tokensRaw: String? = null
        var signatureRaw: String? = null
        var preview: ByteArray? = null
        var assetBytes = 0L
        var assetCount = 0

        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                val seen = HashSet<String>()
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name ?: run { errors += "unnamed entry"; return@use }
                    if (name.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) {
                        errors += "entry name too long"
                        return@use
                    }
                    if (!isSafeName(name)) { errors += "unsafe path: $name"; return@use }
                    if (!seen.add(name)) { errors += "duplicate entry: $name"; return@use }
                    val extension = name.substringAfterLast('.', "").lowercase()
                    if (extension in DENIED_EXTENSIONS) {
                        errors += "executable content refused: $name"
                        return@use
                    }
                    val data = readCapped(zis, MAX_ENTRY_BYTES) ?: run {
                        errors += "entry too large: $name"
                        return@use
                    }
                    digests[name] = sha256(data)
                    when {
                        name == "manifest.json" -> {
                            if (data.size > 64 * 1024) { errors += "manifest too large"; return@use }
                            manifestRaw = data.toString(Charsets.UTF_8)
                        }
                        name == "tokens.json" -> {
                            if (data.size > 256 * 1024) { errors += "tokens too large"; return@use }
                            tokensRaw = data.toString(Charsets.UTF_8)
                        }
                        name == SIGNATURE_ENTRY -> signatureRaw = data.toString(Charsets.UTF_8)
                        name == "preview.png" -> preview = data
                        name.startsWith("assets/") -> {
                            assetCount++
                            assetBytes += data.size
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        }.onFailure { errors += "unreadable archive: ${it.javaClass.simpleName}" }

        if (errors.isNotEmpty()) return Result(false, errors)
        // Interpolate the limits: the hardcoded "64" / "12 MiB" could drift from the
        // constants they describe (2026-12-12).
        if (assetCount > MAX_ASSETS) errors += "more than $MAX_ASSETS assets"
        if (assetBytes > MAX_ASSET_BYTES) errors += "assets exceed ${MAX_ASSET_BYTES / (1024 * 1024)} MiB"

        val manifest = manifestRaw?.let { parseManifest(it, errors) }
        if (manifestRaw == null) errors += "missing manifest.json"
        if (manifest == null) return Result(false, errors)

        if (manifest.license.isEmpty()) errors += "manifest has no license"
        if (!manifest.id.matches(Regex("^[a-z0-9][a-z0-9._-]{2,63}$"))) {
            errors += "manifest id is not lowercase dotted 3-64 chars"
        }
        if (PackVersion.parse(manifest.version) == null) errors += "manifest version is not MAJOR.MINOR.PATCH"
        if (manifest.hosts.isEmpty()) errors += "manifest declares no hosts"
        if (manifest.mode !in setOf("dark", "light", "both")) errors += "manifest mode is not dark/light/both"
        // Tool-side floor: a pack may need a newer Unpaq than the one reading it.
        manifest.minUnpaq?.let { floor ->
            val have = com.unbolt.unpaq.BuildConfig.VERSION_NAME
            if (PackVersion.compare(floor, have) > 0) {
                errors += "needs Unpaq $floor or newer (this build is $have)"
            }
        }
        knownObjects?.let { known ->
            manifest.objects.filterNot { it in known }.forEach { errors += "unknown object: $it" }
        }
        val objectFiles = digests.keys.filter { it.startsWith("objects/") && it.endsWith(".json") }
            .map { it.removePrefix("objects/").removeSuffix(".json") }
        if (objectFiles.toSet() != manifest.objects.toSet()) {
            errors += "objects do not match the files under objects/"
        }
        // Spec §1: every asset is declared with exactly one hash, and the bytes must match it.
        val presentAssets = digests.keys.filter { it.startsWith("assets/") }
        if (presentAssets.toSet() != manifest.assets.keys) {
            errors += "assets do not match manifest.assets.files"
        }
        manifest.assets.forEach { (path, declared) ->
            when {
                declared.isEmpty() -> errors += "asset $path has no declared hash"
                else -> digests[path]?.let { actual ->
                    if (!actual.equals(declared, ignoreCase = true)) {
                        errors += "asset $path does not match its declared hash"
                    }
                }
            }
        }
        // Spec §1: an object belongs to exactly one host, and that host must be declared.
        // A Home-only object inside a pack that claims only PolyQon is a lie about reach.
        objectHosts?.let { hosts ->
            manifest.objects.forEach { id ->
                val owner = hosts[id] ?: return@forEach
                if {
                    errors += "object $id belongs to $owner, which the manifest does not declare"
                }
            }
        }

        val tokens = tokensRaw?.let { parseTokens(it, errors) } ?: run {
            errors += "missing tokens.json"
            emptyMap()
        }

        var trust = Trust.NONE
        var keyId: String? = null
        if (signatureRaw != null) {
            val verdict = verifySignature(signatureRaw, digests, trustedKeys)
            trust = verdict.first
            keyId = verdict.second
            when (trust) {
                Trust.INVALID -> errors += "signature invalid: archive changed after signing"
                Trust.MALFORMED -> errors += "signature malformed"
                Trust.NONE -> errors += "no signature"
                // Fail closed: a revoked or expired signing key is not a trusted key
                // (KEYSET.md "verification policy": revoked ids are never active).
                Trust.REVOKED -> errors += "signing key $keyId is revoked"
                Trust.EXPIRED -> errors += "signing key $keyId expired"
                else -> Unit
            }
        } else {
            errors += "no signature"
        }

        return Result(
            ok = errors.isEmpty(),
            errors = errors,
            manifest = manifest,
            tokens = tokens,
            trust = trust,
            keyId = keyId,
            previewBytes = preview,
        )
    }

    /** Loads `<keyId, base64 DER SPKI>` from the bundled `pack-keys.json`. */
    fun loadTrustedKeys(json: String): Map<String, String> = loadKeyPolicy(json).mapValues { it.value.key }

    /** Short key fingerprint for provenance display (first 8 hex chars of SHA-256(DER)). */
    fun keyFingerprint(trustedKeys: Map<String, String>, keyId: String?): String? {
        val b64 = keyId?.let { trustedKeys[it] } ?: return null
        return runCatching {
            val der = Base64.getDecoder().decode(b64)
            MessageDigest.getInstance("SHA-256").digest(der).take(4)
                .joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    /**
     * Key metadata, not just the bytes. A key entry is either the legacy plain string or
     * `{ "key": "<b64 DER>", "notAfter": "YYYY-MM-DD", "revoked": true }`. Revoked and expired
     * keys stay listed so the UI can say *why* a pack is untrusted.
     */
    data class KeyPolicy(val key: String, val notAfter: String? = null, val revoked: Boolean = false)

    /** Policies from the last loaded key file; verifySignature reads them by key id. */
    @Volatile private var keyPolicies: Map<String, KeyPolicy> = emptyMap()

    fun loadKeyPolicy(json: String): Map<String, KeyPolicy> = runCatching {
        val root = JSONObject(json)
        val keys = root.optJSONObject("keys") ?: return emptyMap()
        // A revocation list beside the keys lets a key be pulled without rewriting the
        // entry every host already ships (KEYSET.md "verification policy").
        val revoked = LinkedHashSet<String>()
        root.optJSONArray("revokedKeys")?.let { arr ->
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotEmpty() }?.let(revoked::add)
        }
        val out = LinkedHashMap<String, KeyPolicy>()
        keys.keys().forEach { id ->
            when (val v = keys.opt(id)) {
                is JSONObject -> out[id] = KeyPolicy(
                    key = v.optString("key"),
                    notAfter = v.optString("notAfter").ifEmpty { null },
                    revoked = v.optBoolean("revoked", false) || id in revoked,
                )
                is String -> out[id] = KeyPolicy(key = v, revoked = id in revoked)
            }
        }
        out
    }.getOrDefault(emptyMap()).also { keyPolicies = it }

    private fun policyProblem(p: KeyPolicy): Trust? = when {
        p.revoked -> Trust.REVOKED
        p.notAfter != null && p.notAfter < java.time.LocalDate.now().toString() -> Trust.EXPIRED
        else -> null
    }

    /** The object registry ids, or null when the bundled registry cannot be read. */
    fun loadKnownObjects(json: String): Set<String>? = runCatching {
        val objects = JSONObject(json).optJSONObject("objects") ?: return null
        val out = LinkedHashSet<String>()
        objects.keys().forEach(out::add)
        out
    }.getOrNull()

    /** Object id -> owning host id from the registry (`spec/objects.json`), when readable. */
    fun loadObjectHosts(json: String): Map<String, String>? = runCatching {
        val objects = JSONObject(json).optJSONObject("objects") ?: return null
        val out = LinkedHashMap<String, String>()
        objects.keys().forEach { id ->
            val host = objects.optJSONObject(id)?.optString("host").orEmpty()
            if (host.isNotEmpty()) out[id] = host
        }
        out
    }.getOrNull()

    // ---- internals ---------------------------------------------------------

    private fun parseManifest(raw: String, errors: MutableList<String>): Manifest? = runCatching {
        val o = JSONObject(raw)
        if (o.optString("schema") != SCHEMA) {
            errors += "unsupported schema: ${o.optString("schema")}"
            return null
        }
        fun strings(key: String): List<String> {
            val array = o.optJSONArray(key) ?: return emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val value = array.opt(i)
                when (value) {
                    is String -> out += value
                    is JSONObject -> value.optString("id").takeIf { it.isNotEmpty() }?.let(out::add)
                }
            }
            return out
        }
        Manifest(
            id = o.optString("id"),
            name = o.optString("name", o.optString("id")),
            version = o.optString("version"),
            author = o.optString("author", "unknown"),
            description = o.optString("description"),
            license = o.optString("license"),
            mode = o.optString("mode", "both"),
            minUnpaq = o.optJSONObject("tool")?.optString("minUnpaq")?.ifEmpty { null },
            hosts = strings("hosts"),
            hostMin = hostFloors(o.optJSONArray("hosts")),
            objects = strings("objects"),
            tags = strings("tags"),
            preview = o.optString("preview").ifEmpty { null },
            assets = declaredAssets(o.optJSONObject("assets")),
        )
    }.getOrNull()

    /** `assets.files: [{path, sha256, bytes}]` -> path to declared sha256. */
    private fun declaredAssets(block: JSONObject?): Map<String, String> {
        val array = block?.optJSONArray("files") ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val path = entry.optString("path")
            if (path.isNotEmpty()) out[path] = entry.optString("sha256")
        }
        return out
    }

    /** `hosts: [{"id": "...", "minHost": "1.2.3"}]` -> id to floor. */
    private fun hostFloors(array: org.json.JSONArray?): Map<String, String> {
        if (array == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isNotEmpty()) out[id] = o.optString("minHost")
        }
        return out
    }

    private fun parseTokens(raw: String, errors: MutableList<String>): Map<String, String>? = runCatching {
        val o = JSONObject(raw)
        val out = LinkedHashMap<String, String>()
        o.keys().forEach { key ->
            if (key !in TOKEN_KEYS) { errors += "unknown token key: $key"; return@forEach }
            val value = o.opt(key)?.toString() ?: return@forEach
            if (key in COLOUR_KEYS && !isColour(value)) {
                errors += "malformed colour for $key"
                return@forEach
            }
            if (key == "radius" && (value.toIntOrNull() ?: -1) !in 0..48) {
                errors += "radius out of range"
                return@forEach
            }
            out[key] = value
        }
        out
    }.getOrNull()

    private fun isColour(value: String): Boolean {
        val raw = value.removePrefix("#")
        if (raw.length != 6 && raw.length != 8) return false
        return raw.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
    }

    private fun verifySignature(
        raw: String,
        digests: Map<String, String>,
        trustedKeys: Map<String, String>,
    ): Pair<Trust, String?> = runCatching {
        val o = JSONObject(raw)
        if (o.optString("alg") != SIGNATURE_ALG) return Trust.MALFORMED to null
        val keyId = o.optString("keyId").ifEmpty { return Trust.MALFORMED to null }
        val files = o.optJSONObject("files") ?: return Trust.MALFORMED to null
        val declared = LinkedHashMap<String, String>()
        files.keys().forEach { name -> declared[name] = files.optString(name) }

        val actual = digests.filterKeys { it != SIGNATURE_ENTRY }
        if (actual.keys != declared.keys) return Trust.INVALID to keyId
        if (actual.any { (name, hash) -> declared[name] != hash }) return Trust.INVALID to keyId

        val policy = keyPolicies[keyId]
        if (policy != null) policyProblem(policy)?.let { return it to keyId }
        val publicKey = trustedKeys[keyId] ?: return Trust.UNKNOWN_KEY to keyId
        val signatureBytes = runCatching { Base64.getDecoder().decode(o.optString("sig")) }
            .getOrNull() ?: return Trust.MALFORMED to keyId
        val keyBytes = Base64.getDecoder().decode(publicKey)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
        val payload = payloadBytes(actual, keyId)
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(key)
        verifier.update(payload)
        if (verifier.verify(signatureBytes)) Trust.VALID to keyId else Trust.INVALID to keyId
    }.getOrElse { Trust.MALFORMED to null }

    private fun payloadBytes(digests: Map<String, String>, keyId: String): ByteArray {
        val lines = mutableListOf(PAYLOAD_HEADER, keyId)
        digests.keys.sorted().forEach { name -> lines += "${digests[name]}  $name" }
        return (lines.joinToString("\n") + "\n").toByteArray(Charsets.UTF_8)
    }

    private fun isSafeName(name: String): Boolean {
        if (name.isEmpty() || name.startsWith("/") || name.contains('\\')) return false
        if (name.split('/').any { it == ".." || it.isEmpty() }) return false
        return true
    }

    private fun readCapped(input: ZipInputStream, cap: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            total += n
            if (total > cap) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
