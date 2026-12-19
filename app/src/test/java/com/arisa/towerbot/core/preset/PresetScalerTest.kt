package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PresetScalerTest {
    private val korean = File("src/main/assets/presets/ko-1080x2400.json").inputStream().use(PresetCodec::read)

    @Test fun identicalSizeRetainsOriginal() {
        assertSame(korean, PresetScaler(korean, 1080, 2400).fit())
    }

    @Test fun multiplePortraitSizesHaveValidControls() {
        val files = File("../calibraciones").listFiles().orEmpty().filter { it.extension == "json" }
        for (preset in listOf(korean) + files.map { it.inputStream().use(PresetCodec::read) }) {
            for ((w, h) in listOf(720 to 1600, 1080 to 1920, 1440 to 2560, 1440 to 3200, 1080 to 2340, 1200 to 1920)) {
                val result = PresetScaler(preset, w, h).fit()
                assertEquals(preset.availableUpgrades(), result.availableUpgrades())
                assertEquals(preset.screens.map { it.role }, result.screens.map { it.role })
                assertEquals(w, result.screenWidth)
                assertEquals(h, result.screenHeight)
                PresetCodec.validate(result)
            }
        }
    }

    @Test fun shorterDisplayKeepsBattleControlsPinnedToEdges() {
        val result = PresetScaler(korean, 1080, 1920).fit()
        val before = korean.screensOf(ScreenRole.IN_RUN).first()
        val after = result.screensOf(ScreenRole.IN_RUN).first()
        assertEquals(before.anchors.first().box, after.anchors.first().box)
        assertEquals(before.waveBox!!.shifted(-480), after.waveBox)
        assertEquals(korean.slots.first().button!!.shifted(-480), result.slots.first().button)
    }

    @Test fun landscapeIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { PresetScaler(korean, 2400, 1080).fit() }
    }

    @Test fun tabletKeepsStoreButtonAndOfferTogether() {
        val layout = requireNotNull(PresetScaler(korean, 1200, 1920).fit().storeAd)
        assertTrue(layout.offer.box.top >= layout.area.top)
        assertTrue(layout.video.box.bottom <= layout.area.bottom)
        val original = requireNotNull(korean.storeAd)
        val expectedGap = (original.video.box.top - original.offer.box.top) * 1200.0 / 1080
        assertEquals(expectedGap, (layout.video.box.top - layout.offer.box.top).toDouble(), 1.0)
        assertTrue(layout.video.box.right < 600)
    }
}
