package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.*

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.json.Json

/** Shared format for bundled presets and documents selected through Android. */
object PresetCodec {
    const val MAX_BYTES = 4 * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun read(input: InputStream): Calibration {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(bytes.size() + count <= MAX_BYTES)
            bytes.write(buffer, 0, count)
        }
        return json.decodeFromString(Calibration.serializer(), bytes.toString("UTF-8")).also(::validate)
    }

    fun write(preset: Calibration, output: OutputStream) {
        validate(preset)
        val bytes = json.encodeToString(Calibration.serializer(), preset).encodeToByteArray()
        require(bytes.size <= MAX_BYTES)
        output.write(bytes)
    }

    internal fun validate(preset: Calibration) = with(preset) {
        require(gamePackage == Calibration().gamePackage)
        require(screenWidth in 1..16384 && screenHeight in 1..16384)
        require(screens.isNotEmpty() || slots.isNotEmpty())
        fun point(p: Pt) = require(p.x in 0 until screenWidth && p.y in 0 until screenHeight)
        fun box(b: Box) {
            require(b.left in 0 until b.right && b.right <= screenWidth)
            require(b.top in 0 until b.bottom && b.bottom <= screenHeight)
        }
        fun template(t: Template) {
            box(t.box)
            require(t.cols in 1..t.box.width && t.rows in 1..t.box.height)
            require(t.rgb.size == t.cols * t.rows)
        }
        screens.forEach { s ->
            require(s.anchors.isNotEmpty())
            s.anchors.forEach(::template)
            s.tierDigits.forEach { (tier, digit) ->
                require(s.role == ScreenRole.HOME && tier in 1..30)
                template(digit)
            }
            s.adAvailable?.let(::template)
            listOfNotNull(s.tap, s.homeTap, s.tierPrev, s.tierNext).forEach(::point)
            listOfNotNull(s.waveBox, s.coinsBox, s.tierBox).forEach(::box)
        }
        tabs.values.forEach(::point)
        tabHeaders.values.forEach(::template)
        upgradeList?.let(::box)
        slots.forEach {
            require(it.look.box == it.box)
            template(it.look)
            it.button?.let(::box)
        }
        adButtons.values.forEach(::template)
        storeAd?.let {
            point(it.tab)
            point(it.battleTab)
            box(it.area)
            template(it.offer)
            template(it.video)
            it.claim?.let(::template)
            it.gemBalance?.let(::box)
        }
        cards?.let {
            point(it.tab)
            point(it.battleTab)
            box(it.area)
            box(it.countBox)
            it.activeTitles.forEach(::box)
            it.inventoryColumns.forEach(::box)
            it.owned.forEach { card -> template(card.look) }
            require(it.tileHeight in 1..screenHeight && it.slots in 0..it.activeTitles.size)
        }
    }
}
