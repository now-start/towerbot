package com.arisa.towerbot.core

import com.arisa.towerbot.core.Upgrade.*
import com.arisa.towerbot.core.growth.PurchasePlanner
import org.junit.Assert.*
import org.junit.Test

class RecoveryPlanTest {
    private val settings = BotSettings()
    private val policy = "true:true"
    private val visible = setOf(SALUD)
    private val partial = Farming.context(settings, visible, null)
    private val complete = Farming.context(settings, visible + MONEDAS_MUERTE, null)
    private val champion = Strategy("g5", listOf(
        Phase(10, mapOf(SALUD to 1.0)),
        Phase(Int.MAX_VALUE, mapOf(MONEDAS_MUERTE to 2.0, SALUD to 1.0))))
    private val state = LearnerState(champion, evaluations = listOf(Evaluation(champion, 100.0)),
        populationContext = complete)
    private val brain = BrainState(learningContext = complete, adPolicy = policy, tiers = mapOf(1 to state))
        .switchContext(partial, policy, null)
    private fun plan() = requireNotNull(RecoveryPlan.find(brain, partial, policy, 1, emptyList()))

    @Test fun restoredControlNeedsIdenticalEarlyDecisionsAndAnExactMatch() {
        val recovery = plan()
        assertEquals(champion, recovery.champion)
        assertFalse(recovery.eligible)
        val planner = PurchasePlanner(recovery.champion, recovery.stage)
        val first = planner.choose(1, visible)
        recovery.checkChoice(visible, planner, 1, visible, first)
        assertTrue(recovery.equivalent)
        assertNull(recovery.observe(partial, policy, brain))
        assertFalse(recovery.eligible)
        val restored = requireNotNull(recovery.observe(complete, policy, brain))
        assertEquals(state, restored.learner(1))
        assertTrue(recovery.eligible)
    }

    @Test fun missingUpgradeAffectingDecisionVetoesScoringButDoesNotLoseTheDuel() {
        val recovery = plan()
        val planner = PurchasePlanner(champion, null)
        val choice = planner.choose(20, visible)
        recovery.checkChoice(visible, planner, 20, visible, choice)
        assertFalse(recovery.equivalent)
        assertEquals(choice, planner.choose(20, visible))
        assertTrue(planner.totalBought.isEmpty())
        assertEquals(state, recovery.observe(complete, policy, brain)?.learner(1))
        assertFalse(recovery.eligible)
    }

    @Test fun resetAndForeignSettingsCannotRestoreAnOldComparison() {
        val afterReset = plan()
        assertNull(afterReset.observe(complete, policy, BrainState()))
        assertFalse(afterReset.eligible)
        val changed = plan()
        assertNull(changed.observe(partial, "false:true", brain))
        assertNull(changed.observe(complete, policy, brain))
        assertFalse(changed.eligible)
        assertNull(RecoveryPlan.find(brain, partial, policy, 2, emptyList()))
        assertNull(RecoveryPlan.find(brain, complete, policy, 1, emptyList()))
    }
}
