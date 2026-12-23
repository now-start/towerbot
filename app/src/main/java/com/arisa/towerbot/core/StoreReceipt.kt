package com.arisa.towerbot.core

// The tablet header centers the balance next to the gem, shifting shorter values left.
internal fun Box.balanceDigits() = copy(left = (left - height / 2).coerceAtLeast(0))

internal object StoreReceipt {
    // Relative to the observed 400 x 640 portrait layout.
    fun amount(f: Frame) = Box(f.width * 146 / 400, f.height * 365 / 640,
        f.width * 193 / 400, f.height * 401 / 640)

    // Match the entire "40 보석" caption and the 받기 label independently.
    val forty = Template(Box(444, 1098, 756, 1197), 24, 8, intArrayOf(
        0x3f1f55, 0x432059, 0x46215c, 0x48215f, 0x492260, 0x492260, 0x45215c, 0x411f57, 0x3d1f53, 0x3a1e50, 0x371d4d, 0x351d4b, 0x371d4d, 0x3b1e51, 0x411f57, 0x45215c, 0x48225f, 0x4d2364, 0x52246a, 0x57266e, 0x592671, 0x5a2772, 0x58266f, 0x54256b,
        0x3b1e51, 0x3f1f55, 0x43225a, 0x4c2a61, 0x47225e, 0x45215c, 0x533467, 0x5b426d, 0x462d5a, 0x341c4a, 0x321b47, 0x301b46, 0x5b496d, 0x48305c, 0x3c1e52, 0x402056, 0x6e537f, 0x47215e, 0x4c2363, 0x866796, 0x54256c, 0x54256c, 0xa289ae, 0x502467,
        0x371d4d, 0x3a1d50, 0xa89bb2, 0xc5bbcc, 0x44225b, 0x846e92, 0xeceaee, 0xb9b1c0, 0xefedf1, 0x635473, 0x2c1941, 0x2b1940, 0x847990, 0x9488a0, 0x80708e, 0x837291, 0xa293ad, 0x401f56, 0x45215c, 0xb8a9c1, 0x6a477e, 0x9276a0, 0xb29fbc, 0x4c2363,
        0x341c4a, 0x523c65, 0xf0eef2, 0x836f91, 0x664d78, 0x9887a4, 0xbab1c1, 0x311b46, 0xd1ccd5, 0x7b7188, 0x28183d, 0x28183d, 0x82788e, 0x554466, 0x351e4a, 0x39214e, 0x9688a2, 0x3b1e51, 0x745c84, 0xa492af, 0xab98b5, 0x542e6a, 0xa08aac, 0x492260,
        0x311b46, 0xa89eb1, 0xd2ccd7, 0xa295ad, 0xded9e2, 0xa295ad, 0xb7b0bf, 0x2c1942, 0xcfccd4, 0x797086, 0x25173a, 0x25173a, 0x615670, 0x968da0, 0xb3abbb, 0x93889e, 0x7e708c, 0x391f4e, 0x776386, 0x412157, 0x5d3f71, 0x58376c, 0x836a93, 0x46215d,
        0x2d1a43, 0x8e8299, 0xb1a7b9, 0xd1cbd6, 0xeeecf0, 0xb2a9bb, 0xd4d0d8, 0x71667f, 0xe3e1e5, 0x71697e, 0x221737, 0x271c3b, 0x4f4460, 0x514562, 0xa199aa, 0x554666, 0x574668, 0x3c2751, 0x442d58, 0x837191, 0x857293, 0x877395, 0xa899b3, 0x422058,
        0x2b1940, 0x2f1a44, 0x331b48, 0x6f5d7f, 0xa59aae, 0x4e3c60, 0xbab5c1, 0xc4c0c9, 0xb1aeb8, 0x342b47, 0x201634, 0x2b213f, 0x837d8f, 0x857d90, 0x867e92, 0x877e93, 0x887e93, 0x473659, 0x311b46, 0x351c4b, 0x391d4f, 0x3c1e52, 0x9989a5, 0x3f1f55,
        0x29193e, 0x2d1a42, 0x311b47, 0x331b49, 0x311b46, 0x2b1941, 0x26183b, 0x221636, 0x1f1634, 0x1e1633, 0x1e1632, 0x1f1633, 0x201635, 0x221737, 0x251739, 0x26183b, 0x27183c, 0x29183e, 0x2c1941, 0x301b45, 0x341c49, 0x371c4d, 0x4a305e, 0x3a1e50,
    ))
    val receive = Template(Box(522, 1602, 678, 1692), 14, 8, intArrayOf(
        0x0f061b, 0x0f061b, 0x0f061b, 0x0f061b, 0x0f061b, 0x0f071b, 0x0f071a, 0x0f061b, 0x0f061b, 0x0f061b, 0x0f061b, 0x0f061b, 0x0f061b, 0x0f061b,
        0x0c0619, 0x2d2738, 0x211a2d, 0x1b1426, 0x332d3d, 0x615b69, 0x171123, 0x160f22, 0x292234, 0x292334, 0x1a1325, 0x4b4453, 0x2f2839, 0x0d0619,
        0x11061d, 0x625b6a, 0x8b8791, 0x817c87, 0x706977, 0x88828e, 0x5e5766, 0x31253b, 0x6d6374, 0x89818f, 0x716a78, 0x665f6e, 0x40364a, 0x12061e,
        0x090616, 0x5d5b65, 0x4d4a56, 0x3e3b48, 0x6b6973, 0x838189, 0x4a4a54, 0x090616, 0x090616, 0x696670, 0x3e3b47, 0x615f69, 0x3a3643, 0x090616,
        0x130620, 0x2c2037, 0x665e6f, 0x6c6474, 0x40354a, 0x6a6272, 0x1e112a, 0x130620, 0x44394f, 0x847e8b, 0x140720, 0x685f6f, 0x42364b, 0x150620,
        0x0c0618, 0x0c0618, 0x95929a, 0x6f6a77, 0x6f6a77, 0x6e6875, 0x1a1425, 0x4a4553, 0x7d7783, 0x120c1e, 0x0c0618, 0x635f6a, 0x3b3645, 0x0c0618,
        0x10061c, 0x10061b, 0x97929c, 0x746b7b, 0x746b7b, 0x756b7b, 0x2b2034, 0x12071d, 0x10061c, 0x10061c, 0x10061c, 0x655e6c, 0x3f3648, 0x10061c,
        0x0f061a, 0x0f061a, 0x1d1428, 0x251c2f, 0x251c2f, 0x251c2f, 0x140b20, 0x0f061a, 0x0f061a, 0x0f061a, 0x0f061a, 0x20172b, 0x180f23, 0x0f061a,
    ))

    fun isForty(f: Frame): Boolean {
        fun matches(t: Template) = t.distance(f) <= 0.085 && t.similarity(f) >= 0.93
        return f.width == 1200 && f.height == 1920 && matches(forty) && matches(receive)
    }

    // A white 20-gem button has no trusted caption template. It is only a candidate
    // after a live CLAIM. It must never be used for startup recovery or video rewards.
    fun accepts(f: Frame, expected: Int, amount: String?, pendingClaim: Boolean,
                game: String, foreground: String?): Boolean {
        if (!pendingClaim || game.isBlank() || game != foreground) return false
        return when (expected) {
            20 -> amount?.trim() == "20" && !isForty(f)
            40 -> amount?.trim() == "40" || (amount.isNullOrBlank() && isForty(f))
            else -> false
        }
    }

    fun button(f: Frame, pendingTwenty: Boolean = false): Pt? {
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
            count(130, 195, 270, 325, false) < 800) return null
        if (pendingTwenty && f.width == 1200 && f.height == 1920) {
            val top = count(100, 514, 300, 529, false) >= 400
            val bottom = count(100, 569, 300, 584, false) >= 400
            if (top || bottom) {
                if (!top || !bottom || receive.distance(f) > 0.085 ||
                    receive.similarity(f) < 0.93 || isForty(f)) return null
                return Pt(600, 1647)
            }
        }
        // Bright white cores with violet halos can have very few pure pink pixels.
        fun rim(top: Int, bottom: Int) = count(100, top, 300, bottom, true) >= 100 ||
            (count(100, top, 300, bottom, false) >= 400 && isForty(f))
        if (!rim(514, 529) ||
            !rim(569, 584) ||
            (count(170, 532, 230, 565, false) !in 60..900 && !isForty(f))) return null
        return Pt(f.width / 2, f.height * 549 / 640)
    }
}
