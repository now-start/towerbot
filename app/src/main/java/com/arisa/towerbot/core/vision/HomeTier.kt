package com.arisa.towerbot.core.vision

import com.arisa.towerbot.core.*
import kotlinx.coroutines.withTimeoutOrNull

/** Use one classified HOME frame for the engine and the overlay diagnostic. */
internal object HomeTier {
    data class Reading(val raw: String?, val tier: Int?)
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

        // A lone digit may be invisible to the Latin reader. Require a complete label,
        // without the record/best-wave line below. Never guess from the last battle.
        suspend fun label(box: Box): Int? {
            val text = labels.readLabel(shot, box)?.trim() ?: return null
            return korean.matchEntire(text)?.groupValues?.get(1)?.toInt()
        }
        val confirmed = withTimeoutOrNull(1500) {
            val first = label(Box(509, 1043, 703, 1119)) ?: return@withTimeoutOrNull null
            if (number != null) return@withTimeoutOrNull first.takeIf { it == number }
            if (first in screen.tierDigits || !raw.isNullOrBlank()) return@withTimeoutOrNull null
            first.takeIf { it == label(Box(522, 1049, 695, 1110)) }
        }
        trace("Home tier OCR: ${number ?: "—"} → ${confirmed ?: "?"}")
        return Reading(raw ?: confirmed?.toString(), confirmed)
    }
}
