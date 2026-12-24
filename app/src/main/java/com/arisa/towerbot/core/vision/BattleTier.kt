package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.Box
import com.arisa.towerbot.core.Frame
import com.arisa.towerbot.core.NumberReader
import com.arisa.towerbot.core.ScreenDef
import com.arisa.towerbot.core.ScreenRole
import com.arisa.towerbot.core.Shot

/** Tier on the Korean tablet HUD. A lone "1" is often unreadable for text OCR. */
internal object BattleTier {
    // Sparse white-pixel samples, rows from top to bottom, bit 0 at the left.
    // These are only meaningful at the exact dimensions and layout below.
    private val label = intArrayOf(0x1020, 0x132e, 0x14a0, 0x1cae, 0x14a0, 0x133e, 0x1020)
    private val one = intArrayOf(0x38, 0x3e, 0x3e, 0x30, 0x30, 0x30, 0x30, 0x30, 0x30, 0x30, 0x30)
    private val two = intArrayOf(0x7c, 0xfc, 0xc0, 0xc0, 0xe0, 0x60, 0x30, 0x18, 0xc, 0x1fe, 0x1fe)
    private val digits = Regex("""[3-9]|[12][0-9]|30""")

    private fun Frame.white(x: Int, y: Int): Boolean {
        val c = argb(x, y)
        return (c shr 16 and 255) >= 160 && (c shr 8 and 255) >= 160 && (c and 255) >= 160
    }

    private fun Frame.matches(x: Int, y: Int, step: Int, columns: Int, rows: IntArray): Boolean {
        var errors = 0
        for (i in rows.indices) {
            var observed = 0
            for (j in 0 until columns) {
                if (white(x + step * j, y + step * i)) observed = observed or (1 shl j)
            }
            errors += (observed xor rows[i]).countOneBits()
            if (errors > 3) return false
        }
        return true
    }

    suspend fun read(shot: Shot, screen: ScreenDef, preset: String?, reader: NumberReader): Int? {
        val f = shot.frame
        if (screen.role != ScreenRole.IN_RUN || screen.id != "run-ko-tablet" || screen.tierBox != null ||
            preset != "ko-1200x1920.json" || f.width != 1200 || f.height != 1920 ||
            !f.matches(634, 1005, 4, 14, label)) return null

        // A second digit rules out a one-digit template, including the prefix of 11 or 21.
        val second = (714..749).any { x -> (1007..1032).any { y -> f.white(x, y) } }
        if (!second) {
            if (f.matches(694, 1010, 2, 9, one)) return 1
            if (f.matches(694, 1010, 2, 9, two)) return 2
        }
        // Higher tiers need two complete, agreeing readings. Never accept the wave below.
        suspend fun number(box: Box) = reader.read(shot, box)?.trim()?.takeIf { digits.matches(it) }?.toInt()
        val first = number(Box(689, 1000, 750, 1034)) ?: return null
        if ((first >= 10) != second) return null
        return first.takeIf { it == number(Box(690, 996, 758, 1035)) }
    }
}
