package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.ScreenRole
import kotlinx.serialization.json.Json
import kotlin.math.abs

/** Only use the display language for initial selection. A managed preset keeps its game language. */
object AutoPreset {
    private val fileName = Regex("""([a-z]{2}(?:-[A-Z]{2})?)-(\d{2,5})x(\d{2,5})\.json""")
    private data class Candidate(val name: String, val error: Double)

    fun choose(files: List<String>, language: String, w: Int, h: Int): String? {
        if (w <= 0 || w >= h) return null
        return files.mapNotNull { name ->
            val (tag, sw, sh) = fileName.matchEntire(name)?.destructured ?: return@mapNotNull null
            if (tag.substringBefore('-') != language) return@mapNotNull null
            val width = sw.toInt()
            val height = sh.toInt()
            if (width <= 0 || height <= width) return@mapNotNull null
            Candidate(name, 10 * abs(height.toDouble() / width - h.toDouble() / w) + abs(width - w).toDouble() / w)
        }.minByOrNull { it.error }?.name
    }

    fun prepare(current: Calibration, name: String, source: Calibration, w: Int, h: Int): Calibration? {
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
        val fitted = PresetScaler(source, w, h).fit().copy(autoPreset = name)
        if (current.autoPreset == name && current.screenWidth == w && current.screenHeight == h &&
            Json.encodeToString(Calibration.serializer(), current) == Json.encodeToString(Calibration.serializer(), fitted)) return null
        return fitted
    }
}
