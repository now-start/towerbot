package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.Box
import com.arisa.towerbot.core.Frame
import com.arisa.towerbot.core.NumberParser

/** Passive observations, called after the game and IN_RUN checks. Unknown is never zero. */
internal object BattleSignals {
    // White-pixel counts in 6 px cells covering the dollar glyph on SM-X236N.
    private val dollar = intArrayOf(
        0, 0, 0, 2, 0, 0,
        0, 2, 9, 24, 5, 0,
        0, 29, 25, 30, 20, 0,
        0, 36, 3, 18, 0, 0,
        0, 25, 30, 23, 4, 0,
        0, 0, 17, 23, 33, 0,
        0, 0, 12, 6, 31, 2,
        0, 25, 33, 32, 28, 0,
        0, 0, 21, 5, 0, 0,
        0, 0, 2, 0, 0, 0,
    )
    private fun white(c: Int) =
        (c shr 16 and 255) > 180 && (c shr 8 and 255) > 180 && (c and 255) > 180

    /** A positive sample only. Missing the short-lived bar never rules out a boss. */
    fun bossBarVisible(frame: Frame): Boolean {
        if (frame.width != 1200 || frame.height != 1920) return false
        for (x in 425..795 step 10) {
            if (!white(frame.argb(x, 26)) || !white(frame.argb(x, 75))) return false
        }
        for (y in 35..65 step 5) {
            if (!white(frame.argb(412, y)) || !white(frame.argb(809, y))) return false
        }
        return (430..790 step 10).count { x ->
            val c = frame.argb(x, 37)
            (c shr 16 and 255) < 50 && (c shr 8 and 255) > 170 && (c and 255) in 130..200
        } >= 4
    }

    fun cashBox(frame: Frame): Box? {
        if (frame.width != 1200 || frame.height != 1920) return null
        var error = 0
        for (i in dollar.indices) {
            val left = 30 + i % 6 * 6
            val top = 34 + i / 6 * 6
            var count = 0
            for (x in left until left + 6) for (y in top until top + 6) {
                if (white(frame.argb(x, y))) count++
            }
            error += kotlin.math.abs(count - dollar[i])
            if (error > 160) return null
        }
        // Isolate the numeric token from both the currency icon and the coin line.
        return Box(67, 28, 290, 98)
    }

    private val cashText = Regex("""(?:0|[1-9]\d{0,3}|(?:0|[1-9]\d{0,2})(?:[.,]\d{1,2})?[KMBTqQsSOND])""")

    fun parseCash(raw: String?): Double? {
        val token = raw?.trim()?.takeIf(cashText::matches) ?: return null
        return NumberParser.parse(token)?.takeIf { it.isFinite() && it >= 0 }
    }

    // The observed portrait playfield is centered at (600,480). Exclude the tower,
    // toolbar and distant perimeter. No attempt to classify bosses or causes of death.
    private const val SIDE = 424
    private const val LEFT = 600 - SIDE / 2
    private const val TOP = 480 - SIDE / 2

    fun nearbyRedSquares(frame: Frame): Int? {
        if (cashBox(frame) == null) return null
        var core = 0
        var outline = 0
        for (y in 459..501) for (x in 579..621) {
            val c = frame.argb(x, y)
            if (white(c)) outline++
            if ((c shr 16 and 255) < 115 && (c shr 8 and 255) > 145 && (c and 255) > 145) core++
        }
        if (core < 8 || outline < 60) return null
        val seen = BooleanArray(SIDE * SIDE)
        val queue = IntArray(seen.size)
        var count = 0
        fun red(x: Int, y: Int): Boolean {
            val c = frame.argb(LEFT + x, TOP + y)
            return (c shr 16 and 255) > 185 && (c shr 8 and 255) < 130 && (c and 255) < 130
        }
        var size = 0
        fun visit(index: Int) {
            if (seen[index]) return
            seen[index] = true
            if (white(frame.argb(LEFT + index % SIDE, TOP + index / SIDE))) queue[size++] = index
        }
        for (seed in seen.indices) {
            if (seen[seed]) continue
            size = 0
            visit(seed)
            if (size == 0) continue
            var minX = SIDE
            var minY = SIDE
            var maxX = 0
            var maxY = 0
            var edge = 0
            var cursor = 0
            while (cursor < size) {
                val i = queue[cursor++]
                val x = i % SIDE
                val y = i / SIDE
                minX = minOf(minX, x)
                minY = minOf(minY, y)
                maxX = maxOf(maxX, x)
                maxY = maxOf(maxY, y)
                if (red(x + 3, y) || red(x - 3, y) || red(x, y - 3) || red(x, y + 3)) edge++
                if (x > 0) visit(i - 1)
                if (x < SIDE - 1) visit(i + 1)
                if (y > 0) visit(i - SIDE)
                if (y < SIDE - 1) visit(i + SIDE)
            }
            if (size !in 140..330 || edge * 10 < size * 9) continue
            val w = maxX - minX + 1
            val h = maxY - minY + 1
            if (w !in 26..40 || h !in 26..40 || kotlin.math.abs(w - h) > 3) continue
            val cx = (minX + maxX) / 2
            val cy = (minY + maxY) / 2
            val dx = cx - SIDE / 2
            val dy = cy - SIDE / 2
            if (dx * dx + dy * dy !in 65 * 65..180 * 180) continue
            var dark = 0
            for (y in cy - 5..cy + 5) for (x in cx - 5..cx + 5) {
                val c = frame.argb(LEFT + x, TOP + y)
                if ((c shr 16 and 255) < 80 && (c shr 8 and 255) < 80 && (c and 255) < 80) dark++
            }
            if (dark >= 100) count++
        }
        return count.takeIf { it > 0 }
    }
}
