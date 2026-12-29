// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.
// Generated from unbolt-dev/spec/suite-link.json by tools/gen_suite_link.py — do not hand-edit.

package com.unbolt.unpaq

object SuiteContract {
    const val CONTRACT_VERSION = 2
    const val CONTRACT_MIN_VERSION = 1
    val KNOWN_CONTRACT_VERSIONS = intArrayOf(0, 1, 2)
    const val THEME_PERMISSION = "com.polyqon.app.permission.THEME"
    const val EVENT_SCHEMA = "suite-event/1"
    const val RECEIPTS_PREFS = "suite_receipts"

    object Action {
        const val THEME_CHANGED = "com.polyqon.app.action.THEME_CHANGED"
        const val PACK_APPLIED = "com.polyqon.app.action.PACK_APPLIED"
        const val PACK_REMOVED = "com.polyqon.app.action.PACK_REMOVED"
        const val THEME_RESET = "com.polyqon.app.action.THEME_RESET"
        const val PACK_INSTALLED = "com.unbolt.unpaq.action.PACK_INSTALLED"
    }

    object Extra {
        const val SOURCE = "source"
        const val EVENT_ID = "event_id"
        const val CONTRACT_VERSION = "contractVersion"
        const val PACK_ID = "pack_id"
        const val HOST = "host"
        const val RESULT = "result"
        const val MESSAGE = "message"
        const val TS = "ts"
    }

    data class Target(val pkg: String, val cls: String)
    val BROADCAST_TARGETS = listOf(
        Target("com.unbolt.dev", "com.unbolt.dev.SuiteEventReceiver"),
        Target("com.unbolt.hub", "com.unbolt.hub.SuiteEventReceiver"),
        Target("com.unbolt.manager", "com.unbolt.manager.SuiteEventReceiver"),
        Target("com.polyqon.app", "com.polyqon.app.SuiteEventReceiver"),
        Target("com.unbolt.home", "com.unbolt.home.SuiteEventReceiver"),
    )

    fun isKnownContractVersion(v: Int): Boolean = KNOWN_CONTRACT_VERSIONS.contains(v)
    fun isSupportedContractVersion(v: Int): Boolean = v in CONTRACT_MIN_VERSION..CONTRACT_VERSION || isKnownContractVersion(v)
}
