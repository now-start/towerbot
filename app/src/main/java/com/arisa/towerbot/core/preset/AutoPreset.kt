package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.ScreenRole
import kotlinx.serialization.json.Json
import kotlin.math.abs

/** Only use the display language for initial selection. A managed preset keeps its game language. */
object AutoPreset {
    private val fileName = Regex("""([a-z]{2}(?:-[A-Z]{2})?)-(\d{2,5})x(\d{2,5})\.json""")
    private data class Candidate(val name: String, val ratio: Double, val width: Int)
    data class Match(val primary: String, val secondary: String? = null, val fraction: Double = 0.0)

    fun choose(files: List<String>, language: String, w: Int, h: Int) = match(files, language, w, h)?.primary

    fun match(files: List<String>, language: String, w: Int, h: Int): Match? {
        if (w <= 0 || w >= h) return null
        val target = h.toDouble() / w
        val candidates = files.mapNotNull { name ->
            val (tag, sw, sh) = fileName.matchEntire(name)?.destructured ?: return@mapNotNull null
            if (tag.substringBefore('-') != language) return@mapNotNull null
            val width = sw.toInt()
            val height = sh.toInt()
            if (width <= 0 || height <= width) return@mapNotNull null
            Candidate(name, height.toDouble() / width, width)
        }.sortedBy { abs(it.width - w) }
        val low = candidates.filter { it.ratio <= target }.maxByOrNull { it.ratio }
        val high = candidates.filter { it.ratio >= target }.minByOrNull { it.ratio }
        if (low == null) return high?.let { Match(it.name) }
        if (high == null || low.ratio == high.ratio) return Match(low.name)
        val t = (target - low.ratio) / (high.ratio - low.ratio)
        return if (t <= 0.5) Match(low.name, high.name, t) else Match(high.name, low.name, 1 - t)
    }

    // A transformed welcome dialog must retain distinct title and close targets.
    private fun safeDialogs(preset: Calibration): Calibration {
        val screens = preset.screens.filter { screen ->
            if (screen.id != "daily-welcome-ko") return@filter true
            val tap = screen.tap ?: return@filter false
            if (screen.role != ScreenRole.POPUP || screen.anchors.size != 2) return@filter false
            val (title, close) = screen.anchors.map { it.box }
            !title.overlaps(close) && close.covers(tap) && title.right < close.left
        }
        return if (screens.size == preset.screens.size) preset else preset.copy(screens = screens)
    }

    fun fit(match: Match, w: Int, h: Int, load: (String) -> Calibration): Calibration {
        val main = PresetScaler(load(match.primary), w, h).fit()
        val alternate = match.secondary ?: return safeDialogs(main)
        val other = PresetScaler(load(alternate), w, h).fit()
        return safeDialogs(PresetBlend(match.fraction).combine(main, other))
    }

    fun prepare(
        current: Calibration, name: String, source: Calibration, w: Int, h: Int,
        adapt: () -> Calibration = { PresetScaler(source, w, h).fit() },
    ): Calibration? {
        if (w >= h) return null
        if (current.autoPreset == null && current != Calibration()) {
            // Upgrade only an exact match of the old factory file, including every tap and template.
            if (name != "ko-1080x2400.json") return null
            val legacy = source.copy(screens = source.screens.map {
                if (it.role == ScreenRole.GAME_OVER) it.copy(waveBox = null) else it
            })
            val serializer = Calibration.serializer()
            if (Json.encodeToString(serializer, current) != Json.encodeToString(serializer, legacy)) return null
        }
        val fitted = adapt().copy(autoPreset = name)
        if (current.autoPreset == name && current.screenWidth == w && current.screenHeight == h &&
            Json.encodeToString(Calibration.serializer(), current) == Json.encodeToString(Calibration.serializer(), fitted)) return null
        return fitted
    }
}
