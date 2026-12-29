// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * One row of the pack catalogue (`ubpack-catalogue/1`, served from the suite site at
 * `packs/catalogue.json`). The fields here are exactly the ones the store renders; anything
 * the catalogue grows later is ignored rather than guessed at.
 */
data class PackEntry(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val file: String,
    val sha256: String,
    val bytes: Long,
    val signature: String,
    val signatureKey: String?,
    val featured: Boolean,
    val description: String,
    val tags: List<String>,
    val preview: String?,
) {
    val badge: String
        get() = when (signature) {
            "valid" -> if (signatureKey.isNullOrEmpty()) "signed" else "signed · $signatureKey"
            "invalid" -> "signature invalid"
            else -> "unverified"
        }

    val isTrusted: Boolean get() = signature == "valid"
}

data class Catalogue(
    val schema: String,
    val updated: String,
    val signers: Map<String, String>,
    val packs: List<PackEntry>,
) {
    companion object {
        const val SCHEMA = "ubpack-catalogue/1"
        const val ENVELOPE_SCHEMA = "ubpack-catalogue/1-envelope"
        private const val SIGNATURE_ALG = "ecdsa-p256-sha256"

        /**
         * Parses a catalogue document. Unknown schema means "no catalogue": a newer server
         * format must not be half-rendered as if it were this one. Envelope documents
         * (audit gap 2) are verified before parsing; plain legacy catalogues are accepted
         * for backward compatibility.
         */
        fun parse(json: String, trustedKeys: Map<String, String> = emptyMap()): Catalogue? = runCatching {
            val root = JSONObject(json)
            val doc = when (root.optString("schema")) {
                SCHEMA -> root
                ENVELOPE_SCHEMA -> verifyEnvelope(root, trustedKeys) ?: return null
                else -> return null
            }
            parsePayload(doc)
        }.getOrNull()

        private fun verifyEnvelope(root: JSONObject, trustedKeys: Map<String, String>): JSONObject? {
            if (root.optString("alg") != SIGNATURE_ALG) return null
            val keyId = root.optString("keyId").ifEmpty { return null }
            val pubB64 = trustedKeys[keyId] ?: return null
            val sigB64 = root.optString("sig").ifEmpty { return null }
            val payload = root.optJSONObject("payload") ?: return null
            val payloadBytes = canonicalJson(payload).toByteArray(Charsets.UTF_8)
            val ok = runCatching {
                val der = Base64.getDecoder().decode(pubB64)
                val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
                val sig = Base64.getDecoder().decode(sigB64)
                val v = Signature.getInstance("SHA256withECDSA")
                v.initVerify(key)
                v.update(payloadBytes)
                v.verify(sig)
            }.getOrDefault(false)
            return if (ok) payload else null
        }

        /**
         * A JSON string literal that does not escape forward slashes.
         *
         * Android's `JSONObject.quote` escapes `/` as `\/`, Python's json.dumps does not.
         * The signature is over exact bytes, so the canonical form has to be the one the
         * signer used — otherwise every envelope fails to verify on the device while the
         * JVM unit test (different org.json) passes.
         */
        private fun quote(value: String): String {
            val sb = StringBuilder(value.length + 2)
            sb.append('"')
            for (ch in value) {
                when {
                    ch == '"' -> sb.append("\\\"")
                    ch == '\\' -> sb.append("\\\\")
                    ch < ' ' -> sb.append(String.format("\\u%04x", ch.code))
                    else -> sb.append(ch)
                }
            }
            sb.append('"')
            return sb.toString()
        }

        /** Canonical JSON for signature verification (sorted keys, no extra whitespace). */
        private fun canonicalJson(value: Any?): String = when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> {
                val keys = value.keys().asSequence().toList().sorted()
                keys.joinToString(",", "{", "}") { k -> quote(k) + ":" + canonicalJson(value.opt(k)) }
            }
            is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { i -> canonicalJson(value.opt(i)) }
            is String -> quote(value)
            is Number, is Boolean -> value.toString()
            else -> quote(value.toString())
        }

        private fun parsePayload(doc: JSONObject): Catalogue? {
            if (doc.optString("schema") != SCHEMA) return null
            val signers = mutableMapOf<String, String>()
            doc.optJSONObject("signers")?.let { obj ->
                obj.keys().forEach { key -> signers[key] = obj.optString(key) }
            }
            val packs = mutableListOf<PackEntry>()
            val array: JSONArray = doc.optJSONArray("packs") ?: JSONArray()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val file = o.optString("file")
                if (id.isEmpty() || file.isEmpty()) continue
                val tags = mutableListOf<String>()
                o.optJSONArray("tags")?.let { t ->
                    for (j in 0 until t.length()) t.optString(j).takeIf { it.isNotEmpty() }?.let(tags::add)
                }
                packs += PackEntry(
                    id = id,
                    name = o.optString("name", id),
                    version = o.optString("version", "0.0.0"),
                    author = o.optString("author", "unknown"),
                    file = file,
                    sha256 = o.optString("sha256"),
                    bytes = o.optLong("bytes"),
                    signature = o.optString("signature", "none"),
                    signatureKey = o.optString("signatureKey").ifEmpty { null },
                    featured = o.optBoolean("featured"),
                    description = o.optString("description"),
                    tags = tags,
                    preview = o.optString("preview").ifEmpty { null },
                )
            }
            return Catalogue(
                schema = SCHEMA,
                updated = doc.optString("updated"),
                signers = signers,
                packs = packs,
            )
        }
    }
}

/**
 * Version rules shared with the hosts: MAJOR.MINOR.PATCH, compared numerically.
 * A string that is not three numbers sorts below everything, so a malformed catalogue row
 * never claims to be newer than a real build.
 */
object PackVersion {
    fun parse(value: String): IntArray? {
        val parts = value.trim().split('.')
        if (parts.size != 3) return null
        val nums = IntArray(3)
        for (i in 0..2) {
            if (parts[i].isEmpty() || parts[i].any { it !in '0'..'9' }) return null
            nums[i] = parts[i].toIntOrNull() ?: return null
        }
        return nums
    }

    fun compare(a: String, b: String): Int {
        val x = parse(a) ?: return -1
        val y = parse(b) ?: return 1
        for (i in 0..2) {
            if (x[i] != y[i]) return x[i].compareTo(y[i])
        }
        return 0
    }
}
