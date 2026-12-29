// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Family haptics, identical to Unbolt Dev: prefs file `unbolt_haptics`, keys `enabled` and
 * `intensity` (0–100), waveform one-shots so the slider changes amplitude rather than length.
 */
object Haptics {
    private const val PREFS = "unbolt_haptics"
    private const val ENABLED = "enabled"
    private const val INTENSITY = "intensity"
    const val DEFAULT_INTENSITY = 70

    fun enabled(ctx: Context): Boolean = runCatching {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, true)
    }.getOrDefault(true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ENABLED, on).apply()
    }

    fun intensity(ctx: Context): Int = runCatching {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(INTENSITY, DEFAULT_INTENSITY)
    }.getOrDefault(DEFAULT_INTENSITY)

    fun setIntensity(ctx: Context, value: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(INTENSITY, value.coerceIn(0, 100)).apply()
    }

    private fun amplitude(ctx: Context): Int =
        (intensity(ctx) * 255f / 100f).toInt().coerceIn(1, 255)

    private fun fire(ctx: Context, timings: LongArray, amps: IntArray, legacyMs: Long) {
        if (!enabled(ctx) || intensity(ctx) == 0) return
        runCatching {
            val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
            } else {
                v.vibrate(legacyMs)
            }
        }
    }

    fun tick(ctx: Context) = fire(ctx, longArrayOf(0, 9), intArrayOf(amplitude(ctx)), 9)
    fun click(ctx: Context) = fire(ctx, longArrayOf(0, 16), intArrayOf(amplitude(ctx)), 16)
    fun success(ctx: Context) {
        val a = amplitude(ctx)
        fire(ctx, longArrayOf(0, 16, 34, 22), intArrayOf(a, 0, (a - 20).coerceAtLeast(1)), 38)
    }
}
