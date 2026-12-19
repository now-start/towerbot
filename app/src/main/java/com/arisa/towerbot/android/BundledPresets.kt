package com.arisa.towerbot.android

import android.content.res.AssetManager
import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.preset.AutoPreset
import com.arisa.towerbot.core.preset.PresetCodec

/** Single entry point for packaged JSON files. Document imports are always manual. */
internal class BundledPresets(private val assets: AssetManager) {
    val files by lazy { assets.list("presets").orEmpty().filter { it.endsWith(".json") }.sorted() }
    val languages get() = files.map { it.substringBefore('-') }.distinct()

    fun read(file: String): Calibration {
        require(file in files)
        return assets.open("presets/$file").use(PresetCodec::read).copy(autoPreset = null)
    }

    fun match(language: String, width: Int, height: Int) =
        AutoPreset.match(files, language, width, height)

    fun fit(match: AutoPreset.Match, width: Int, height: Int): Calibration =
        AutoPreset.fit(match, width, height, ::read).copy(autoPreset = match.primary)

    fun automatic(current: Calibration, language: String, width: Int, height: Int): Calibration? {
        val tag = current.autoPreset?.substringBefore('-') ?: language
        val match = match(tag, width, height) ?: return null
        val source = read(match.primary)
        return AutoPreset.prepare(current, match.primary, source, width, height) {
            AutoPreset.fit(match, width, height) { if (it == match.primary) source else read(it) }
        }
    }
}
