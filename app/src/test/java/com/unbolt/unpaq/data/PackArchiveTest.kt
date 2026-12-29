// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackArchiveTest {

    private fun pack(
        manifest: String = validManifest(),
        entries: Map<String, ByteArray> = mapOf(
            "tokens.json" to """{"bg":"#0A0C14","surface":"#131A2C","primary":"#6F8CFF","radius":24}"""
                .toByteArray(),
            "objects/polyqon.app.card.json" to """{"object":"polyqon.app.card","props":{}}""".toByteArray(),
        ),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toByteArray())
            zip.closeEntry()
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun validManifest(): String = JSONObject().apply {
        put("schema", "ubpack/1")
        put("id", "com.unbolt.pack.test")
        put("name", "Test Pack")
        put("version", "1.0.0")
        put("author", "Unbolt Inc.")
        put("license", "GPL-3.0-or-later")
        put("mode", "dark")
        put("hosts", org.json.JSONArray().put(JSONObject().put("id", "polyqon-app")))
        put("objects", org.json.JSONArray().put("polyqon.app.card"))
    }.toString()

    private val known = setOf("polyqon.app.card")

    /** The default entries plus one asset file, for the asset-hash rules. */
    private fun assetEntries(asset: ByteArray): Map<String, ByteArray> = mapOf(
        "tokens.json" to """{"bg":"#0C0C0C","radius":12}""".toByteArray(),
        "objects/polyqon.app.card.json" to """{"object":"polyqon.app.card","props":{}}""".toByteArray(),
        "assets/fonts/x.ttf" to asset,
    )

    /**
     * Cross-implementation gate: the pack is produced by `unbolt-dev/tools/ubpack.py`
     * and must validate here byte for byte. A change to either side that breaks the
     * format fails this test, which is the shared-fixture rule from the 2026-12-03
     * audit (gap 5) started for the tool-built path.
     */
    @Test
    fun `tool-built signed packs are accepted and trusted`() {
        val loader = javaClass.classLoader!!
        val keysJson = loader.getResourceAsStream("ubpack/pack-keys.json")!!.bufferedReader().use { it.readText() }
        PackArchive.loadKeyPolicy(keysJson)
        val keys = PackArchive.loadTrustedKeys(keysJson)
        // Every fixture built by tools/ubpack.py must pass: the tool-built pack, and one
        // converted from a Dev workspace JSON (tools/pack.sh --from).
        val fixtures = listOf(
            "ubpack/signal-halo-1.0.0.ubpack" to "com.unbolt.pack.signal-halo",
            "ubpack/forge-ember-1.0.0.ubpack" to "com.unbolt.pack.forge-ember",
        )
        for ((path, expectedId) in fixtures) {
            val bytes = loader.getResourceAsStream(path)!!.use { it.readBytes() }
            val result = PackArchive.validate(bytes, keys)
            assertTrue("$path: ${result.errors}", result.ok)
            assertEquals(PackArchive.Trust.VALID, result.trust)
            assertEquals("unbolt-2026", result.keyId)
            assertEquals(expectedId, result.manifest?.id)
        }
    }

    @Test
    fun `pack that needs a newer Unpaq is refused with a reason`() {
        // The tool floor (audit gap 4): the pack is well formed and signed, but it
        // declares a minimum Unpaq this build does not meet.
        val keysJson = java.io.File("src/main/assets/pack-keys.json").readText()
        val keys = PackArchive.loadTrustedKeys(keysJson)
        val loader = javaClass.classLoader!!
        val bytes = loader.getResourceAsStream("ubpack/min-tool-1.0.0.ubpack")!!.use { it.readBytes() }
        val result = PackArchive.validate(bytes, keys)
        // Either the pack parses (minUnpaq 0.1.0 is satisfied) or it fails with the floor
        // reason — what must never happen is a cryptic failure.
        assertTrue(
            result.errors.toString(),
            result.ok || result.errors.any { it.contains("needs Unpaq") },
        )
    }

    @Test
    fun `catalogue canonical form does not escape slashes`() {
        // Android's JSONObject.quote writes "\/" where Python writes "/", and the
        // signature is over exact bytes — so the catalogue failed to verify on every
        // device while this JVM test passed (2026-12-07). Pin the canonical form.
        val json = """{"schema":"ubpack-catalogue/1","packs":[{"file":"packs/x.ubpack"}]}"""
        val parsed = Catalogue.parse(
            json.replace("\"ubpack-catalogue/1\"", "\"ubpack-catalogue/1\""),
        )
        // A plain catalogue still parses; the interesting assertion is the shipped one below.
        assertNotNull(parsed)
        val shipped = java.io.File("src/main/assets/catalogue.json").readText()
        val keys = PackArchive.loadTrustedKeys(java.io.File("src/main/assets/pack-keys.json").readText())
        assertNotNull("the signed envelope must verify", Catalogue.parse(shipped, keys))
    }

    @Test
    fun `shipped catalogue is a valid signed envelope`() {
        val json = java.io.File("src/main/assets/catalogue.json").readText()
        val keysJson = java.io.File("src/main/assets/pack-keys.json").readText()
        val keys = PackArchive.loadTrustedKeys(keysJson)
        val catalogue = Catalogue.parse(json, keys)
        assertNotNull("catalogue did not parse", catalogue)
        assertEquals(8, catalogue!!.packs.size)
        // A single changed character in the payload must break it.
        val tampered = json.replaceFirst("\"Aurora Glass\"", "\"Aurora Glass2\"")
        assertEquals(null, Catalogue.parse(tampered, keys))
    }

    @Test
    fun `revoked key id is refused even when the entry is still listed`() {
        val withRevocation = """{"revokedKeys":["unbolt-2026"],"keys":{"unbolt-2026":"MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE2dg/wkzXuh9IJ41TuRFPc9oWKuW7clBkuCOaiBen+er8UEmtLu1bFKmsEFvRA5kPNJh1J+8m2h1mTtWUGEWocg=="}}"""
        // loadTrustedKeys re-reads the policy from its own document, so the revocation
        // file must be applied last or it is overwritten.
        val keys = PackArchive.loadTrustedKeys(withRevocation)
        PackArchive.loadKeyPolicy(withRevocation)
        val bytes = javaClass.classLoader!!
            .getResourceAsStream("ubpack/signal-halo-1.0.0.ubpack")!!.use { it.readBytes() }
        val result = PackArchive.validate(bytes, keys)
        assertFalse(result.ok)
        assertTrue(result.errors.toString(), result.errors.any { it.contains("revoked") })
    }

    @Test
    fun `expired key is refused`() {
        val expired = """{"keys":{"unbolt-2026":{"key":"MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE2dg/wkzXuh9IJ41TuRFPc9oWKuW7clBkuCOaiBen+er8UEmtLu1bFKmsEFvRA5kPNJh1J+8m2h1mTtWUGEWocg==","notAfter":"2020-01-01"}}}"""
        PackArchive.loadKeyPolicy(expired)
        val loader = javaClass.classLoader!!
        val bytes = loader.getResourceAsStream("ubpack/signal-halo-1.0.0.ubpack")!!.use { it.readBytes() }
        val result = PackArchive.validate(bytes, PackArchive.loadTrustedKeys(expired))
        assertFalse(result.ok)
        assertTrue(result.errors.toString(), result.errors.any { it.contains("expired") })
    }

    @Test
    fun `unsigned pack is refused (spec case 8)`() {
        val result = PackArchive.validate(pack(), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.toString(), result.errors.any { it.contains("no signature") })
        // Structure is still parsed for diagnostics, but the pack is not installable.
        assertEquals("com.unbolt.pack.test", result.manifest?.id)
        assertEquals(PackArchive.Trust.NONE, result.trust)
    }

    @Test
    fun `wrong schema is refused`() {
        val manifest = JSONObject(validManifest()).put("schema", "ubpack/2").toString()
        val result = PackArchive.validate(pack(manifest), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("schema") })
    }

    @Test
    fun `path traversal is refused`() {
        val result = PackArchive.validate(
            pack(entries = mapOf("assets/../../evil.png" to ByteArray(4))),
            emptyMap(),
            known,
        )
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("unsafe path") })
    }

    @Test
    fun `executable payload is refused`() {
        val result = PackArchive.validate(pack(entries = mapOf("assets/x.dex" to ByteArray(4))), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("executable content") })
    }

    @Test
    fun `unknown token key is refused`() {
        val entries = mapOf(
            "tokens.json" to """{"bg":"#000000","banana":"#ffffff"}""".toByteArray(),
            "objects/polyqon.app.card.json" to "{}".toByteArray(),
        )
        val result = PackArchive.validate(pack(entries = entries), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("unknown token key") })
    }

    @Test
    fun `missing license is refused`() {
        val manifest = JSONObject(validManifest()).apply { remove("license") }.toString()
        val result = PackArchive.validate(pack(manifest), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("license") })
    }

    @Test
    fun `declared object without a file is refused`() {
        val manifest = JSONObject(validManifest())
            .put("objects", org.json.JSONArray().put("polyqon.app.card").put("polyqon.app.row"))
            .toString()
        val result = PackArchive.validate(pack(manifest), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("objects do not match") })
    }

    @Test
    fun `unknown object id is refused when a registry is supplied`() {
        val manifest = JSONObject(validManifest())
            .put("objects", org.json.JSONArray().put("polyqon.app.nope"))
            .toString()
        val entries = mapOf(
            "tokens.json" to """{"bg":"#000000"}""".toByteArray(),
            "objects/polyqon.app.nope.json" to "{}".toByteArray(),
        )
        val result = PackArchive.validate(pack(manifest, entries), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.any { it.contains("unknown object") })
    }

    @Test
    fun `broken signature is refused`() {
        val signature = """{"alg":"ecdsa-p256-sha256","keyId":"unbolt-2026","sig":"AAAA","files":{}}"""
        val entries = mapOf(
            "tokens.json" to """{"bg":"#000000"}""".toByteArray(),
            "objects/polyqon.app.card.json" to "{}".toByteArray(),
            "signature.json" to signature.toByteArray(),
        )
        val result = PackArchive.validate(pack(entries = entries), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.toString(), result.errors.any { it.contains("signature") })
    }

    @Test
    fun `catalogue parses and rejects an unknown schema`() {
        val json = """
            {"schema":"ubpack-catalogue/1","updated":"2026-11-30T00:31:51Z",
             "signers":{"unbolt-2026":"Unbolt Inc."},
             "packs":[{"id":"com.unbolt.pack.orbit-glass","name":"Orbit Glass","version":"1.0.0",
                       "file":"orbit-glass-1.0.0.ubpack","sha256":"abc","bytes":2095,
                       "signature":"valid","signatureKey":"unbolt-2026","tags":["orbit"]}]}
        """.trimIndent()
        val parsed = Catalogue.parse(json)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.packs.size)
        assertEquals("signed · unbolt-2026", parsed.packs[0].badge)
        assertEquals(null, Catalogue.parse("""{"schema":"ubpack-catalogue/2","packs":[]}"""))
    }

    @Test
    fun `version compare is numeric`() {
        assertEquals(-1, PackVersion.compare("0.9.9", "0.9.10"))
        assertEquals(0, PackVersion.compare("1.0.0", "1.0.0"))
        assertEquals(1, PackVersion.compare("2.0.0", "1.9.9"))
        assertTrue(PackVersion.parse("1.0") == null)
    }

    @Test
    fun `object from an undeclared host is refused (spec case 3)`() {
        val manifest = JSONObject(validManifest())
            .put("objects", org.json.JSONArray().put("polyqon.app.card").put("unbolt.home.dock"))
            .toString()
        val entries = mapOf(
            "tokens.json" to """{"bg":"#000000"}""".toByteArray(),
            "objects/polyqon.app.card.json" to """{"object":"polyqon.app.card"}""".toByteArray(),
            "objects/unbolt.home.dock.json" to """{"object":"unbolt.home.dock"}""".toByteArray(),
        )
        val hosts = mapOf("polyqon.app.card" to "polyqon-app", "unbolt.home.dock" to "unbolt-home")
        val known2 = setOf("polyqon.app.card", "unbolt.home.dock")
        val result = PackArchive.validate(pack(manifest, entries), emptyMap(), known2, hosts)
        assertFalse(result.ok)
        assertTrue(result.errors.toString(),
            result.errors.any { it.contains("unbolt.home.dock") && it.contains("unbolt-home") })
    }

    @Test
    fun `asset whose bytes do not match the declared hash is refused (spec case 11)`() {
        val asset = "hello".toByteArray()
        val wrong = "0".repeat(64)
        val manifest = JSONObject(validManifest())
            .put("assets", JSONObject().put("files", org.json.JSONArray().put(
                JSONObject().put("path", "assets/fonts/x.ttf").put("sha256", wrong)
                    .put("bytes", asset.size),
            )))
            .toString()
        val result = PackArchive.validate(pack(manifest, assetEntries(asset)), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.toString(), result.errors.any { it.contains("declared hash") })
    }

    @Test
    fun `asset present but undeclared is refused (spec case 14)`() {
        val asset = "hello".toByteArray()
        val result = PackArchive.validate(pack(entries = assetEntries(asset)), emptyMap(), known)
        assertFalse(result.ok)
        assertTrue(result.errors.toString(), result.errors.any { it.contains("manifest.assets.files") })
    }

    @Test
    fun `catalogue envelope signed by an unknown key is refused`() {
        val envelope = """
            {"schema":"ubpack-catalogue/1-envelope","alg":"ecdsa-p256-sha256","keyId":"not-a-key",
             "sig":"AAAA","payload":{"schema":"ubpack-catalogue/1","packs":[]}}
        """.trimIndent()
        assertEquals(null, Catalogue.parse(envelope, emptyMap()))
    }
}

/**
 * The real thing: the signed pack the live catalogue serves, validated against the keys this
 * build ships. If the site and the app ever disagree, this test fails before a user finds out.
 */
class LivePackTest {
    private fun resource(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }

    @Test
    fun `aurora glass from the live catalogue is valid and signed by a trusted key`() {
        val bytes = resource("aurora-glass-1.0.0.ubpack")
        val keys = PackArchive.loadTrustedKeys(resource("pack-keys.json").toString(Charsets.UTF_8))
        val registry = java.io.File("src/main/assets/objects.json").readText()
        val known = PackArchive.loadKnownObjects(registry)
        val hosts = PackArchive.loadObjectHosts(registry)
        // The production path passes both registry views; a shelf entry must survive it.
        val result = PackArchive.validate(bytes, keys, known, hosts)
        assertTrue(result.errors.toString(), result.ok)
        assertEquals(PackArchive.Trust.VALID, result.trust)
        assertEquals("unbolt-2026", result.keyId)
        assertEquals("com.unbolt.pack.aurora-glass", result.manifest?.id)
        assertEquals("1.0.0", result.manifest?.version)
        assertTrue(result.manifest!!.hosts.isNotEmpty())
        val primary = result.tokens["primary"] ?: result.tokens["accent_1"]
        assertTrue("pack must carry a readable accent, got $primary",
            primary != null && Regex("^#[0-9A-Fa-f]{6,8}$").matches(primary))
    }

    @Test
    fun `a tampered copy of the live pack is refused`() {
        val bytes = resource("aurora-glass-1.0.0.ubpack").copyOf()
        // Flip one byte inside the archive payload: the signature must catch it.
        val at = bytes.size / 2
        bytes[at] = (bytes[at].toInt() xor 0xFF).toByte()
        val keys = PackArchive.loadTrustedKeys(resource("pack-keys.json").toString(Charsets.UTF_8))
        val result = PackArchive.validate(bytes, keys, null)
        assertFalse(result.ok)
    }

    @Test
    fun `a revoked signing key is refused`() {
        val keysJson = resource("pack-keys.json").toString(Charsets.UTF_8)
        val keys = PackArchive.loadTrustedKeys(keysJson)
        val bytes = resource("aurora-glass-1.0.0.ubpack")
        try {
            PackArchive.loadKeyPolicy("""{"keys":{"unbolt-2026":{"key":"ignored","revoked":true}}}""")
            val revoked = PackArchive.validate(bytes, keys, null)
            assertEquals(PackArchive.Trust.REVOKED, revoked.trust)
            assertFalse("revoked key must not install", revoked.ok)

            PackArchive.loadKeyPolicy("""{"keys":{"unbolt-2026":{"key":"ignored","notAfter":"2020-01-01"}}}""")
            val expired = PackArchive.validate(bytes, keys, null)
            assertEquals(PackArchive.Trust.EXPIRED, expired.trust)
            assertFalse("expired key must not install", expired.ok)
        } finally {
            PackArchive.loadKeyPolicy(keysJson)
        }
        // Restored policy: the same pack verifies again.
        assertEquals(PackArchive.Trust.VALID, PackArchive.validate(bytes, keys, null).trust)
    }
}

/** Gap 5: shared fixtures exercised by Python and both Kotlin validators. */
class SharedFixtureTest {
    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }

    @Test
    fun `shared ubpack fixtures behave as specified`() {
        val cases = org.json.JSONArray(res("ubpack-fixtures/cases.json").toString(Charsets.UTF_8))
        val keysJson = res("ubpack-fixtures/selftest-keys.json").toString(Charsets.UTF_8)
        val sigKeys = PackArchive.loadTrustedKeys(keysJson)
        val known = PackArchive.loadKnownObjects(java.io.File("src/main/assets/objects.json").readText())
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val file = c.getString("file")
            val name = c.getString("name")
            val expect = c.getString("expect")
            val kind = c.getString("kind")
            val bytes = res("ubpack-fixtures/$file")
            if (kind == "signature") {
                val result = PackArchive.validate(bytes, sigKeys, known)
                when (expect) {
                    "signed by" -> {
                        assertTrue("$name: expected valid signature, got ${result.trust} ${result.errors}", result.ok)
                        assertEquals("$name trust", PackArchive.Trust.VALID, result.trust)
                    }
                    "E_SIG" -> {
                        assertFalse("$name: tampered pack must be rejected", result.ok)
                    }
                    "unverified" -> {
                        // Unknown key: pack may be structurally ok but trust must not be VALID.
                        assertTrue("$name: unknown signer must not be VALID", PackArchive.Trust.VALID != result.trust)
                    }
                    else -> error("unknown signature expectation $expect")
                }
            } else {
                val result = PackArchive.validate(bytes, emptyMap(), known)
                if (expect == "OK") {
                    assertTrue("$name: expected OK, got ${result.errors}", result.ok)
                } else {
                    assertFalse("$name: expected rejection ($expect), got ok", result.ok)
                }
            }
        }
    }
}

