package com.arisa.towerbot.core

import org.junit.Assert.*
import org.junit.Test

class GrowthTest {
    private val all = Upgrade.entries.toSet()
    private fun runAt(wave: Int, minutes: Double = 1.0) =
        RunRecord(0, 60000, wave, 120.0, 120 / minutes, "a", true, 1, "muerte",
            tier = 1, gained = 120.0, minutes = minutes)

    @Test fun selectsFromTierHistoryAndUnlocks() {
        assertEquals(GrowthStage.STARTER, Growth.select(1, listOf(runAt(35)), all))
        assertEquals(GrowthStage.TRANSITION, Growth.select(1, listOf(runAt(70)), all))
        val runs = listOf(runAt(150), runAt(180), runAt(30))
        assertEquals(GrowthStage.BLENDER, Growth.select(1, runs, all))
        assertEquals(GrowthStage.TRANSITION, Growth.select(1, runs, all - Upgrade.ESFERAS))
        assertEquals(GrowthStage.STARTER, Growth.select(1, runs + List(5) { runAt(40) }, all))
        assertEquals(GrowthStage.TRANSITION, Growth.select(2, runs, all))
        assertNull(Growth.select(1, runs, emptySet()))
    }

    @Test fun restoresEarlierChampionWithoutStaleScores() {
        val original = BrainState().forStage(1, GrowthStage.STARTER)
        val trained = original.with(1, original.learner(1).copy(generation = 7, championScores = listOf(1.0)))
        val next = trained.forStage(1, GrowthStage.BLENDER)
        assertEquals("blender", next.learner(1).champion.id)
        val restored = next.forStage(1, GrowthStage.STARTER).learner(1)
        assertEquals(7, restored.generation)
        assertTrue(restored.championScores.isEmpty())
    }

    @Test fun priceBiasIsBoundedAndMissingValuesAreNeutral() {
        val weights = mapOf(Upgrade.SALUD to 1.0, Upgrade.DEF_ABS to 1.0, Upgrade.ESPINAS to 1.0)
        val scores = Growth.efficient(weights, mapOf(Upgrade.SALUD to 10.0, Upgrade.DEF_ABS to 1000.0))
        assertEquals(2.0, scores.getValue(Upgrade.SALUD), 0.001)
        assertEquals(1.0, scores.getValue(Upgrade.ESPINAS), 0.001)
    }

    @Test fun emergencyHasRecoveryMargin() {
        val hp = HealthGuard()
        assertFalse(hp.update(1.0))
        assertTrue(hp.update(0.7))
        assertTrue(hp.update(null))
        assertTrue(hp.update(0.8))
        assertFalse(hp.update(0.95))
        assertTrue(hp.update(0.45))
    }

    @Test fun resultsWeightByTimeAndExcludePartialBattles() {
        val result = Growth.results(listOf(runAt(30), runAt(60, 3.0), runAt(200).copy(counted = false))).single()
        assertEquals(60.0, result.rate!!, 0.001)
        assertEquals(60, result.best)
    }
}
