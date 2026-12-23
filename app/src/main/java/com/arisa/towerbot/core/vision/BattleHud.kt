package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import kotlin.math.roundToInt

/** Screen geometry is isolated here so new layouts do not change purchase policy. */
internal interface BattleHud {
    fun health(frame: Frame): Double?
    fun priceBox(button: Box): Box?

    companion object {
        fun resolve(frame: Frame, wave: Box?): BattleHud? {
            if (frame.width < 320 || frame.height <= frame.width || wave == null) return null
            // The wave panel and health bar sit on the same bottom-aligned row.
            val scale = (frame.height - wave.top) / 887.0
            if (scale !in frame.width / 1250.0..frame.width / 1040.0) return null
            return PortraitHud(frame.width, frame.height, scale)
        }
    }
}

private class PortraitHud(val width: Int, val height: Int, val scaleFactor: Double) : BattleHud {
    private fun scale(value: Int) = (value * scaleFactor).roundToInt()
    private fun x(value: Int) = (width / 2 + scale(value - 540)).coerceIn(0, width - 1)
    fun y(value: Int) = height - scale(2400 - value)

    override fun priceBox(button: Box): Box? {
        if (button.height < scale(115) || button.left < 0 || button.right > width || button.top < 0 || button.bottom > height) return null
        return button.copy(top = button.bottom - button.height / 3)
    }

    override fun health(frame: Frame): Double? {
        fun white(column: Int): Boolean {
            val c = frame.argb(x(column), y(1560))
            return (c shr 16 and 255) > 205 && (c shr 8 and 255) > 205 && (c and 255) > 205
        }
        if (!(25..40).any(::white) || !(506..520).any(::white)) return null
        fun filled(column: Int, row: Int): Boolean {
            val c = frame.argb(x(column), y(row))
            val red = c shr 16 and 255
            val green = c shr 8 and 255
            val blue = c and 255
            // Recovery packages paint over full HP from the left (observed #544EA4).
            // Keep the dark, empty track out of both fill ranges.
            val recovered = red in 75..93 && green in 69..87 && blue in 155..173
            return recovered || (red < 110 && green > 145 && blue > 95)
        }
        val columns = 44..500 step 4
        val a = columns.count { filled(it, 1550) }
        val b = columns.count { filled(it, 1589) }
        if (kotlin.math.abs(a - b) > 10) return null
        return (a + b) / (2.0 * columns.count())
    }
}
