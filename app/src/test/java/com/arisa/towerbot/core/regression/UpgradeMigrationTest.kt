package com.arisa.towerbot.core.regression

import com.arisa.towerbot.android.Store
import com.arisa.towerbot.core.*
import com.arisa.towerbot.core.preset.AutoPreset
import com.arisa.towerbot.core.preset.PresetCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class UpgradeMigrationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun tabletFilesSurviveNewWritesWithoutReclassifyingLegacyHistory() {
        val dir = folder.newFolder()
        val preset = "ko-1200x1920.json"
        val supplied = File("src/main/assets/presets/$preset").inputStream().use(PresetCodec::read)
        // Simulate a user-adjusted 0.5.7 tap and an explicitly selected learning goal.
        val manual = supplied.copy(autoPreset = null, tabs = supplied.tabs + (Tab.UTILITY to Pt(757, 1841)))
        File(dir, "calibration.json").writeText(Json.encodeToString(Calibration.serializer(), manual))
        File(dir, "settings.json").writeText(
            """{"stopAtEnabled":true,"stopHour":4,"stopMinute":13,"waveLearningEnabled":true,
                "maxTier":7,"coinAdsEnabled":false,"storeGemAdsEnabled":false,"exploreShare":0.09}""")
        File(dir, "runs.json").writeText(
            """[{"startedAt":100,"endedAt":60100,"wave":111,"coins":8000.0,"coinsPerMinute":8000.0,
            "strategyId":"older","counted":true,"purchases":40,"purchaseAttempts":56,"endReason":"muerte",
            "tier":2,"gained":8000.0,"minutes":1.0,"learningMetric":"oleadas"}]""")
        val store = Store(dir)
        assertNull(AutoPreset.prepare(store.calibration, preset, supplied, 1200, 1920))
        store.updateSettings { it.copy(waveLearningEnabled = false) }
        store.updateCalibration { it.copy() }
        val old = store.runs.single()
        store.addRun(old.copy(startedAt = 60100, endedAt = 120100, learningMetric = "CPH",
            preparationMs = 1200, farmingContext = "cycle2", upgradePurchases = mapOf(Upgrade.SALUD to 4)))
        val loaded = Store(dir)
        with(loaded.settings) {
            assertFalse(waveLearningEnabled)
            assertFalse(coinAdsEnabled)
            assertFalse(storeGemAdsEnabled)
            assertEquals(7, maxTier)
            assertEquals(4, stopHour)
            assertEquals(13, stopMinute)
            assertEquals(0.09, exploreShare, 0.0)
        }
        assertNull(loaded.calibration.autoPreset)
        assertEquals(Pt(757, 1841), loaded.calibration.tabs[Tab.UTILITY])
        assertEquals(manual.availableUpgrades(), loaded.calibration.availableUpgrades())
        assertEquals(2, loaded.runs.size)
        assertEquals(old, loaded.runs.first())
        assertNull(old.farmingContext)
        assertNull(old.preparationMs)
        assertEquals("oleadas", old.learningMetric)
        assertEquals(56, old.purchaseAttempts)
        assertEquals(4, loaded.runs.last().upgradePurchases[Upgrade.SALUD])
    }

    @Test fun legacyPairAndPriorUnlockSetCannotVoteInNextComparison() = runTest {
        for (stale in listOf("false:false:", "cycle2:old-slots")) {
            val dir = folder.newFolder()
            val store = Store(dir)
            val frame = ArrayFrame(100, 200, IntArray(20_000) { 0x00bb00 })
            val anchor = Template.sample(frame, Box(0, 0, 100, 30))
            store.updateCalibration {
                Calibration(screens = listOf(ScreenDef("battle", "battle", ScreenRole.IN_RUN,
                    listOf(anchor), tierBox = Box(0, 40, 50, 55))))
            }
            store.updateSettings { it.copy(waveLearningEnabled = false, tierMode = TierMode.FIXED) }
            val champion = DefaultStrategy.create().copy(id = "saved")
            val old = LearnerState(champion, champion.copy(id = "trial"), listOf(2000.0), listOf(5000.0), 8)
            store.brain = BrainState(tiers = mapOf(1 to old), learningContext = stale)
            val device = object : Device {
                override suspend fun capture() = object : Shot { override val frame = frame }
                override suspend fun tap(p: Pt) = error("No upgrade is calibrated")
                override suspend fun swipe(from: Pt, to: Pt, durationMs: Long) = Unit
                override suspend fun drag(from: Pt, to: Pt, durationMs: Long) = Unit
                override fun launchGame(packageName: String) = Unit
                override fun foregroundPackage() = store.calibration.gamePackage
                override fun ownPackage() = "bot"
                override fun batteryTempC() = 25f
            }
            BotEngine(device, store, NumberReader { _, _ -> "1" }, MutableStateFlow(BotStatus()),
                now = { testScheduler.currentTime }).runLoop(testScheduler.currentTime + 3000)
            val brain = Store(dir).brain
            assertNotEquals(stale, brain.learningContext)
            with(brain.learner(1)) {
                assertEquals("saved", this.champion.id)
                assertEquals(8, generation)
                assertTrue(championScores.isEmpty())
                assertTrue(challengerScores.isEmpty())
                if (stale.startsWith("cycle")) assertNotEquals("trial", challenger?.id)
            }
        }
    }
}
