package com.arisa.towerbot.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ResultCoinsTest {
    private val shot = object : Shot {
        override val frame = object : Frame {
            override val width = 1200
            override val height = 1920
            override fun argb(x: Int, y: Int) = 0
        }
    }
    private val normal = Box(826, 1218, 994, 1277)
    private val screen = ScreenDef("end-ko", "Game over", ScreenRole.GAME_OVER, emptyList(), coinsBox = normal)
    private val preset = "ko-1200x1920.json"

    @Test fun onlyOneCompleteGameAmountIsValid() {
        assertEquals(1680000.0, ResultCoins.amount("1,68M")!!, 0.0)
        assertEquals(712.0, ResultCoins.amount("712")!!, 0.0)
        assertEquals(204000.0, ResultCoins.amount("204 K")!!, 0.0)
        for (raw in listOf(null, "", "0", "1.2", "1.234K", "62959K", "640.47", "-4K", "63K/h",
            "2\n629.59K", "9.12M 50", "T2 33K", "3..34K")) assertNull(ResultCoins.amount(raw))
    }

    @Test fun bothExpandedViewsIncludeFirstDigitEvenWhenOriginalIsWrong() = runTest {
        for ((wrong, correct) in listOf("309.74K" to "809.74K", "529.59K" to "629.59K",
            "540.47K" to "640.47K", "1.68M" to "1.68M")) {
            val crops = mutableListOf<Box>()
            val reader = NumberReader { _, crop ->
                crops.add(crop)
                if (crop.left >= normal.left) wrong else correct
            }
            val actual = ResultCoins.read(shot, screen, preset, reader, null) {}
            assertEquals(NumberParser.parse(correct), actual)
            assertEquals(2, crops.distinct().size)
            assertTrue(crops.all { it.left in 787..803 && it.right in 994..999 })
            assertTrue(crops.any { it.height < 64 } && crops.any { it.height >= 64 })
        }
    }

    @Test fun disagreementOrReliableBalanceVetoNeverSubstitutesHudEstimate() = runTest {
        for (other in listOf("529.59K", null, "62959K")) {
            var i = 0
            val reader = NumberReader { _, _ -> if (i++ == 0) "629.59K" else other }
            assertNull(ResultCoins.read(shot, screen, preset, reader, null) {})
        }
        val hud = CoinTracker()
        hud.add(0, 9800000.0)
        hud.add(15000, 9810000.0)
        assertNull(hud.minimumTotal())
        hud.add(1200000, 10410000.0)
        val minimum = requireNotNull(hud.minimumTotal())
        assertNull(ResultCoins.read(shot, screen, preset, NumberReader { _, _ -> "529.59K" }, minimum) {})
        assertEquals(629590.0, ResultCoins.read(shot, screen, preset,
            NumberReader { _, _ -> "629.59K" }, minimum) {}!!, 0.0)
        repeat(4) { hud.add(1210000L + it, 1000.0) }
        hud.add(1300000, 2000.0)
        hud.add(1400000, 3500.0)
        assertNull(hud.minimumTotal())
    }

    @Test fun manualAndOtherLayoutsKeepTheirOwnReaderAndCrop() = runTest {
        val crops = mutableListOf<Box>()
        val reader = NumberReader { _, box -> crops.add(box); "Coins 1.23M" }
        for (name in listOf(null, "ko-1080x2400.json", "es-1200x1920.json")) {
            assertEquals(1230000.0, ResultCoins.read(shot, screen, name, reader, 9999999.0) {}!!, 0.0)
        }
        assertEquals(List(3) { normal }, crops)
    }
}
