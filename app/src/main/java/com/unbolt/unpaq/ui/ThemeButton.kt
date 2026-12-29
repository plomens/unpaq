// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * PolyQon's header theme button, copied from `polyqon-web/build/pkg/assets/index.html`
 * (`.icon-btn`, `#themeBtn`) and `app.js` (`applyTheme` glyph, `initAppearance` cycle).
 * 44 dp squircle, 12 dp radius, chip fill, 1 dp border, 16 sp glyph, .18 s
 * `cubic-bezier(.2,.8,.2,1)` press to 0.92, no ripple.
 */
@Composable
fun PolyQonThemeButton(dark: Boolean, mode: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = tween(180, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)),
        label = "themeBtnScale",
    )
    val chip = if (dark) Color(0xFF24304C).copy(alpha = 0.55f) else Color(0xFFE4E9F2).copy(alpha = 0.55f)
    val line = if (dark) Color(0xFF36415C) else Color(0xFFD9DCE3)
    val glyphColor = if (dark) Color(0xFFF2F5FF) else Color(0xFF1C1C1E)
    Box(
        modifier = Modifier
            .size(44.dp)
            .scale(buttonScale)
            .clip(RoundedCornerShape(12.dp))
            .background(chip)
            .border(1.dp, line, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = "Switch light or dark theme",
                onClick = onClick,
            )
            .semantics { contentDescription = "Switch light or dark theme" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = when (mode) {
                "dark" -> "🌙"
                "light" -> "☀️"
                else -> "🔁"
            },
            color = glyphColor,
            fontSize = 16.sp,
        )
    }
}
