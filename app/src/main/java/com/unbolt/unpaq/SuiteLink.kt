// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * The suite link: which apps render packs, which app edits them, and how a pack moves.
 *
 * Host components are read from the live manifests of the shipped apps, not from memory:
 * PolyQon `.PackImportActivity`, Hub `.PackImportActivity`, Manager `.PackImportActivity`,
 * Home `com.unbolt.home.design.PackImportActivity`. Unbolt Dev is the editor, not a host.
 *
 * A pack is never written into another app's private storage from here. It is handed over as a
 * `content://` URI to that app's own importer, with a one-shot read grant.
 */
object SuiteLink {
    // Single source: the generated SuiteContract (spec/suite-link.json). Never re-type these.
    const val ACTION_THEME_CHANGED = SuiteContract.Action.THEME_CHANGED
    const val ACTION_PACK_APPLIED = SuiteContract.Action.PACK_APPLIED
    const val ACTION_PACK_REMOVED = SuiteContract.Action.PACK_REMOVED
    const val ACTION_THEME_RESET = SuiteContract.Action.THEME_RESET
    const val ACTION_PACK_INSTALLED = SuiteContract.Action.PACK_INSTALLED

    /** PolyQon's signature-level permission: required to read its provider and its broadcasts. */
    const val POLYQON_PERMISSION = SuiteContract.THEME_PERMISSION
    private const val POLYQON_PACKAGE = "com.polyqon.app"
    private val POLYQON_THEME_URI: Uri = Uri.parse("content://com.polyqon.app.theme/theme")

    data class Host(val label: String, val pkg: String, val importer: String, val hostId: String)

    /** Apps that can receive and apply a pack today. */
    val HOSTS = listOf(
        Host("PolyQon", "com.polyqon.app", "com.polyqon.app.PackImportActivity", "polyqon-app"),
        Host("Unbolt Hub", "com.unbolt.hub", "com.unbolt.hub.PackImportActivity", "unbolt-hub"),
        Host("Unbolt Manager", "com.unbolt.manager", "com.unbolt.manager.PackImportActivity", "unbolt-manager"),
        Host("Unbolt Home", "com.unbolt.home", "com.unbolt.home.design.PackImportActivity", "unbolt-home"),
    )

    /** The editor. Receives a pack as `ACTION_VIEW` and re-validates before loading it. */
    const val DEV_PACKAGE = "com.unbolt.dev"

    fun installedHosts(context: Context): List<Host> = HOSTS.filter { host ->
        runCatching {
            context.packageManager.getPackageInfo(host.pkg, 0)
            context.packageManager.getActivityInfo(android.content.ComponentName(host.pkg, host.importer), 0)
            true
        }.getOrDefault(false)
    }

    /** Installed version name, or null when the app is absent. Used for `minHost` checks. */
    fun versionName(context: Context, pkg: String): String? = runCatching {
        context.packageManager.getPackageInfo(pkg, 0).versionName
    }.getOrNull()

    fun isInstalled(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    private fun fileUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "com.unbolt.unpaq.files", file)

    /** Sends [file] to one host importer. False means gone or refused, never a silent no-op. */
    fun sendTo(context: Context, file: File, host: Host): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setClassName(host.pkg, host.importer)
            setDataAndType(fileUri(context, file), "application/zip")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrElse { false }
    }

    /** Hands the pack to Dev so it can be edited; Dev re-validates the archive on the way in. */
    fun openInDev(context: Context, file: File): Boolean {
        if (!isInstalled(context, DEV_PACKAGE)) return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setPackage(DEV_PACKAGE)
            setDataAndType(fileUri(context, file), "application/zip")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrElse { false }
    }

    const val CONTRACT_VERSION = SuiteContract.CONTRACT_VERSION

    /** Tells the suite a pack changed. Explicit package targets for Android 8+ manifest receivers. */
    fun announce(context: Context, action: String, packId: String, host: String = "") {
        // Generated from spec/suite-link.json: the one list of apps that listen for suite events.
        val targets = SuiteContract.BROADCAST_TARGETS.map { it.pkg }.distinct()
        val eventId = java.util.UUID.randomUUID().toString()
        val ts = System.currentTimeMillis()
        for (pkg in targets) {
            if (!isInstalled(context, pkg)) continue
            val intent = Intent(action).apply {
                setPackage(pkg)
                putExtra("pack_id", packId)
                putExtra("host", host)
                putExtra("source", "com.unbolt.unpaq")
                putExtra("event_id", eventId)
                putExtra("contractVersion", CONTRACT_VERSION)
                putExtra("ts", ts)
            }
            runCatching { context.sendBroadcast(intent) }
        }
    }

    // ---- PolyQon theme sync (read-only) -----------------------------------

    enum class Link { CONNECTED, NOT_INSTALLED, PERMISSION_DENIED, VERSION_ZERO, ERROR }

    data class ThemeLink(val state: Link, val accent: Int? = null, val version: Int = 0, val detail: String? = null)

    /**
     * Reads PolyQon's active theme accent. Read-only by contract: the store never writes to that
     * provider, so an open pack cannot change the user's theme without an explicit apply.
     */
    fun probePolyQon(context: Context): ThemeLink {
        if (!isInstalled(context, POLYQON_PACKAGE)) return ThemeLink(Link.NOT_INSTALLED)
        if (context.checkSelfPermission(POLYQON_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            return ThemeLink(Link.PERMISSION_DENIED, detail = "needs $POLYQON_PERMISSION")
        }
        var cursor: Cursor? = null
        return try {
            cursor = context.contentResolver.query(POLYQON_THEME_URI, null, null, null, null)
                ?: return ThemeLink(Link.ERROR, detail = "null cursor")
            if (!cursor.moveToFirst()) return ThemeLink(Link.VERSION_ZERO, detail = "provider returned no row")
            val version = cursor.getColumnIndex("version").let { if (it >= 0) cursor.getInt(it) else 0 }
            if (version <= 0) return ThemeLink(Link.VERSION_ZERO, version = version)
            val accent = cursor.getColumnIndex("primary").let { if (it >= 0) cursor.getInt(it) else null }
            ThemeLink(Link.CONNECTED, accent = accent, version = version)
        } catch (e: SecurityException) {
            ThemeLink(Link.PERMISSION_DENIED, detail = e.message)
        } catch (e: Throwable) {
            ThemeLink(Link.ERROR, detail = e.message ?: e.javaClass.simpleName)
        } finally {
            cursor?.close()
        }
    }
}
