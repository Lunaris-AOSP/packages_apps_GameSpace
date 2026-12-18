/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */
package io.chaldeaprjkt.gamespace.gamebar.fps

import kotlin.math.abs
import kotlin.math.roundToInt

// Share of active seconds that stayed within 10% of the typical (median) FPS
object FpsStability {
    const val MAX_FPS = 240
    private const val MIN_SAMPLES = 5
    private const val TOLERANCE = 0.1f

    fun add(hist: IntArray, fps: Float) {
        if (fps <= 0f) return
        hist[fps.roundToInt().coerceIn(1, MAX_FPS)]++
    }

    // Runs on every FPS report, so avoid allocating
    fun percent(hist: IntArray): Int? {
        var total = 0
        for (count in hist) total += count
        if (total < MIN_SAMPLES) return null
        var median = 0
        var seen = hist[0]
        while (seen * 2 <= total) seen += hist[++median]
        var stable = 0
        for (fps in hist.indices) {
            if (abs(fps - median) <= median * TOLERANCE) stable += hist[fps]
        }
        return stable * 100 / total
    }
}
