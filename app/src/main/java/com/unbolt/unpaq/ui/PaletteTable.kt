// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.
// Generated from polyqon-web/shared/design_tokens.json by unbolt-dev/tools/gen_unpaq_theme.py
// — do not hand-edit. Change the family token table, then regenerate.

package com.unbolt.unpaq.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The family preset table, one entry per preset identity shared with the desktop family.
 *
 * @param dark true for the dark appearance; the light variant is the same preset tuned.
 */
fun generatedPalette(id: String, dark: Boolean): Palette? = when (id) {
    // Orbit Ice
    "orbit" -> if (dark) Palette(
        background = Color(0xFF0A0C14),
        surface = Color(0xFF131A2C),
        surfaceVariant = Color(0xFF1A2438),
        outline = Color(0xFF36415C),
        onSurface = Color(0xFFF2F5FF),
        onSurfaceVariant = Color(0xFF9AA6C3),
        primary = Color(0xFF6F8CFF),
        onPrimary = Color(0xFF08122B),
        secondary = Color(0xFFB083FF),
        tertiary = Color(0xFF4ADE80),
        corner = 24.dp,
    ) else Palette(
        background = Color(0xFFF4F6FB),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF2F5FF),
        outline = Color(0xFFD9DCE3),
        onSurface = Color(0xFF1C1C1E),
        onSurfaceVariant = Color(0xFF5C6472),
        primary = Color(0xFF3B5BDB),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF7B3FD4),
        tertiary = Color(0xFF1B8A44),
        corner = 24.dp,
    )
    // Obsidian
    "obsidian" -> if (dark) Palette(
        background = Color(0xFF08090A),
        surface = Color(0xFF121315),
        surfaceVariant = Color(0xFF17181B),
        outline = Color(0xFF2E3136),
        onSurface = Color(0xFFF5F5F2),
        onSurfaceVariant = Color(0xFFA3A39C),
        primary = Color(0xFFFFB454),
        onPrimary = Color(0xFF1A1204),
        secondary = Color(0xFFE6E6E6),
        tertiary = Color(0xFF9ECE6A),
        corner = 14.dp,
    ) else Palette(
        background = Color(0xFFF5F4EF),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF3F1E9),
        outline = Color(0xFFD3CFC2),
        onSurface = Color(0xFF16171A),
        onSurfaceVariant = Color(0xFF55565C),
        primary = Color(0xFF8A5A00),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF3B3D42),
        tertiary = Color(0xFF3E6B18),
        corner = 14.dp,
    )
    // Paper
    "paper" -> if (dark) Palette(
        background = Color(0xFF17150F),
        surface = Color(0xFF211E16),
        surfaceVariant = Color(0xFF2A2619),
        outline = Color(0xFF4C4529),
        onSurface = Color(0xFFF5EFDF),
        onSurfaceVariant = Color(0xFFC0B69E),
        primary = Color(0xFFA5A1FF),
        onPrimary = Color(0xFF10103A),
        secondary = Color(0xFFE8C07A),
        tertiary = Color(0xFF7FD1A8),
        corner = 20.dp,
    ) else Palette(
        background = Color(0xFFF6F2E9),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFAF7F0),
        outline = Color(0xFFDCD3C2),
        onSurface = Color(0xFF211D16),
        onSurfaceVariant = Color(0xFF5C5445),
        primary = Color(0xFF3F3D9E),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF8A5A2B),
        tertiary = Color(0xFF2F6B4F),
        corner = 20.dp,
    )
    // Phosphor
    "phosphor" -> if (dark) Palette(
        background = Color(0xFF000000),
        surface = Color(0xFF07110A),
        surfaceVariant = Color(0xFF0B1A0F),
        outline = Color(0xFF1E4A2A),
        onSurface = Color(0xFFC8FFD4),
        onSurfaceVariant = Color(0xFF6FCF8B),
        primary = Color(0xFF39FF6A),
        onPrimary = Color(0xFF001605),
        secondary = Color(0xFFB6FF6A),
        tertiary = Color(0xFF22D3EE),
        corner = 8.dp,
    ) else Palette(
        background = Color(0xFFEFFBF2),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFEAF7EF),
        outline = Color(0xFFBFD9C8),
        onSurface = Color(0xFF10281A),
        onSurfaceVariant = Color(0xFF3F6B4F),
        primary = Color(0xFF0E7A38),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF3C7A00),
        tertiary = Color(0xFF006B7A),
        corner = 8.dp,
    )
    // Sakura
    "sakura" -> if (dark) Palette(
        background = Color(0xFF1A0F18),
        surface = Color(0xFF2A1826),
        surfaceVariant = Color(0xFF35202F),
        outline = Color(0xFF5C3A50),
        onSurface = Color(0xFFFFE9F3),
        onSurfaceVariant = Color(0xFFD9A8C0),
        primary = Color(0xFFFF8FC7),
        onPrimary = Color(0xFF2B0016),
        secondary = Color(0xFFC49BFF),
        tertiary = Color(0xFFFFC46B),
        corner = 28.dp,
    ) else Palette(
        background = Color(0xFFFFF6FA),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFFF2F8),
        outline = Color(0xFFF2CBDD),
        onSurface = Color(0xFF2B1220),
        onSurfaceVariant = Color(0xFF8A4F6B),
        primary = Color(0xFFC2185B),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF6A1FB0),
        tertiary = Color(0xFF8A5100),
        corner = 28.dp,
    )
    // Abyss
    "abyss" -> if (dark) Palette(
        background = Color(0xFF04121A),
        surface = Color(0xFF0A2230),
        surfaceVariant = Color(0xFF0E2C3C),
        outline = Color(0xFF1E5470),
        onSurface = Color(0xFFE0F7FF),
        onSurfaceVariant = Color(0xFF8FC4D6),
        primary = Color(0xFF22D3EE),
        onPrimary = Color(0xFF00222B),
        secondary = Color(0xFF6FB1FF),
        tertiary = Color(0xFF4ADE80),
        corner = 20.dp,
    ) else Palette(
        background = Color(0xFFEFFAFF),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFEFF9FF),
        outline = Color(0xFFC3E2EF),
        onSurface = Color(0xFF06232E),
        onSurfaceVariant = Color(0xFF3C6B7C),
        primary = Color(0xFF00708C),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF005FC4),
        tertiary = Color(0xFF067A35),
        corner = 20.dp,
    )
    // Ember
    "ember" -> if (dark) Palette(
        background = Color(0xFF120D0A),
        surface = Color(0xFF1E1512),
        surfaceVariant = Color(0xFF2A1C17),
        outline = Color(0xFF433026),
        onSurface = Color(0xFFFFF2EC),
        onSurfaceVariant = Color(0xFFD4C0B5),
        primary = Color(0xFFFF8A4C),
        onPrimary = Color(0xFF2A0E00),
        secondary = Color(0xFFFFC24D),
        tertiary = Color(0xFF4ADE80),
        corner = 18.dp,
    ) else Palette(
        background = Color(0xFFFDF5F1),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFAF0EA),
        outline = Color(0xFFE5D3C8),
        onSurface = Color(0xFF1F1512),
        onSurfaceVariant = Color(0xFF6E5A50),
        primary = Color(0xFFC4471B),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF8A5100),
        tertiary = Color(0xFF1B8A44),
        corner = 18.dp,
    )
    // Moss
    "moss" -> if (dark) Palette(
        background = Color(0xFF070F0A),
        surface = Color(0xFF101C14),
        surfaceVariant = Color(0xFF17281C),
        outline = Color(0xFF2B4433),
        onSurface = Color(0xFFEAFBEF),
        onSurfaceVariant = Color(0xFFB4D6BF),
        primary = Color(0xFF8BE04E),
        onPrimary = Color(0xFF0B2100),
        secondary = Color(0xFF4ADE80),
        tertiary = Color(0xFF5EE7FF),
        corner = 26.dp,
    ) else Palette(
        background = Color(0xFFF3FAF4),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF0F9F1),
        outline = Color(0xFFC8DECE),
        onSurface = Color(0xFF0C1F12),
        onSurfaceVariant = Color(0xFF476050),
        primary = Color(0xFF2F7A12),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF067A35),
        tertiary = Color(0xFF00708C),
        corner = 26.dp,
    )
    // Cobalt
    "cobalt" -> if (dark) Palette(
        background = Color(0xFF05070F),
        surface = Color(0xFF0E1322),
        surfaceVariant = Color(0xFF141B2E),
        outline = Color(0xFF2A3350),
        onSurface = Color(0xFFEDF1FF),
        onSurfaceVariant = Color(0xFFB6C1E0),
        primary = Color(0xFF3B82F6),
        onPrimary = Color(0xFF001A3D),
        secondary = Color(0xFFFF6B6B),
        tertiary = Color(0xFF22D3EE),
        corner = 12.dp,
    ) else Palette(
        background = Color(0xFFF2F5FD),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFEEF2FC),
        outline = Color(0xFFC9D4EE),
        onSurface = Color(0xFF0B1226),
        onSurfaceVariant = Color(0xFF4C5872),
        primary = Color(0xFF1D4ED8),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFFB3261E),
        tertiary = Color(0xFF00708C),
        corner = 12.dp,
    )
    else -> null
}

/** (id, label) in the family's display order. */
val GENERATED_PRESETS: List<Pair<String, String>> = listOf(
    "orbit" to "Orbit Ice",
    "obsidian" to "Obsidian",
    "paper" to "Paper",
    "phosphor" to "Phosphor",
    "sakura" to "Sakura",
    "abyss" to "Abyss",
    "ember" to "Ember",
    "moss" to "Moss",
    "cobalt" to "Cobalt",
)
