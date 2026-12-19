package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.Box
import com.arisa.towerbot.core.Frame
import org.junit.Assert.*
import org.junit.Test

class BattleHudTest {
    @Test fun scaledBarsReportHalfHealthOnlyWithFrame() {
        for ((w, h) in listOf(720 to 1600, 1080 to 1920, 1080 to 2400, 1440 to 2560)) {
            var visible = true
            val frame = object : Frame {
                override val width = w
                override val height = h
                override fun argb(x: Int, y: Int): Int {
                    require(x in 0 until w && y in 0 until h)
                    val col = x * 1080 / w
                    return when {
                        !visible -> 0
                        col in 30..35 || col in 510..515 -> 0xffffff
                        col in 40..272 -> 0x10e6b6
                        else -> 0
                    }
                }
            }
            val wave = Box(w/2, h - 887*w/1080, w*3/4, h - 830*w/1080)
            val hud = requireNotNull(BattleHud.resolve(frame, wave))
            assertEquals(0.5, hud.health(frame)!!, 0.03)
            visible = false
            assertNull(hud.health(frame))
            assertNull(BattleHud.resolve(frame, null))
        }
    }
}
