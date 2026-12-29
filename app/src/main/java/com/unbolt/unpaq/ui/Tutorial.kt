// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The first-run tour, shared shape with Unbolt Dev: five steps, one card, no permission
 * prompts and nothing to dismiss twice.
 *
 * Why it exists: five dock tabs and a pop-up appearance sheet are obvious once seen and
 * invisible on first install. The flag lives in its own prefs file so it survives an app
 * update and can be replayed from More.
 */
object Tutorial {
    private const val PREFS = "unbolt_tutorial"
    private const val SEEN = "seen_v1"

    fun seen(ctx: Context): Boolean = runCatching {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(SEEN, false)
    }.getOrDefault(false)

    fun markSeen(ctx: Context) {
        runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(SEEN, true).apply()
        }
    }
}

/** One tour step: a label, a line of what it does, and the tab it lives in. */
data class TutorialStep(val where: String, val title: String, val body: String)

val unpaqTutorialSteps: List<TutorialStep> = listOf(
    TutorialStep(
        "Store",
        "Every pack in one place",
        "Browse published packs, or Import .ubpack for one you were sent. Nothing is uploaded.",
    ),
    TutorialStep(
        "Shelves",
        "Pick the app it is for",
        "PolyQon, Manager and Home each list only the packs that app can actually render.",
    ),
    TutorialStep(
        "Apply",
        "One tap, to one app or all",
        "Apply writes the pack into its hosts. Remove only touches Unpaq's own copy.",
    ),
    TutorialStep(
        "Appearance",
        "Make it yours",
        "The palette button in the top bar sets theme, palette and density for this app only.",
    ),
    TutorialStep(
        "More",
        "Haptics, About, this tour",
        "More holds the haptics level, the version card and a way to replay this tour.",
    ),
)

/**
 * The tour itself: a scrim, one card, a step counter and Skip / Next. Drawn above the app
 * so the screen underneath never has to know it is there.
 */
@Composable
fun TutorialOverlay(steps: List<TutorialStep>, onDone: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val step = steps[index.coerceIn(0, steps.lastIndex)]
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val card = MaterialTheme.colorScheme.surface
    val last = index >= steps.lastIndex

    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(card)
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                step.where.uppercase(),
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
            Text(step.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(step.body, color = muted, fontSize = 13.sp, lineHeight = 19.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                steps.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(if (i == index) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (i == index) accent else muted.copy(alpha = 0.35f))
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .weight(if (last) 0.6f else 1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, muted.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable { onDone() }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Skip", color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                Box(
                    Modifier
                        .weight(if (last) 1.4f else 1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.18f))
                        .border(1.dp, accent, RoundedCornerShape(12.dp))
                        .clickable { if (last) onDone() else index++ }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (last) "Start using Unpaq" else "Next",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
