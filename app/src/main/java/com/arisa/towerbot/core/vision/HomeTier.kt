package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import kotlinx.coroutines.withTimeoutOrNull

/** Use one classified HOME frame for the engine and the overlay diagnostic. */
internal object HomeTier {
    data class Reading(val raw: String?, val tier: Int?, val row: Template? = null) {
        fun unchanged(frame: Frame) = row == null ||
            (frame.width == 1200 && frame.height == 1920 && row.distance(frame) == 0.0)
    }
    private val tierLine = Box(509, 1043, 703, 1119)
    private val korean = Regex("""티[ \t]*어[ \t]*([1-9]|[12][0-9]|30)""")

    suspend fun read(
        shot: Shot, screen: ScreenDef, preset: String?, reader: NumberReader,
        labels: UpgradeLabelReader?, trace: (String) -> Unit = {},
    ): Reading {
        if (screen.role != ScreenRole.HOME) return Reading(null, null)
        screen.visualTier(shot.frame)?.let {
            trace("Home tier confirmed visually: $it")
            return Reading(it.toString(), it)
        }
        val raw = screen.tierBox?.let { reader.read(shot, it) }
        val number = raw?.let(NumberParser::parseTier)
        if (labels == null || screen.id != "home-ko-tablet" || preset != "ko-1200x1920.json" ||
            shot.frame.width != 1200 || shot.frame.height != 1920 || screen.tierBox != Box(634, 1050, 709, 1110)) {
            trace("Tier OCR: ${raw ?: "—"} → ${number ?: "?"}")
            return Reading(raw, number)
        }

        // A lone digit may be invisible to the Latin reader. Do not include the
        // best-wave line. A conflicting or malformed reading is never a vote.
        fun label(text: String?) = text?.trim()?.let(korean::matchEntire)?.groupValues?.get(1)?.toInt()
        val confirmed = withTimeoutOrNull(1500) {
            val full = labels.readLabel(shot, tierLine)
            if (full.isNullOrBlank() && number != null && raw.trim() == number.toString()) {
                // If Korean OCR is unavailable, require the entire number in a wider crop.
                val wide = reader.read(shot, Box(623, 1044, 696, 1118))
                return@withTimeoutOrNull number.takeIf { wide?.trim() == it.toString() }
            }
            val first = label(full) ?: return@withTimeoutOrNull null
            if (number != null) return@withTimeoutOrNull first.takeIf { it == number }
            if (first in screen.tierDigits || !raw.isNullOrBlank()) return@withTimeoutOrNull null
            first.takeIf { it == label(labels.readLabel(shot, Box(522, 1049, 695, 1110))) }
        }
        trace("Home tier OCR: ${number ?: "—"} → ${confirmed ?: "?"}")
        // OCR may take long enough for the screen to change. The engine checks this
        // row on a newly classified frame before updating the tier or sending input.
        val row = confirmed?.let { Template.sample(shot.frame, tierLine, maxCells = 64) }
        return Reading(raw ?: confirmed?.toString(), confirmed, row)
    }
}
