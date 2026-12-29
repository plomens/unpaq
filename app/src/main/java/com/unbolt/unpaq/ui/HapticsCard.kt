// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.unbolt.unpaq.Haptics

/**
 * The haptics card — one design for every app in the suite.
 *
 * Copied from PolyQon's `section` card (`polyqon-web/build/pkg/assets/index.html:138-142`):
 * 18 px radius, 1 px border, 24 px padding, 11 px monospace uppercase heading at 1.4 px
 * tracking, 14 px below. Rows follow `.setting` (`:206-209`). The identical card lives in
 * Home, Manager and Hub; change one, change all.
 */
@Composable
fun HapticsCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val edge = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    var enabled by remember { mutableStateOf(Haptics.enabled(ctx)) }
    var level by remember { mutableFloatStateOf(Haptics.intensity(ctx).toFloat()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f))
            .border(1.dp, edge, RoundedCornerShape(18.dp))
            .padding(24.dp),
    ) {
        Text(
            "HAPTICS",
            color = muted,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.4.sp,
        )
        Text(
            "Precise ticks, clicks and a double-tap on success.",
            color = muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Haptic feedback", color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Switch(
                checked = enabled,
                onCheckedChange = { on ->
                    enabled = on
                    Haptics.setEnabled(ctx, on)
                    Haptics.success(ctx)
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Intensity: ${level.toInt()}%", color = text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = level,
            valueRange = 0f..100f,
            steps = 19,
            modifier = Modifier.fillMaxWidth(),
            onValueChange = { v ->
                level = v
                Haptics.setIntensity(ctx, v.toInt())
                Haptics.tick(ctx)
            },
            onValueChangeFinished = { Haptics.success(ctx) },
        )
        OutlinedButton(
            onClick = { Haptics.success(ctx) },
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(12.dp),
        ) { Text("Test haptics", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
    }
}
