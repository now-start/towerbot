package com.arisa.towerbot.core

// The tablet header centers the balance next to the gem, shifting shorter values left.
internal fun Box.balanceDigits() = copy(left = (left - height / 2).coerceAtLeast(0))

internal object StoreReceipt {
    // Relative to the observed 400 x 640 portrait layout.
    fun amount(f: Frame) = Box(f.width * 146 / 400, f.height * 365 / 640,
        f.width * 184 / 400, f.height * 401 / 640)

    fun button(f: Frame): Pt? {
        if (f.width <= 0 || f.height <= f.width) return null
        fun count(left: Int, top: Int, right: Int, bottom: Int, pink: Boolean): Int {
            var hits = 0
            for (y in top until bottom) for (x in left until right) {
                val c = f.argb(x * f.width / 400, y * f.height / 640)
                val r = c shr 16 and 255
                val g = c shr 8 and 255
                val b = c and 255
                if (r > 180 && b > 180 && (if (pink) g + 28 < minOf(r, b) else g > 180)) hits++
            }
            return hits
        }
        if (count(130, 195, 270, 325, true) < 600 ||
            count(130, 195, 270, 325, false) < 800 ||
            count(100, 514, 300, 529, true) < 100 ||
            count(100, 569, 300, 584, true) < 100 ||
            count(170, 532, 230, 565, false) !in 60..900) return null
        return Pt(f.width / 2, f.height * 549 / 640)
    }
}
