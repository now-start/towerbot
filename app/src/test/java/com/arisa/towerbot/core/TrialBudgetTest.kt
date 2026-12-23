package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.*
import org.junit.Assert.*
import org.junit.Test

class TrialBudgetTest {
    private val control = RunRecord(0, 60000, 60, 100.0, 100.0, "A", true, 1, "muerte", tier = 1)
    @Test fun explorationAndTrialsRemainSeparate() {
        val trial = control.copy(strategyTrial = true)
        assertFalse(TrialBudget.allow(emptyList(), 1, true))
        assertTrue(TrialBudget.allow(listOf(trial.copy(counted = false)), 1, false))
        assertFalse(TrialBudget.allow(listOf(trial) + List(18) { control }, 1, false))
        assertTrue(TrialBudget.allow(listOf(trial) + List(19) { control }, 1, false))
        assertTrue(TrialBudget.allow(listOf(trial), 2, false))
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
