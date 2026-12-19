package com.arisa.towerbot.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Look for the horizontal facet and the tapered lower half inside the battlefield only. */
internal object FloatingGem {
    private fun bright(rgb: Int): Boolean {
        val r = rgb shr 16 and 255
        val b = rgb and 255
        return r >= 175 && b >= 175 && abs(r - b) < 75
    }

    fun find(frame: Frame, hudTop: Int): Pt? {
        val width = frame.width
        val minWidth = maxOf(18, width / 36)
        val maxWidth = width / 10
        val top = frame.height / 9
        // Exclude the fixed reward button and the speed controls above the wave panel.
        val bottom = minOf(hudTop - width / 4, frame.height / 2)
        val inset = width / 12
        if (minWidth > maxWidth || bottom <= top) return null
        var found: Pt? = null
        for (y in top until bottom step 2) {
            var x = inset
            while (x < width - inset) {
                if (!bright(frame.argb(x, y))) {
                    x += 3
                    continue
                }
                val left = x
                while (x < width - inset && bright(frame.argb(x, y))) x++
                val span = x - left
                if (span !in minWidth..maxWidth || y - span / 2 < top || y + span * 3 / 4 >= bottom) continue
                val center = left + span / 2
                if (!diamond(frame, center, y, span)) continue
                val hit = Pt(center, y)
                if (found != null && !hit.near(found, span / 4)) return null
                found = hit
            }
        }
        return found
    }

    private fun diamond(frame: Frame, cx: Int, y: Int, size: Int): Boolean {
        val radius = maxOf(1, size / 18)
        fun edge(dx: Double, dy: Double): Boolean {
            val x0 = cx + (size * dx).roundToInt()
            val y0 = y + (size * dy).roundToInt()
            for (v in y0 - radius..y0 + radius) {
                for (u in x0 - radius..x0 + radius) {
                    if (bright(frame.argb(u, v))) return true
                }
            }
            return false
        }
        if (!edge(0.0, 0.55) || !edge(0.0, -0.30)) return false
        for (side in listOf(-1, 1)) {
            if (!edge(side * 0.27, -0.29) || !edge(side * 0.37, -0.15)) return false
            if (!edge(side * 0.31, 0.19) || !edge(side * 0.16, 0.38)) return false
            if (edge(side * 0.44, 0.39)) return false
        }
        return true
    }
}

/** Require motion across two nearby samples. A missed or ambiguous sample never triggers a tap. */
internal class FloatingGemTracker {
    private var nextScan = 0L

    suspend fun collect(
        shot: Shot, hudTop: Int, now: Long, device: Device, stillInBattle: (Shot) -> Boolean,
    ): Boolean {
        if (now < nextScan) return false
        nextScan = now + 1500
        val first = FloatingGem.find(shot.frame, hudTop) ?: return false
        kotlinx.coroutines.delay(120)
        val next = device.capture() ?: return false
        if (!stillInBattle(next)) return false
        val second = FloatingGem.find(next.frame, hudTop) ?: return false
        if (first == second || !first.near(second, next.frame.width / 10)) return false
        device.tap(second)
        nextScan = now + 10_000
        return true
    }
}
