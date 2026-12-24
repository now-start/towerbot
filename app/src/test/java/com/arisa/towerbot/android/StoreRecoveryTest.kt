package com.arisa.towerbot.android

import com.arisa.towerbot.core.BrainState
import com.arisa.towerbot.core.RunRecord
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreRecoveryTest {
    @get:Rule val folder = TemporaryFolder()
    private val run = RunRecord(1, 60001, 20, 100.0, 100.0, "test", true, 1, "muerte")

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
