package com.arisa.towerbot.core.regression

import com.arisa.towerbot.core.*
import org.junit.Assert.*
import org.junit.Test

class TwentyReceiptTest {
    private val game = "com.TechTreeGames.TheTower"
    private fun frame(top: Boolean = true, bottom: Boolean = true, label: Boolean = true,
                      gem: Boolean = true, forty: Boolean = false): Frame {
        val pixels = IntArray(1200 * 1920)
        fun draw(t: Template) {
            val b = t.box
            for (y in b.top until b.bottom) for (x in b.left until b.right) {
                val col = ((x - b.left + 1) * t.cols - 1) / b.width
                val row = ((y - b.top + 1) * t.rows - 1) / b.height
                pixels[y * 1200 + x] = t.rgb[row * t.cols + col]
            }
        }
        fun block(box: Box, rgb: Int) = draw(Template(box, 1, 1, intArrayOf(rgb)))
        if (gem) {
            block(Box(465, 621, 735, 690), 0xff40ff)
            block(Box(465, 690, 735, 750), 0xffffff)
        }
        if (top) block(Box(330, 1560, 870, 1572), 0xffffff)
        if (bottom) block(Box(330, 1722, 870, 1734), 0xffffff)
        if (label) draw(StoreReceipt.receive)
        if (forty) draw(StoreReceipt.forty)
        return ArrayFrame(1200, 1920, pixels)
    }

    @Test fun whiteTwentyCannotResumeOrBypassForegroundAndOcr() {
        val f = frame()
        assertNull(StoreReceipt.button(f))
        assertFalse(StoreReceipt.isForty(f))
        assertEquals(Pt(600, 1647), StoreReceipt.button(f, pendingTwenty = true))
        assertTrue(StoreReceipt.accepts(f, 20, "20", true, game, game))
        for (amount in listOf(null, "", "2O", "40", "20 gems", "120"))
            assertFalse(StoreReceipt.accepts(f, 20, amount, true, game, game))
        assertFalse(StoreReceipt.accepts(f, 20, "20", false, game, game))
        assertFalse(StoreReceipt.accepts(f, 20, "20", true, game, null))
        assertFalse(StoreReceipt.accepts(f, 20, "20", true, game, "store"))
    }

    @Test fun whiteReceiptRequiresBothRimsAndLabelAndGem() {
        assertNull(StoreReceipt.button(frame(top = false), true))
        assertNull(StoreReceipt.button(frame(bottom = false), true))
        assertNull(StoreReceipt.button(frame(label = false), true))
        assertNull(StoreReceipt.button(frame(gem = false), true))
        val event = frame(forty = true)
        assertNull(StoreReceipt.button(event, true))
        assertFalse(StoreReceipt.accepts(event, 20, "20", true, game, game))
        assertEquals(Pt(600, 1647), StoreReceipt.button(event))
        assertTrue(StoreReceipt.accepts(event, 40, null, true, game, game))
        assertFalse(StoreReceipt.accepts(event, 40, "20", true, game, game))
    }
}
