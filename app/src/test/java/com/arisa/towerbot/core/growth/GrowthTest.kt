package com.arisa.towerbot.core.growth

import com.arisa.towerbot.core.*

import org.junit.Assert.*
import org.junit.Test

class GrowthTest {
    private val policy = GrowthPolicy.default
    private val all = Upgrade.entries.toSet()
    private fun runAt(wave: Int, minutes: Double = 1.0) =
        RunRecord(0, 60000, wave, 120.0, 120 / minutes, "a", true, 1, "muerte",
            tier = 1, gained = 120.0, minutes = minutes)

    @Test fun selectsFromTierHistoryAndUnlocks() {
        assertEquals(GrowthStage.STARTER, policy.select(1, listOf(runAt(35)), all))
        assertEquals(GrowthStage.TRANSITION, policy.select(1, listOf(runAt(70)), all))
        val runs = listOf(runAt(150), runAt(180), runAt(30))
        assertEquals(GrowthStage.BLENDER, policy.select(1, runs, all))
        assertEquals(GrowthStage.TRANSITION, policy.select(1, runs, all - Upgrade.ESFERAS))
        assertEquals(GrowthStage.STARTER, policy.select(1, runs + List(5) { runAt(40) }, all))
        assertEquals(GrowthStage.TRANSITION, policy.select(2, runs, all))
        assertNull(policy.select(1, runs, emptySet()))
    }

    @Test fun partialHistoryCannotChangeStageOrStrategyResults() {
        val joined = runAt(300).copy(startWave = 110)
        val history = listOf(runAt(17), joined, joined.copy(startWave = 1, counted = false),
            joined.copy(startWave = 1, endReason = "bot detenido"), joined.copy(startWave = 0))
        assertEquals(GrowthStage.STARTER, policy.select(1, history, all))
        val result = StrategyResults.summarize(history).single()
        assertEquals(1, result.runs)
        assertEquals(17, result.best)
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
        val book = PriceBook()
        book.observe(Upgrade.SALUD, "10")
        book.observe(Upgrade.DEF_ABS, "1K")
        val scores = book.adjust(weights)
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

    @Test fun rejectsDroppedDigitsAndCurrencyMisreads() {
        val book = PriceBook()
        val upgrade = Upgrade.DINERO_OLEADA
        assertEquals(56.0, book.observe(upgrade, "$ 56")!!, 0.01)
        assertNull(book.observe(upgrade, "9"))
        assertNull(book.observe(upgrade, null))
        assertNull(book.observe(upgrade, "967"))
        assertEquals(67.0, book.observe(upgrade, "9 67")!!, 0.01)
    }

    @Test fun plannerSwitchesToDefenseAndResumes() {
        val stage = GrowthStage.STARTER
        val planner = PurchasePlanner(GrowthProfiles.initial(stage), stage)
        assertEquals(Upgrade.BONUS_DINERO, planner.choose(1, all))
        assertTrue(planner.updateHealth(0.4))
        assertEquals(Upgrade.SALUD, planner.choose(1, all))
        planner.purchased(Upgrade.SALUD)
        assertTrue(planner.updateHealth(0.9))
        assertEquals(Upgrade.BONUS_DINERO, planner.choose(1, all))
        assertEquals(Upgrade.DEF_ABS, planner.choose(26, all))
    }

    @Test fun resultsWeightByTimeAndExcludePartialBattles() {
        val result = StrategyResults.summarize(listOf(runAt(30), runAt(60, 3.0), runAt(200).copy(counted = false))).single()
        assertEquals(60.0, result.rate!!, 0.001)
        assertEquals(60, result.best)
    }
}
