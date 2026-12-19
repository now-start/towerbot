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
            return listOf(1080, 1200).map { PortraitHud(frame.width, frame.height, it) }
                .firstOrNull { wave.top in it.y(1490)..it.y(1530) }
        }
    }
}

private class PortraitHud(val width: Int, val height: Int, val referenceWidth: Int) : BattleHud {
    private fun scale(value: Int) = (width * (value.toDouble() / referenceWidth)).roundToInt()
    private fun x(value: Int) = scale(value + (referenceWidth - 1080) / 2)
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
        if (!(28..36).any(::white) || !(508..518).any(::white)) return null
        fun filled(column: Int, row: Int): Boolean {
            val c = frame.argb(x(column), y(row))
            return (c shr 16 and 255) < 110 && (c shr 8 and 255) > 145 && (c and 255) > 95
        }
        val columns = 44..500 step 4
        val a = columns.count { filled(it, 1550) }
        val b = columns.count { filled(it, 1589) }
        if (kotlin.math.abs(a - b) > 10) return null
        return (a + b) / (2.0 * columns.count())
    }
}
