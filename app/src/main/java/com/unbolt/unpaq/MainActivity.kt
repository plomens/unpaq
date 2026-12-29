// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq

import android.content.Intent
import android.net.Uri
import android.view.DragEvent
import android.widget.Toast
import com.unbolt.unpaq.data.PackArchive
import com.unbolt.unpaq.data.StoreRepository
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.graphics.drawable.toDrawable
import com.unbolt.unpaq.ui.Appearance
import com.unbolt.unpaq.ui.splashBackgroundColor
import com.unbolt.unpaq.ui.BoltSplashView
import com.unbolt.unpaq.ui.UnpaqApp
import com.unbolt.unpaq.ui.UnpaqTheme

class MainActivity : ComponentActivity() {

    /** `unpaq://pack/<id>` for the current intent, including intents delivered while running. */
    private var deepLinkPackId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Appearance is read before the theme composes: preset, mode and density are stored
        // values, so the first frame is already the user's shell (no flash of the default).
        Appearance.init(this)
        // Family startup surface: the window starts on the preset background, the same colour
        // the system splash and the in-app BoltSplash paint, so no frame is transparent.
        window.setBackgroundDrawable(splashBackgroundColor().toDrawable())
        enableEdgeToEdge()
        // Drag-and-drop: a .ubpack dropped onto the window is validated and imported,
        // then DropBus ticks so the Compose UI refreshes.
        val repo = StoreRepository(this)
        window.decorView.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED ->
                    event.clipDescription?.hasMimeType("application/zip") == true ||
                        event.clipDescription?.hasMimeType("application/octet-stream") == true ||
                        event.clipDescription?.hasMimeType("*/*") == true
                DragEvent.ACTION_DROP -> {
                    // A clip can be empty, and a hostile one can be huge: never trust either.
                    val uri = runCatching { event.clipData?.getItemAt(0)?.uri }.getOrNull()
                    if (uri != null) {
                        val bytes = runCatching {
                            contentResolver.openInputStream(uri)?.use { readCapped(it) }
                        }.getOrNull()
                        if (bytes != null) {
                            val msg = when (val r = repo.install(bytes)) {
                                is StoreRepository.InstallResult.Ok -> {
                                    DropBus.tick = System.currentTimeMillis()
                                    "Installed ${r.pack.name}"
                                }
                                is StoreRepository.InstallResult.Rejected -> "Rejected: ${r.errors.firstOrNull() ?: "invalid pack"}"
                                is StoreRepository.InstallResult.Offline -> "Offline: ${r.detail}"
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "Could not read the dropped file.", Toast.LENGTH_LONG).show()
                        }
                    }
                    true
                }
                else -> true
            }
        }
        val showSplash = savedInstanceState == null && !splashClaimed.also { splashClaimed = true }
        deepLinkPackId = intent?.let(::packIdFrom)
        setContent {
            UnpaqTheme {
                UnpaqApp(deepLinkPackId = deepLinkPackId)
            }
        }
        if (showSplash) launchSplash()
    }

    /**
     * Family launch lockup, on the decor above the Compose tree so the first frame is
     * the same veil the system splash paints. This is the Unbolt Home implementation
     * verbatim (bolt + silver rim + UNBOLT INC + app name + accent rule + progress),
     * not a lookalike: on 2026-12-11 the family had three different bolt treatments
     * and the inconsistency was called out.
     */
    private fun launchSplash() {
        val parent = window?.decorView as? android.view.ViewGroup ?: return
        val splash = BoltSplashView(this)
        parent.addView(
            splash,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        splash.play {
            parent.removeView(splash)
        }
    }

    companion object {
        private var splashClaimed = false
    }

    override fun onResume() {
        super.onResume()
        try {
            @Suppress("DEPRECATION")
            val display = windowManager.defaultDisplay ?: return
            var best = 0f
            for (mode in display.supportedModes) {
                if (mode.refreshRate > best) best = mode.refreshRate
            }
            if (best > 60f) {
                @Suppress("DEPRECATION")
                val lp = window.attributes
                lp.preferredRefreshRate = best
                window.attributes = lp
            }
        } catch (_: Throwable) { }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A second unpaq:// link while the app is alive must still open its pack.
        deepLinkPackId = packIdFrom(intent)
    }

    /** Reads a dropped/shared stream with the pack size cap; null when over the cap or unreadable. */
    private fun readCapped(input: java.io.InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            total += n
            if (total > PackArchive.MAX_BYTES) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** `unpaq://pack/<id>` — the id is everything after the last slash. Null for any other intent. */
    private fun packIdFrom(intent: Intent): String? {
        val data = intent.data ?: return null
        if (data.scheme != "unpaq") return null
        return data.lastPathSegment?.takeIf { it.isNotBlank() }
    }
}
