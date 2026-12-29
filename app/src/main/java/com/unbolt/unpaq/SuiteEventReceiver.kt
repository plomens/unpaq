// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Multi-app eventing: no-throw receiver for suite actions. Records idempotent receipts;
 * never crashes the host.
 */
class SuiteEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        try {
            if (context == null || intent == null) return
            val action = intent.action.orEmpty()
            if (action.isEmpty()) return
            val eventId = intent.getStringExtra(SuiteContract.Extra.EVENT_ID).orEmpty()
            val source = intent.getStringExtra(SuiteContract.Extra.SOURCE).orEmpty()
            val packId = intent.getStringExtra(SuiteContract.Extra.PACK_ID).orEmpty()
            val host = intent.getStringExtra(SuiteContract.Extra.HOST).orEmpty()
            val ts = if (intent.hasExtra(SuiteContract.Extra.TS)) intent.getLongExtra(SuiteContract.Extra.TS, System.currentTimeMillis()) else System.currentTimeMillis()
            val contractVersion = intent.getIntExtra(SuiteContract.Extra.CONTRACT_VERSION, 0)

            if (!SuiteContract.isKnownContractVersion(contractVersion)) {
                Log.w(TAG, "unknown contractVersion=$contractVersion action=$action source=$source")
            }
            Log.i(TAG, "got $action" + if (packId.isEmpty()) "" else " pack=$packId")

            val prefs = context.getSharedPreferences(SuiteContract.RECEIPTS_PREFS, Context.MODE_PRIVATE)
            if (eventId.isNotEmpty() && prefs.getString("last_event_id", null) == eventId) {
                Log.i(TAG, "duplicate event ignored: $eventId")
                return
            }
            val e = prefs.edit()
            if (eventId.isNotEmpty()) e.putString("last_event_id", eventId)
            e.putString("last_event_action", action)
            e.putString("last_event_source", source)
            e.putLong("last_event_at", ts)
            e.putInt("last_event_contract_version", contractVersion)
            when (action) {
                SuiteContract.Action.PACK_INSTALLED -> {
                    if (packId.isNotEmpty()) {
                        e.putString("last_pack_installed_id", packId)
                        e.putString("last_pack_installed_host", host)
                        e.putLong("last_pack_installed_at", ts)
                    }
                }
                SuiteContract.Action.PACK_APPLIED, SuiteContract.Action.PACK_REMOVED -> {
                    if (packId.isNotEmpty()) {
                        e.putString("last_pack_applied_id", packId)
                        e.putString("last_pack_applied_host", host)
                        e.putLong("last_pack_applied_at", ts)
                    }
                }
                SuiteContract.Action.THEME_CHANGED, SuiteContract.Action.THEME_RESET -> Unit
                else -> Unit
            }
            e.apply()
        } catch (t: Throwable) {
            try { Log.w(TAG, "suite event ignored", t) } catch (_: Throwable) {}
        }
    }

    private companion object {
        const val TAG = "UnpaqEvents"
    }
}
