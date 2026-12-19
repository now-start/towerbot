package com.arisa.towerbot.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FloatingGemTest {
    private fun scene(vararg centers: Pt): Shot {
        val pixels = IntArray(1080 * 2400)
        for ((x, y) in centers) {
            for (dy in -15..29) {
                val halfWidth = if (dy < 0) 25 + dy * 2 / 3 else 25 - dy * 25 / 29
                for (dx in -halfWidth..halfWidth) {
                    if (dy <= -13 || kotlin.math.abs(dy) <= 1 || kotlin.math.abs(dx) >= halfWidth - 2)
                        pixels[(y + dy) * 1080 + x + dx] = 0xffbbff
                }
            }
        }
        return object : Shot { override val frame = ArrayFrame(1080, 2400, pixels) }
    }

    @Test fun rejectsHudAndAmbiguousTargets() {
        assertNull(FloatingGem.find(scene(Pt(500, 100), Pt(125, 1334), Pt(450, 1600)).frame, 1510))
        assertNull(FloatingGem.find(scene(Pt(350, 600), Pt(500, 700)).frame, 1510))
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
            override fun back() = error("back")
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
        assertTrue(taps.single().near(Pt(370, 610), 3))
    }
}
