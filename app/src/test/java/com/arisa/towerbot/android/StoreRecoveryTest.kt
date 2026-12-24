package com.arisa.towerbot.android

import com.arisa.towerbot.core.BrainState
import com.arisa.towerbot.core.DefaultStrategy
import com.arisa.towerbot.core.LearnerState
import com.arisa.towerbot.core.RunRecord
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreRecoveryTest {
    @get:Rule val folder = TemporaryFolder()
    private val run = RunRecord(1, 60001, 20, 100.0, 100.0, "test", true, 1, "muerte")

    private val measured = run.copy(tier = 2, gained = 100.0, startWave = 1, minutes = 1.0,
        learningMetric = "CPH", preparationMs = 0, farmingContext = "cycle2:test")

    @Test fun onlyStoppedBotMayCorrectAndRestoreWithMirrors() {
        val dir = folder.newFolder()
        var running = true
        val store = Store(dir) { running }
        store.addRun(measured)
        assertFalse(store.confirmCoins(1, 130.0))
        running = false
        assertFalse(store.confirmCoins(1, Double.NaN))
        assertFalse(store.confirmCoins(1, 100.0))
        assertTrue(store.confirmCoins(1, 130.0))
        assertFalse(File(dir, "coin-correction.json").exists())
        File(dir, "runs.json").writeText("{")
        val restored = Store(dir)
        assertEquals(measured.copy(originalCoins = 100.0, coins = 130.0, gained = 130.0,
            coinsPerMinute = 130.0), restored.runs.single())
        assertTrue(restored.confirmCoins(1, 100.0))
        assertEquals(measured.copy(originalCoins = 100.0), Store(dir).runs.single())
    }

    @Test fun interruptedLedgerWriteReplaysOnceAfterScoreCommit() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.addRun(measured)
        val champion = DefaultStrategy.create().copy(id = measured.strategyId)
        store.brain = BrainState(learningContext = measured.farmingContext!!, tiers = mapOf(2 to
            LearnerState(champion, champion.copy(id = "trial"), listOf(6000.0),
                populationContext = requireNotNull(measured.farmingContext))))
        val blocked = File(dir, "runs.json.tmp")
        assertTrue(blocked.mkdir())
        assertFalse(store.confirmCoins(1, 130.0))
        assertTrue(store.unsafeToStart)
        assertEquals(listOf(7800.0), store.brain.learner(2).championScores)
        assertEquals(measured, store.runs.single())
        val receipt = File(dir, "coin-correction.json")
        val raw = receipt.readText()
        assertTrue(blocked.delete())
        val restored = Store(dir)
        assertFalse(restored.unsafeToStart)
        assertFalse(receipt.exists())
        assertEquals(130.0, restored.runs.single().coins!!, 0.0)
        assertEquals(100.0, restored.runs.single().originalCoins!!, 0.0)
        assertEquals(store.brain, restored.brain)
        receipt.writeText(raw) // power lost after both writes but before journal deletion
        val reopened = Store(dir)
        assertEquals(restored.brain, reopened.brain)
        assertEquals(restored.runs, reopened.runs)
        assertFalse(reopened.unsafeToStart)
        assertFalse(receipt.exists())
    }

    @Test fun invalidOrStaleReceiptDoesNotOverwriteHistory() {
        val dir = folder.newFolder()
        Store(dir).addRun(measured)
        for (raw in listOf("{", """{"start":1,"before":90.0,"after":130.0}""")) {
            File(dir, "coin-correction.json").writeText(raw)
            val blocked = Store(dir)
            assertTrue(blocked.unsafeToStart)
            assertFalse(blocked.confirmCoins(1, 120.0))
            assertEquals(measured, blocked.runs.single())
            assertEquals(raw, File(dir, "coin-correction.json").readText())
        }
    }

    @Test fun corruptPrimaryAndMissingPrimaryRecoverWithoutDroppingData() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.brain = store.brain.withLog("first")
        store.brain = store.brain.withLog("latest")
        store.addRun(run)
        store.updateSettings { it.copy(coinAdsEnabled = false) }
        store.updateCalibration { it.copy(screenWidth = 1200) }
        File(dir, "brain.json").writeText("{")
        assertTrue(File(dir, "runs.json").delete())
        File(dir, "settings.json").writeText("not JSON")
        File(dir, "calibration.json").writeText("[")
        val restored = Store(dir)
        assertEquals(store.brain, restored.brain)
        assertEquals(listOf(run), restored.runs)
        assertFalse(restored.settings.coinAdsEnabled)
        assertEquals(1200, restored.calibration.screenWidth)
        assertFalse(restored.unsafeToStart)
        assertEquals(setOf("brain.json", "runs.json", "settings.json", "calibration.json"),
            restored.storageWarnings.value)
        assertTrue(Store(dir).storageWarnings.value.isEmpty())
    }

    @Test fun failedAtomicMoveLeavesPreviousFlowAndBackupIntact() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.brain = store.brain.withLog("saved")
        val old = store.brain
        val file = File(dir, "brain.json")
        assertTrue(file.delete())
        assertTrue(file.mkdir())
        store.brain = old.withLog("not committed")
        assertEquals(old, store.brainFlow.value)
        assertTrue(store.unsafeToStart)
        assertEquals(setOf("brain.json"), store.storageWarnings.value)
        assertFalse(File(dir, "brain.json.tmp").exists())
        assertTrue(file.delete())
        assertEquals(old, Store(dir).brain)
    }

    @Test fun resetInvalidatesPreviousBrainEvenWhenMirrorCannotBeWritten() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.brain = store.brain.withLog("learned")
        store.addRun(run)
        val blocker = File(dir, "brain.json.bak.tmp")
        assertTrue(blocker.mkdir())
        store.resetLearner()
        assertTrue(store.unsafeToStart)
        assertFalse(File(dir, "brain.json.bak").exists())
        assertTrue(blocker.delete())
        // A successful restart seeds a mirror of the RESET state, never the previous one.
        assertEquals(store.brain, Store(dir).brain)
        File(dir, "brain.json").writeText("{")
        val recovered = Store(dir)
        assertEquals(store.brain, recovered.brain)
        assertFalse("learned" in recovered.brain.log)
        assertFalse(recovered.unsafeToStart)
        File(dir, "brain.json").writeText("{")
        File(dir, "brain.json.bak").writeText("{")
        val damaged = Store(dir)
        assertEquals(BrainState(), damaged.brain)
        assertTrue(damaged.unsafeToStart)
        damaged.brain = BrainState().withLog("automatic")
        assertEquals("{", File(dir, "brain.json").readText())
        damaged.resetLearner()
        assertFalse(damaged.unsafeToStart)
        File(dir, "brain.json").writeText("{")
        val restored = Store(dir)
        assertEquals(damaged.brain, restored.brain)
        assertFalse("learned" in restored.brain.log)
        assertEquals(listOf(run), restored.runs)
    }

    @Test fun invalidSettingsAndRunsAreNotOverwrittenByAutomation() {
        val dir = folder.newFolder()
        for (name in listOf("settings.json", "runs.json")) {
            File(dir, name).writeText("bad")
            File(dir, "$name.bak").writeText("bad backup")
        }
        val store = Store(dir)
        assertTrue(store.unsafeToStart)
        assertFalse(store.settings.coinAdsEnabled)
        assertFalse(store.settings.gemAdsEnabled)
        store.raiseMaxTier(10)
        store.addRun(run)
        assertEquals("bad", File(dir, "settings.json").readText())
        assertEquals("bad", File(dir, "runs.json").readText())
        store.updateSettings { it.copy(maxTier = 2) }
        assertEquals(setOf("runs.json"), store.storageWarnings.value)
        assertTrue(store.unsafeToStart)
    }

    @Test fun loadsLegacyFilesAndSeedsMirrorsWithoutLosingUnknownFields() {
        val dir = folder.newFolder()
        val primary = File(dir, "settings.json")
        val backup = File(dir, "settings.json.bak")
        primary.writeText("""{"maxTier":5,"futureField":"preserved"}""")
        assertEquals(5, Store(dir).settings.maxTier)
        assertEquals(primary.readText(), backup.readText())
        backup.writeText("""{"maxTier":3}""")
        assertEquals(5, Store(dir).settings.maxTier)
        primary.writeText("{")
        assertEquals(5, Store(dir).settings.maxTier)
        assertTrue(primary.readText().contains("futureField"))
    }

    @Test fun missingFilesAndNoOpUpdatesDoNotCreateData() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.updateSettings { it.copy() }
        store.brain = store.brain
        store.raiseMaxTier(1)
        assertFalse(store.unsafeToStart)
        assertTrue(store.storageWarnings.value.isEmpty())
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
