// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * In-process signal from MainActivity's drag-and-drop handler to the Compose UI.
 * The drop happens outside Compose (on the window's decor view), so this singleton
 * is the bridge: a successful import bumps [tick], and UnpaqApp's LaunchedEffect
 * refreshes the installed-pack list.
 */
object DropBus {
    var tick by mutableStateOf(0L)
}
