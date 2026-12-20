package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PresetCodecTest {
    private val korean = File("src/main/assets/presets/ko-1080x2400.json")
    private val preset get() = korean.inputStream().use(PresetCodec::read)

    @Test fun tabletSeparatesRetryAndHomeOnlyResults() {
        val tablet = File(korean.parentFile, "ko-1200x1920.json").inputStream().use(PresetCodec::read)
        val results = tablet.screensOf(ScreenRole.GAME_OVER)
        val retry = results.single { it.tap != it.homeTap }
        val home = results.single { it.tap == it.homeTap }
        assertEquals(Pt(600, 1418), home.tap)
        assertEquals(Pt(365, 1418), retry.tap)
        assertEquals(Pt(833, 1418), retry.homeTap)
        val label = retry.anchors.last().box
        assertTrue(label.left >= 146 && label.right <= 580 && label.top >= 1346 && label.bottom <= 1484)
        assertTrue(retry.waveBox!!.bottom < retry.tierBox!!.top)
    }

    @Test fun koreanRewardsUseSeparateTargets() {
        val c = preset
        val store = requireNotNull(c.storeAd)
        assertEquals(1, c.screensOf(ScreenRole.STORE).size)
        assertTrue(store.offer.box.bottom < store.video.box.top)
        assertTrue(store.video.box.right < c.screenWidth / 2)
        assertTrue(store.video.box.bottom <= store.area.bottom)
        assertTrue(store.battleTab.x < store.tab.x)
        assertEquals(setOf(AdReward.GEMS), c.adButtons.keys)
        assertTrue(c.adButtons.getValue(AdReward.GEMS).box.bottom < requireNotNull(c.upgradeList).top)
    }

    @Test fun roundTripAndLegacyFiles() {
        val files = listOf(korean) + File("../calibraciones").listFiles().orEmpty().filter { it.extension == "json" }
        assertTrue(files.size >= 3)
        for (file in files) {
            val original = file.inputStream().use(PresetCodec::read)
            val bytes = ByteArrayOutputStream()
            PresetCodec.write(original, bytes)
            val restored = PresetCodec.read(bytes.toByteArray().inputStream())
            assertEquals(Json.encodeToString(Calibration.serializer(), original),
                Json.encodeToString(Calibration.serializer(), restored))
        }
    }

    @Test fun rejectUnsafeCoordinatesAndInvalidTemplates() {
        val c = preset
        val anchor = c.screens.first().anchors.first()
        listOf(
            c.copy(gamePackage = "other"),
            c.copy(tabs = mapOf(Tab.ATTACK to Pt(c.screenWidth, 0))),
            c.copy(upgradeList = Box(0, 1, 20, 1)),
            c.copy(tabHeaders = mapOf(Tab.ATTACK to Template(anchor.box, 2, 2, intArrayOf(1))))
        ).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                PresetCodec.read(Json.encodeToString(Calibration.serializer(), invalid).byteInputStream())
            }
        }
    }

    @Test fun rejectOversizedDocument() {
        assertThrows(IllegalArgumentException::class.java) {
            PresetCodec.read(ByteArray(PresetCodec.MAX_BYTES + 1).inputStream())
        }
    }
}
