// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.unbolt.unpaq.data.PackArchive
import com.unbolt.unpaq.data.StoreRepository
import java.io.ByteArrayOutputStream

/**
 * Receives a `.ubpack` from Unbolt Dev, a file manager or another phone and puts it in the
 * library. Validation happens before anything is stored; applying is a deliberate action in the
 * library screen.
 *
 * Accepts both shapes Dev and share sheets actually use: `ACTION_VIEW` with `data`, and
 * `ACTION_SEND` with `EXTRA_STREAM`.
 */
class PackOpenActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val message = try {
            when (val result = importFrom(intent)) {
                is StoreRepository.InstallResult.Ok ->
                    "${result.pack.name} ${result.pack.version} added to the library"
                is StoreRepository.InstallResult.Rejected ->
                    "Not a valid pack: ${result.errors.firstOrNull() ?: "unknown reason"}"
                is StoreRepository.InstallResult.Offline -> "Could not read the file"
                null -> "No pack supplied"
            }
        } catch (e: Exception) {
            Log.w(TAG, "pack share failed", e)
            "Pack import failed: ${e.javaClass.simpleName}"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
        finish()
    }

    private fun importFrom(intent: Intent?): StoreRepository.InstallResult? {
        if (intent == null) return null
        val uri: Uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            else -> null
        } ?: return null
        val bytes = read(uri) ?: return StoreRepository.InstallResult.Offline("unreadable stream")
        return StoreRepository(applicationContext).install(bytes)
    }

    private fun read(uri: Uri): ByteArray? = runCatching {
        contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                total += n
                if (total > PackArchive.MAX_BYTES) return null
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private companion object {
        const val TAG = "UnpaqOpen"
    }
}
