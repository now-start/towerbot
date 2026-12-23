package com.arisa.towerbot.core.preset

import com.arisa.towerbot.core.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class AutoPresetTest {
    private val name = "ko-1080x2400.json"
    private val source = File("src/main/assets/presets/$name").inputStream().use(PresetCodec::read)

    @Test fun bundledDialogRequiresIndependentCloseTarget() {
        val name = "ko-1200x1920.json"
        val tablet = File("src/main/assets/presets/$name").inputStream().use(PresetCodec::read)
        val popup = tablet.screensOf(ScreenRole.POPUP).single()
        fun fit(screen: ScreenDef) = AutoPreset.fit(AutoPreset.Match(name), 1200, 1920) {
            tablet.copy(screens = tablet.screens.map { if (it == popup) screen else it })
        }
        assertEquals(popup, fit(popup).screensOf(ScreenRole.POPUP).single())
        assertTrue(fit(popup.copy(tap = Pt(600, 960))).screensOf(ScreenRole.POPUP).isEmpty())
        assertTrue(fit(popup.copy(anchors = popup.anchors.take(1))).screensOf(ScreenRole.POPUP).isEmpty())
    }

    @Test fun matchesLanguageAndResolution() {
        val files = listOf(name, "ko-1200x1920.json", "en-720x1600.json")
        assertEquals("ko-1200x1920.json", AutoPreset.choose(files, "ko", 1200, 1920))
        assertEquals(name, AutoPreset.choose(files, "ko", 720, 1600))
        assertNull(AutoPreset.choose(files, "es", 1080, 2400))
    }

    @Test fun picksNativeTabletProfileAndKeepsPhonePreset() {
        val directory = File("src/main/assets/presets")
        val tabletName = "ko-1200x1920.json"
        val files = requireNotNull(directory.list()).toList()
        assertEquals(tabletName, AutoPreset.choose(files, "ko", 1200, 1920))
        assertEquals(name, AutoPreset.choose(files, "ko", 1080, 2400))
        val tablet = File(directory, tabletName).inputStream().use(PresetCodec::read)
        val old = requireNotNull(AutoPreset.prepare(Calibration(), name, source, 1200, 1920))
        val updated = requireNotNull(AutoPreset.prepare(old, tabletName, tablet, 1200, 1920))
        assertEquals(tabletName, updated.autoPreset)
        assertEquals(27, updated.availableUpgrades().size)
        assertTrue(updated.missing().isEmpty())
        assertTrue(updated.screensOf(ScreenRole.GAME_OVER).any { it.homeTap == it.tap })
        assertEquals(850, updated.tabs.getValue(Tab.UTILITY).x)
        assertNotNull(updated.storeAd)
        assertEquals(1, updated.screensOf(ScreenRole.STORE).size)
        assertEquals(setOf(AdReward.GEMS), updated.adButtons.keys)
        val previous = updated.copy(storeAd = null, adButtons = emptyMap(),
            screens = updated.screens.filterNot { it.role == ScreenRole.STORE })
        val migrated = requireNotNull(AutoPreset.prepare(previous, tabletName, tablet, 1200, 1920))
        assertEquals(updated.storeAd, migrated.storeAd)
        assertEquals(updated.adButtons, migrated.adButtons)
        assertNull(AutoPreset.prepare(migrated, tabletName, tablet, 1200, 1920))
    }

    @Test fun autoFitsFromOriginalAndPreservesManualEdits() {
        val tablet = requireNotNull(AutoPreset.prepare(Calibration(), name, source, 1200, 1920))
        assertEquals(name, tablet.autoPreset)
        assertEquals(1200, tablet.screenWidth)
        assertNull(AutoPreset.prepare(tablet, name, source, 1200, 1920))
        val back = requireNotNull(AutoPreset.prepare(tablet, name, source, 1080, 2400))
        assertEquals(source.tabs, back.tabs)
        assertNull(AutoPreset.prepare(source.copy(tabs = emptyMap()), name, source, 1200, 1920))
    }

    @Test fun updatesUntouchedLegacyPresetOnly() {
        val old = source.copy(screens = source.screens.map {
            if (it.role == ScreenRole.GAME_OVER) it.copy(waveBox = null) else it
        })
        val migrated = requireNotNull(AutoPreset.prepare(old, name, source, 1080, 2400))
        assertNotNull(migrated.screensOf(ScreenRole.GAME_OVER).single().waveBox)
        assertNull(AutoPreset.prepare(old.copy(slots = old.slots.drop(1)), name, source, 1080, 2400))
    }

    @Test fun newSettingsEnableAllAndPreserveCustomLimits() {
        val settings = BotSettings()
        assertTrue(settings.coinAdsEnabled && settings.gemAdsEnabled && settings.storeGemAdsEnabled)
        assertTrue(settings.cardStrategiesEnabled && settings.floatingGemsEnabled && !settings.waveLearningEnabled)
        assertEquals(settings, settings.enableFeatures())
        assertEquals(12, settings.copy(maxTier = 12, gemAdsEnabled = false).enableFeatures().maxTier)
    }
}
