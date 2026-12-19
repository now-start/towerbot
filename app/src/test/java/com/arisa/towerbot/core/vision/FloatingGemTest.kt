package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FloatingGemTest {
    private fun scene(vararg centers: Pt, angle: Double = 0.0): Shot {
        val pixels = IntArray(1080 * 2400)
        for ((x, y) in centers) {
            val cos = kotlin.math.cos(angle)
            val sin = kotlin.math.sin(angle)
            for (i in -52..52) for (j in -52..52) {
                val edge = maxOf(kotlin.math.abs(i*cos + j*sin), kotlin.math.abs(j*cos - i*sin))
                if (edge in 34.0..38.0)
                    pixels[(y + j) * 1080 + x + i] = 0xffbbff
            }
            for (dy in -15..29) {
                val halfWidth = if (dy < 0) 25 + dy * 2 / 3 else 25 - dy * 25 / 29
                for (dx in -halfWidth..halfWidth) {
                    if (dy <= -13 || kotlin.math.abs(dy) <= 1 || kotlin.math.abs(dx) <= 1 || kotlin.math.abs(dx) >= halfWidth - 2) {
                        val px = (dx*cos - dy*sin).toInt()
                        val py = (dx*sin + dy*cos).toInt()
                        pixels[(y + py) * 1080 + x + px] = 0xffbbff
                    }
                }
            }
        }
        return object : Shot { override val frame = ArrayFrame(1080, 2400, pixels) }
    }

    @Test fun tabletUsesHeightForGemScale() {
        val original = scene(Pt(540, 800)).frame
        val tablet = object : Frame {
            override val width = 1200
            override val height = 1920
            override fun argb(x: Int, y: Int): Int {
                val sx = (x - 168) * 5 / 4
                return if (sx in 0 until original.width) original.argb(sx, y * 5 / 4) else 0
            }
        }
        assertTrue(FloatingGem.find(tablet, 1030)?.near(Pt(600, 640), 8) == true)
    }

    @Test fun rejectsHudAndAmbiguousTargets() {
        assertNull(FloatingGem.find(scene(Pt(500, 100), Pt(125, 1334), Pt(450, 1600)).frame, 1510))
        assertNull(FloatingGem.find(scene(Pt(350, 600), Pt(500, 700)).frame, 1510))
    }

    @Test fun rotatesWithTheSquareFrame() {
        val center = Pt(540, 870)
        for (degrees in 0 until 360 step 15) {
            val image = scene(center, angle = Math.toRadians(degrees.toDouble()))
            assertTrue("rotation $degrees", FloatingGem.find(image.frame, 1510)?.near(center, 8) == true)
        }
    }

    @Test fun requiresMovementAndBattleBeforeTap() = runTest {
        val taps = mutableListOf<Pt>()
        val first = scene(Pt(350, 600))
        var next = first
        val device = object : Device {
            override suspend fun capture() = next
            override suspend fun tap(p: Pt) { taps += p }
            override suspend fun swipe(from: Pt, to: Pt, durationMs: Long) = error("swipe")
            override suspend fun drag(from: Pt, to: Pt, durationMs: Long) = error("drag")
            override fun launchGame(packageName: String) = error("launch")
            override fun foregroundPackage() = "game"
            override fun ownPackage() = "bot"
            override fun batteryTempC(): Float? = null
        }
        val tracker = FloatingGemTracker()
        assertFalse(tracker.collect(first, 1510, 0, device) { true })
        next = scene(Pt(370, 610))
        assertFalse(tracker.collect(first, 1510, 2000, device) { false })
        assertTrue(tracker.collect(first, 1510, 4000, device) { true })
        assertFalse(tracker.collect(first, 1510, 6000, device) { true })
        assertTrue(taps.single().near(Pt(370, 610), 7))
    }
}
