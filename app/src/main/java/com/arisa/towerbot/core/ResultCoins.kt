package com.arisa.towerbot.core

/** Read the amount on the stable result panel, never a price or the live balance. */
internal object ResultCoins {
    // Fail closed on decimals without a suffix, a missing decimal point or more than one field.
    private val token = Regex("""(?:[0-9]{1,3}(?:[.,][0-9]{1,2})? *[KMBTqQsSOND]|[0-9]{1,3})""")

    internal fun amount(text: String?): Double? = text?.trim()?.takeIf { token.matches(it) }
        ?.let(NumberParser::parse)?.takeIf { it.isFinite() && it > 0 }

    suspend fun read(
        shot: Shot,
        screen: ScreenDef,
        preset: String?,
        reader: NumberReader,
        minimum: Double?,
        trace: (String) -> Unit,
    ): Double? {
        val box = screen.coinsBox ?: return null
        val frame = shot.frame
        if (preset != "ko-1200x1920.json" || frame.width != 1200 || frame.height != 1920 ||
            (screen.id != "end-ko" && screen.id != "end-home-ko")) {
            return reader.read(shot, box)?.let(NumberParser::parse)
        }
        // Keep the leading curve of a three-digit mantissa. Different heights also
        // exercise the enlarged and native-resolution paths of Android TextReader.
        // A measured "798.13K" spans x=823..983. The old box started at 826.
        // The '=' ends at x=786, and the coin icon begins at x=1000.
        val first = Box(box.left - 23, box.top, box.right, box.bottom)
        val second = Box(box.left - 34, box.top - 5, box.right + 2, box.bottom + 5)
        val a = amount(reader.read(shot, first))
        val b = amount(reader.read(shot, second))
        val confirmed = a?.takeIf { it == b && (minimum == null || it >= minimum) }
        trace("Coin read panel=" + screen.id + " wide=$a alternate=$b minimum=$minimum confirmed=$confirmed")
        return confirmed
    }
}
