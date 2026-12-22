package com.arisa.towerbot.core

import org.junit.Assert.*
import org.junit.Test

class StoreReceiptTest {
    @Test fun tabletBalanceIncludesLeadingDigit() {
        val box = Box(510, 14, 687, 87).balanceDigits()
        assertTrue(box.covers(Pt(486, 50)))
        assertFalse(box.covers(Pt(450, 50)))
        assertTrue(verifiedStoreReward(392, 412))
        assertFalse(verifiedStoreReward(92, 12))
    }

    @Test fun requiresGemBothBordersAndLabel() {
        val pixels = IntArray(400 * 640)
        val frame = ArrayFrame(400, 640, pixels)
        fun paint(box: Box, color: Int) {
            for (y in box.top until box.bottom) for (x in box.left until box.right)
                pixels[y * 400 + x] = color
        }
        val pink = 0xff40ff
        paint(Box(106, 520, 294, 523), pink)
        paint(Box(106, 575, 294, 578), pink)
        paint(Box(178, 540, 220, 549), 0xffffff)
        assertNull(StoreReceipt.button(frame))
        paint(Box(155, 207, 245, 230), pink)
        paint(Box(155, 230, 245, 250), 0xffffff)
        assertEquals(Pt(200, 549), StoreReceipt.button(frame))
        paint(Box(106, 575, 294, 578), 0)
        assertNull(StoreReceipt.button(frame))
        assertEquals(Box(438, 1095, 552, 1203), StoreReceipt.amount(ArrayFrame(1200,1920,IntArray(0))))
    }
}
