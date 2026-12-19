package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*

import kotlin.math.abs
import kotlin.math.roundToInt

/** A rotating square around a bright, faceted gem. All dimensions scale with the playfield. */
internal object FloatingGem {
    private val rotations = List(18) { step ->
        val angle = Math.toRadians(step * 5.0)
        kotlin.math.cos(angle) to kotlin.math.sin(angle)
    }

    private fun bright(rgb: Int) = (rgb shr 16 and 255) >= 190 &&
        (rgb and 255) >= 190 && (rgb shr 8 and 255) >= 125

    fun find(frame: Frame, hudTop: Int): Pt? {
        val w = frame.width
        // The game limits the playing field by height on wider portrait displays.
        val radius = minOf(w / 30.0, frame.height * 0.015).roundToInt()
        if (radius < 10) return null
        val margin = radius * 2
        val bottom = minOf(hudTop - radius * 15 / 2, frame.height / 2)
        val stride = maxOf(1, radius / 14)
        var found: Pt? = null
        for (y in maxOf(margin, frame.height / 9) until bottom step stride) {
            for (x in maxOf(margin, w / 12) until w - maxOf(margin, w / 12) step stride) {
                if (!bright(frame.argb(x, y))) continue
                if (found != null && abs(found.x - x) < radius && abs(found.y - y) < radius) continue
                if (!hasFacets(frame, x, y, radius) || !hasBorder(frame, x, y, radius)) continue
                if (found != null) return null
                found = Pt(x, y)
            }
        }
        return found
    }

    private fun hasFacets(frame: Frame, x: Int, y: Int, radius: Int): Boolean {
        val step = maxOf(1, radius / 8)
        var light = 0
        var pink = 0
        for (j in -4..4) for (i in -4..4) {
            val rgb = frame.argb(x + i * step, y + j * step)
            if (bright(rgb)) light++
            if ((rgb shr 16 and 255) > 155 && (rgb and 255) > 155 && (rgb shr 8 and 255) < 190) pink++
        }
        return light in 12..60 && pink >= 2
    }

    private fun hasBorder(frame: Frame, x: Int, y: Int, radius: Int): Boolean {
        val tolerance = maxOf(2, radius / 9)
        for ((cos, sin) in rotations) {
            var matched = 0
            for (side in 0..3) {
                val nx = when (side) { 0 -> cos; 1 -> -sin; 2 -> -cos; else -> sin }
                val ny = when (side) { 0 -> sin; 1 -> cos; 2 -> -sin; else -> -cos }
                for (i in -2..2) {
                    val offset = i * radius * 0.40
                    for (d in radius - tolerance..radius + tolerance) {
                        val px = x + (nx * d - ny * offset).roundToInt()
                        val py = y + (ny * d + nx * offset).roundToInt()
                        if (bright(frame.argb(px, py))) {
                            matched++
                            break
                        }
                    }
                }
                if (matched < (side + 1) * 5 - 2) break
            }
            if (matched >= 18) return true
        }
        return false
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
