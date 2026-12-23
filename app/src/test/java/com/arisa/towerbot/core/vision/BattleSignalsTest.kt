package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.ArrayFrame
import com.arisa.towerbot.core.Box
import org.junit.Assert.*
import org.junit.Test

class BattleSignalsTest {
    @Test fun isolatedBalancesOnly() {
        assertEquals(2750.0, BattleSignals.parseCash("2.75K"))
        assertEquals(2750.0, BattleSignals.parseCash("2,75K"))
        assertEquals(0.0, BattleSignals.parseCash("0"))
        for (bad in listOf(null, "", "$", "1/min", "7K 2", "42.1", "3.33KK", "-20", "3.0%"))
            assertNull(BattleSignals.parseCash(bad))
    }

    private val pixels = IntArray(1200 * 1920)
    private val screen = ArrayFrame(1200, 1920, pixels)
    @Test fun bossBarRequiresBothBordersAndFill() {
        for (x in 425..795) for (y in listOf(26, 75)) pixels[y * 1200 + x] = 0xffffff
        for (y in 35..65) for (x in listOf(412, 809)) pixels[y * 1200 + x] = 0xffffff
        assertFalse(BattleSignals.bossBarVisible(screen))
        for (x in 430..790) pixels[37 * 1200 + x] = 0x0fddaf
        assertTrue(BattleSignals.bossBarVisible(screen))
        pixels[75 * 1200 + 435] = 0
        assertFalse(BattleSignals.bossBarVisible(screen))
    }

    private fun glyph() {
        // Coarse white-pixel occupancy from a Korean tablet HUD.
        val counts = listOf(
            0,0,0,2,0,0, 0,2,9,24,5,0, 0,29,25,30,20,0, 0,36,3,18,0,0,
            0,25,30,23,4,0, 0,0,17,23,33,0, 0,0,12,6,31,2,
            0,25,33,32,28,0, 0,0,21,5,0,0, 0,0,2,0,0,0,
        )
        counts.forEachIndexed { i, n ->
            repeat(n) { p -> pixels[(34 + i / 6 * 6 + p / 6) * 1200 + 30 + i % 6 * 6 + p % 6] = 0xffffff }
        }
    }

    private fun square(cx: Int, cy: Int, red: Int = 0xff0000) {
        for (x in -18..18) for (y in -18..18) {
            val d = maxOf(kotlin.math.abs(x), kotlin.math.abs(y))
            pixels[(cy + y) * 1200 + cx + x] = when (d) {
                in 13..14 -> 0xffffff
                in 10..17 -> red
                else -> 0
            }
        }
    }

    @Test fun requiresAnchorsAndHollowCloseRedOutline() {
        assertNull(BattleSignals.cashBox(ArrayFrame(1080, 2400, IntArray(0))))
        assertNull(BattleSignals.cashBox(screen))
        glyph()
        assertEquals(Box(67, 28, 290, 98), BattleSignals.cashBox(screen))
        square(700, 480)
        assertNull(BattleSignals.nearbyRedSquares(screen))
        for (x in 590..610) for (y in 470..490) pixels[y * 1200 + x] =
            if (x < 600) 0x00ffff else 0xffffff
        square(500, 480, 0x00ff00)
        square(600, 670)
        assertEquals(1, BattleSignals.nearbyRedSquares(screen))
        square(500, 480)
        assertEquals(2, BattleSignals.nearbyRedSquares(screen))
        for (y in 470..490) for (x in 690..710) pixels[y * 1200 + x] = 0xff0000
        assertEquals(1, BattleSignals.nearbyRedSquares(screen))
    }
}
