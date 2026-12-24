package com.arisa.towerbot.core

import org.junit.Assert.*
import org.junit.Test

class FarmSummaryTest {
    private val run = RunRecord(1, 60001, 10, 120.0, 120.0, "a", true, 2, "muerte",
        tier = 1, gained = 120.0, minutes = 1.0, preparationMs = 0, purchaseAttempts = 3)

    @Test fun weightedAndBounded() {
        val other = run.copy(endedAt = 180001, minutes = 3.0, preparationMs = 3000)
        val report = FarmSummary.between(listOf(run, other, run.copy(counted = false), run.copy(gained = Double.NaN),
            run.copy(preparationMs = null), run.copy(endedAt = 60000), other.copy(endedAt = 180002)), 60001, 180001)
        assertEquals(2, report.cycles)
        assertEquals(3, report.excluded)
        assertEquals(3600.0, report.perHour!!, 0.01)
        assertEquals(3L, report.preparationSeconds)
        assertEquals(4, report.purchased)
        assertEquals(6, report.attempts)
    }

    @Test fun waveScoreWithoutFinalCoinsStaysOutOfHourlyTotals() {
        val wave = run.copy(coins = null, farmingContext = "active")
        assertEquals(listOf(wave), Farming.comparable(listOf(run, wave, wave.copy(counted = false)), "active"))
        assertNull(FarmSummary.between(listOf(wave), 0, 90000).perHour)
    }

    @Test fun stoppedOrJoinedRunsAreKeptOnlyInTheExcludedCount() {
        val valid = run.copy(learningMetric = "CPH", startWave = 1)
        val excluded = listOf(valid.copy(counted = false), valid.copy(endReason = "bot detenido"),
            valid.copy(endReason = "abandonada"), valid.copy(startWave = 15), valid.copy(startWave = 0))
        val result = FarmSummary.between(excluded + valid, 0, 90000)
        assertEquals(1, result.cycles)
        assertEquals(excluded.size, result.excluded)
        assertEquals(120.0, result.coins, 0.0)
        assertEquals(2, result.purchased)
    }

    @Test fun lateJoinCannotChooseATierOrConsumeItsExplorationBudget() {
        val previous = run.copy(preparationMs = null, minutes = 20.0)
        val joined = run.copy(tier = 2, startWave = 42, explore = true,
            gained = 99999.0, coins = 99999.0, minutes = 20.0)
        val history = listOf(previous, joined, joined.copy(startWave = 1, counted = false),
            joined.copy(startWave = 1, endReason = "bot detenido"),
            joined.copy(startWave = 1, learningMetric = "CPH", coins = null))
        assertEquals(1, TierPlanner.choose(history, 90000, 2, 0.0, 2).tier)
        assertEquals(0.0, TierPlanner.exploreShare(history, 90000), 0.0)
        assertEquals(0, TierPlanner.stats(history, 2..2, 90000).single().runs)
    }

    @Test fun noRateWhenOnlyPartial() {
        assertNull(FarmSummary.between(listOf(run.copy(endReason = "bot detenido")), 0, 90000).perHour)
    }
}
