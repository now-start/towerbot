package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class BattleTierTest {
    private val screen = ScreenDef("run-ko-tablet", "Battle", ScreenRole.IN_RUN, emptyList())
    private val preset = "ko-1200x1920.json"
    private val noOcr = NumberReader { _, _ -> error("unexpected OCR") }
    private val one = intArrayOf(56, 62, 62, 48, 48, 48, 48, 48, 48, 48, 48)
    private val two = intArrayOf(124, 252, 192, 192, 224, 96, 48, 24, 12, 510, 510)

    private fun frame(digit: IntArray, second: Boolean = false, label: Boolean = true,
        width: Int = 1200): Shot {
        val points = mutableSetOf<Pair<Int, Int>>()
        fun draw(x: Int, y: Int, step: Int, rows: IntArray) {
            rows.forEachIndexed { i, bits ->
                for (j in 0..13) if (bits and (1 shl j) != 0) points += (x + step * j) to (y + step * i)
            }
        }
        if (label) draw(634, 1005, 4, intArrayOf(4128, 4910, 5280, 7342, 5280, 4926, 4128))
        draw(694, 1010, 2, digit)
        if (second) draw(715, 1010, 2, one)
        val pixels = object : Frame {
            override val width = width
            override val height = 1920
            override fun argb(x: Int, y: Int) = if ((x to y) in points) 0xffffff else 0x22224c
        }
        return object : Shot { override val frame = pixels }
    }

    @Test fun calibratedDigitsAndOnlyThoseDigitsBypassOcr() = runTest {
        assertEquals(1, BattleTier.read(frame(one), screen, preset, noOcr))
        assertEquals(2, BattleTier.read(frame(two), screen, preset, noOcr))
        assertNull(BattleTier.read(frame(two, label = false), screen, preset, noOcr))
        assertNull(BattleTier.read(frame(two, width = 1080), screen, preset, noOcr))
        assertNull(BattleTier.read(frame(two), screen.copy(role = ScreenRole.HOME), preset, noOcr))
        assertNull(BattleTier.read(frame(two), screen, null, noOcr))
        assertNull(BattleTier.read(frame(two), screen.copy(tierBox = Box(0, 0, 1, 1)), preset, noOcr))
    }

    @Test fun secondDigitCannotBeDroppedAndUnknownValuesNeedAgreement() = runTest {
        val shot = frame(two, second = true)
        assertEquals(21, BattleTier.read(shot, screen, preset, NumberReader { _, _ -> "21" }))
        for (text in listOf("1", "2", "3", "31", "21 104", "21K", null)) {
            assertNull(BattleTier.read(shot, screen, preset, NumberReader { _, _ -> text }))
        }
        var n = 0
        assertNull(BattleTier.read(shot, screen, preset, NumberReader { _, _ ->
            if (n++ == 0) "21" else "22"
        }))
        val other = frame(IntArray(11) { 0x3c })
        assertEquals(8, BattleTier.read(other, screen, preset, NumberReader { _, _ -> "8" }))
        assertNull(BattleTier.read(other, screen, preset, NumberReader { _, _ -> "18" }))
        assertNull(BattleTier.read(other, screen, preset, NumberReader { _, _ -> "1" }))
    }
}
