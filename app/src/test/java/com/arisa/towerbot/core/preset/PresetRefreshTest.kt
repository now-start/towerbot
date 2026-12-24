package com.arisa.towerbot.core.preset

import com.arisa.towerbot.android.Store
import com.arisa.towerbot.core.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PresetRefreshTest {
    @get:Rule val folder = TemporaryFolder()
    private val name = "ko-1200x1920.json"
    private val bundled = File("src/main/assets/presets/$name").inputStream().use(PresetCodec::read)
    private val previous = bundled.copy(
        autoPreset = name,
        screens = bundled.screens.filterNot { it.role == ScreenRole.POPUP }.map { it.copy(tierDigits = emptyMap()) },
    )

    @Test fun refreshSurvivesDelayedSecondWriterAndRestart() {
        for (serviceFirst in listOf(false, true)) {
            val dir = folder.newFolder()
            val store = Store(dir)
            store.installAutomaticPreset(store.calibration, previous)
            store.updateSettings { it.copy(exploreShare = 0.08) }
            store.brain = store.brain.withLog("preserved")
            val original = store.calibration
            val activity = requireNotNull(AutoPreset.prepare(original, name, bundled, 1200, 1920))
            val service = requireNotNull(AutoPreset.prepare(original, name, bundled, 1200, 1920))
            val first = if (serviceFirst) service else activity
            val last = if (serviceFirst) activity else service
            store.installAutomaticPreset(original, first)
            store.installAutomaticPreset(original, last)
            val restored = Store(dir)
            assertEquals(1, restored.calibration.screensOf(ScreenRole.POPUP).size)
            assertEquals(setOf(1, 2, 3), restored.calibration.screensOf(ScreenRole.HOME).single().tierDigits.keys)
            assertEquals(listOf("preserved"), restored.brain.log)
            assertEquals(0.08, restored.settings.exploreShare, 0.0)
            assertNull(AutoPreset.prepare(restored.calibration, name, bundled, 1200, 1920))
        }
    }

    @Test fun addsThirdDigitWithoutResettingTierSettingsOrLearnedStrategies() {
        val dir = folder.newFolder()
        val store = Store(dir)
        val old = bundled.copy(autoPreset = name, screens = bundled.screens.map {
            it.copy(tierDigits = it.tierDigits - 3)
        })
        store.installAutomaticPreset(store.calibration, old)
        store.updateSettings { it.copy(maxTier = 2, stopHour = 9) }
        val trial = LearnerState(DefaultStrategy.create(), generation = 5, championScores = listOf(1200.0))
        store.brain = BrainState(tiers = mapOf(1 to trial, 2 to trial.copy(generation = 1)))
        val next = requireNotNull(AutoPreset.prepare(store.calibration, name, bundled, 1200, 1920))
        store.installAutomaticPreset(store.calibration, next)
        val restored = Store(dir)
        assertEquals(setOf(1, 2, 3), restored.calibration.screensOf(ScreenRole.HOME).single().tierDigits.keys)
        assertEquals(store.settings, restored.settings)
        assertEquals(2, restored.settings.maxTier)
        assertEquals(9, restored.settings.stopHour)
        assertEquals(trial, restored.brain.tiers[1])
        assertEquals(1, restored.brain.tiers[2]?.generation)
        assertNull(AutoPreset.prepare(restored.calibration, name, bundled, 1200, 1920))
    }

    @Test fun delayedRefreshCannotReplaceManualEdit() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.installAutomaticPreset(store.calibration, previous)
        val original = store.calibration
        val next = requireNotNull(AutoPreset.prepare(original, name, bundled, 1200, 1920))
        store.updateCalibration { it.copy(tabs = it.tabs + (Tab.UTILITY to Pt(800, 1800))) }
        store.installAutomaticPreset(original, next)
        val restored = Store(dir).calibration
        assertNull(restored.autoPreset)
        assertEquals(Pt(800, 1800), restored.tabs[Tab.UTILITY])
    }
}
