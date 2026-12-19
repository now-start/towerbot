package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.*
import com.arisa.towerbot.core.vision.BattleHud
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PresetBlendTest {
    private val phone = "ko-1080x2400.json"
    private val tablet = "ko-1200x1920.json"
    private val sources = listOf(phone, tablet).associateWith { name ->
        File("src/main/assets/presets/$name").inputStream().use(PresetCodec::read)
    }
    private fun match(w: Int, h: Int) = requireNotNull(AutoPreset.match(sources.keys.toList(), "ko", w, h))
    private fun fit(w: Int, h: Int) = AutoPreset.fit(match(w,h), w, h, sources::getValue)

    @Test fun keepsExactTemplatesAndAvoidsExtrapolation() {
        assertSame(sources[phone], fit(1080, 2400))
        assertSame(sources[tablet], fit(1200, 1920))
        assertEquals(AutoPreset.Match(phone), match(720, 1600))
        assertEquals(AutoPreset.Match(tablet), match(1600, 2560))
        assertEquals(AutoPreset.Match(phone), match(1080, 2520))
        assertEquals(AutoPreset.Match(tablet), match(1536, 2048))
    }

    @Test fun intermediateUsesBothAnchorsWithoutBlendingPixels() {
        val a = PresetScaler(sources.getValue(phone), 1080, 1920).fit()
        val b = PresetScaler(sources.getValue(tablet), 1080, 1920).fit()
        val c = fit(1080, 1920)
        val p = c.tabs.getValue(Tab.UTILITY).x
        assertTrue(p > a.tabs.getValue(Tab.UTILITY).x && p < b.tabs.getValue(Tab.UTILITY).x)
        val header = c.tabHeaders.getValue(Tab.DEFENSE)
        assertArrayEquals(b.tabHeaders.getValue(Tab.DEFENSE).rgb, header.rgb)
        assertEquals(b.screensOf(ScreenRole.GAME_OVER).first().tap, c.screensOf(ScreenRole.GAME_OVER).first().tap)
        assertNotNull(c.storeAd)
        assertEquals(2.0 / 7, match(1080, 1920).fraction, 0.00001)
    }

    @Test fun validatesAcrossPortraitSizes() {
        for (w in listOf(540, 720, 1080, 1200, 1440, 1600)) {
            for (ratio in listOf(1.33, 1.5, 1.6, 1.7, 1.78, 1.85, 1.91, 2.0, 2.1, 2.17, 2.22, 2.4)) {
                val h = (ratio*w).toInt()
                val c = fit(w,h)
                PresetCodec.validate(c)
                val store = requireNotNull(c.storeAd)
                assertTrue(store.offer.box.bottom <= store.video.box.top)
                assertEquals(1, c.screensOf(ScreenRole.STORE).size)
                assertTrue(c.adButtons.containsKey(AdReward.GEMS))
                assertTrue(c.missing().isEmpty())
                assertEquals(27, c.slots.size)
                val wave = c.screensOf(ScreenRole.IN_RUN).single().waveBox
                val frame = object : Frame {
                    override val width = w
                    override val height = h
                    override fun argb(x: Int, y: Int) = 0
                }
                assertNotNull(BattleHud.resolve(frame, wave))
            }
        }
    }

    @Test fun choosesOnlyMatchingLanguageAndNearestNeighbors() {
        val files = listOf(tablet, phone, "en-1080x1920.json", "ko-1080x2160.json")
        val plan = requireNotNull(AutoPreset.match(files, "ko", 1080, 1920))
        assertEquals(setOf(tablet, "ko-1080x2160.json"), setOf(plan.primary, plan.secondary))
    }
}
