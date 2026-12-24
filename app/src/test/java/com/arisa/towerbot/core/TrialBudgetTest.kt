package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.*
import com.arisa.towerbot.core.simulation.Forecast
import org.junit.Assert.*
import org.junit.Test

class TrialBudgetTest {
    private val control = RunRecord(0, 60000, 60, 100.0, 100.0, "A", true, 1, "muerte", tier = 1)
    @Test fun explorationAndTrialsRemainSeparate() {
        val trial = control.copy(strategyTrial = true)
        assertFalse(TrialBudget.allow(emptyList(), 1, true))
        assertTrue(TrialBudget.allow(listOf(trial.copy(counted = false)), 1, false))
        assertFalse(TrialBudget.allow(listOf(trial) + List(3) { control }, 1, false))
        assertTrue(TrialBudget.allow(listOf(trial) + List(4) { control }, 1, false))
        assertTrue(TrialBudget.allow(listOf(trial), 2, false))
    }

    private val champion = DefaultStrategy.create().copy(id = "A")
    private val candidate = champion.copy(id = "B")
    private val cph = control.copy(learningMetric = "CPH")
    private val trialRun = cph.copy(strategyTrial = true, strategyId = "B")
    private val prediction = Forecast(3, 100.0, 90.0, 105.0, 120.0, 0.01)
    private val fast = LearnerState(champion, candidate, listOf(100.0), selectionMethod = "GP-UCB + SIM + Q-learning",
        forecast = prediction)

    @Test fun controlAlwaysPrecedesAnAcceleratedTrial() {
        val learner = Learner(minPairs = 5, maxPairs = 5)
        var state = fast.copy(championScores = emptyList())
        val runs = mutableListOf<RunRecord>()
        repeat(4) {
            assertFalse(TrialBudget.allow(runs, 1, false, state))
            state = learner.report(state, "A", 100.0)
            runs.add(cph)
            assertFalse(TrialBudget.allow(runs, 1, true, state))
            assertTrue(TrialBudget.allow(runs, 1, false, state))
            state = learner.report(state, "B", 105.0)
            runs.add(trialRun)
        }
        state = learner.report(state, "A", 100.0)
        // Even if older trials have rolled off, a fifth pair cannot be accelerated.
        assertFalse(TrialBudget.allow(listOf(trialRun, cph), 1, false, state))
    }

    @Test fun onlyQualifiedCphProposalsCanOverrideRegularSpacing() {
        val recent = listOf(trialRun, cph)
        fun allowed(s: LearnerState) = TrialBudget.allow(recent, 1, false, s)
        assertTrue(allowed(fast))
        assertFalse(allowed(fast.copy(challenger = null)))
        assertFalse(allowed(fast.copy(selectionMethod = "SIM")))
        assertFalse(allowed(fast.copy(selectionMethod = "Q-learning")))
        assertFalse(allowed(fast.copy(forecast = null)))
        assertFalse(allowed(fast.copy(forecast = prediction.copy(samples = 2))))
        assertFalse(allowed(fast.copy(forecast = prediction.copy(conservativeGain = Double.NaN))))
        assertFalse(allowed(fast.copy(forecast = prediction.copy(conservativeGain = 0.0))))
        assertFalse(TrialBudget.allow(listOf(trialRun, control), 1, false, fast))
        assertFalse(TrialBudget.allow(listOf(cph, trialRun), 1, false, fast))
        assertFalse(TrialBudget.allow(listOf(cph.copy(strategyId = "old")), 1, false, fast))
    }

    @Test fun severeFirstLossOnlyAllowsRegularRetries() {
        val slow = fast.copy(championScores = listOf(100.0, 100.0), challengerScores = listOf(80.0))
        val recent = listOf(cph, trialRun, cph)
        assertFalse(TrialBudget.allow(recent, 1, false, slow))
        assertTrue(TrialBudget.allow(recent, 1, false, slow.copy(challengerScores = listOf(80.1))))
        assertTrue(TrialBudget.allow(recent + List(3) { cph }, 1, false, slow))
        val later = slow.copy(championScores = List(3) { 100.0 }, challengerScores = listOf(80.0, 130.0))
        assertFalse(TrialBudget.allow(recent + listOf(trialRun, cph), 1, false, later))
    }

    @Test fun rollingLimitIncludesUpcomingTrialAcrossDuelsAndTiers() {
        val full = List(4) { listOf(trialRun, cph) }.flatten() + List(3) { cph }
        assertFalse(TrialBudget.allow(full, 1, false, fast))
        assertFalse(TrialBudget.allow(full, 1, false))
        assertFalse(TrialBudget.allow(full + List(15) { cph.copy(explore = true) }, 1, false, fast))
        assertFalse(TrialBudget.allow(full + List(15) { cph.copy(counted = false) }, 1, false, fast))
        assertTrue(TrialBudget.allow(full + cph, 1, false, fast))
        assertFalse(TrialBudget.allow(full.map { if (it.strategyTrial) it.copy(tier = 2) else it }, 1, false, fast))
        assertFalse(TrialBudget.allow(full + List(20) { cph.copy(tier = 2) }, 1, false, fast))
    }

    @Test fun mostRecentControlIsPairedWithDelayedTrial() {
        val strategy = DefaultStrategy.create()
        val initial = LearnerState(strategy, strategy.copy(id = "B"))
        val learner = Learner(2, 4)
        val delayed = listOf(100.0, 150.0, 130.0).fold(initial) { state, value ->
            learner.report(state, strategy.id, value)
        }
        assertEquals(listOf(130.0), delayed.championScores)
        assertEquals(listOf(170.0), learner.report(delayed, "B", 170.0).challengerScores)
    }

    @Test fun usesOnlyVisibleOptionsAndKeepsEconomyOutOfEmergency() {
        val ready = setOf(Upgrade.ENEMY_ATTACK_SKIP, Upgrade.PACKAGE_CHANCE, Upgrade.SALUD)
        val stage = GrowthStage.BLENDER
        val planner = PurchasePlanner(GrowthProfiles.initial(stage), stage)
        assertEquals(Upgrade.ENEMY_ATTACK_SKIP, planner.choose(8, ready))
        planner.purchased(Upgrade.ENEMY_ATTACK_SKIP)
        planner.updateHealth(0.75)
        assertEquals(Upgrade.PACKAGE_CHANCE, planner.choose(9, ready - Upgrade.SALUD))
        assertTrue(planner.updateHealth(0.4))
        assertEquals(Upgrade.SALUD, planner.choose(10, ready))
        assertNull(planner.choose(10, setOf(Upgrade.ENEMY_ATTACK_SKIP)))
        assertEquals(1, planner.emergencyCount)
        assertEquals(1, planner.totalBought[Upgrade.ENEMY_ATTACK_SKIP])
    }
}
