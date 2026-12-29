// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The family type scale, copied value for value from Unbolt Dev's `UnboltType`
 * (`unbolt-dev/.../UnboltTheme.kt`), which is itself pinned to PolyQon's `.group h2` /
 * Manager's `headlineSmall`. Material's baseline type scale stays underneath for widgets;
 * these are the styles the suite's owns headers and section titles use.
 */
object FamilyType {
    /** Family header size (PolyQon `.group h2` / Manager `headlineSmall`). */
    val AppTitle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
    val AppSubtitle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp)
    val Badge = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    val TabSelected = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    val TabUnselected = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
    val SectionHeading = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)
    val SubHeading = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    val Body = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp)
    val Button = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold)
    val Mono = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal, fontFamily = FontFamily.Monospace, lineHeight = 16.sp)
}
