package com.arisa.towerbot.core.simulation

import com.arisa.towerbot.core.Phase
import com.arisa.towerbot.core.RunRecord
import com.arisa.towerbot.core.Strategy
import com.arisa.towerbot.core.Upgrade
import kotlin.math.exp
import org.junit.Assert.*
import org.junit.Test

class FarmSimulatorTest {
    private val hp = Upgrade.SALUD
    private val coin = Upgrade.MONEDAS_MUERTE
    private val cash = Upgrade.DINERO_OLEADA
    private val champion = Strategy("current", listOf(
        Phase(25, mapOf(hp to 1.0)), Phase(Int.MAX_VALUE, mapOf(hp to 1.0))))
    private val trial = champion.copy(id = "trial", phases = listOf(
        Phase(25, mapOf(cash to 1.0)), Phase(Int.MAX_VALUE, mapOf(hp to 1.0, coin to 1.0))))
    private val history = (1..3).map {
        RunRecord(1, 60000L + it, 100, 100.0 * it, 100.0 * it, "current", true, 5, "muerte",
            tier = 2, gained = 100.0 * it, minutes = 1.0, preparationMs = 0,
            learningMetric = "CPH", farmingContext = "same")
    }
    private fun fit(rows: List<RunRecord> = history, base: Strategy = champion) =
        FarmSimulator.fit(rows, 2, "same", base, setOf(hp, coin, cash))

    @Test fun simulatedRankIsNeverARealScore() {
        val policy = com.arisa.towerbot.core.SearchPolicy(history, 2, "same", setOf(hp, coin, cash))
        val safer = champion.copy(id = "coins", phases = listOf(champion.phases.first(), Phase(Int.MAX_VALUE, mapOf(coin to 1.0))))
        val result = policy.select(champion, listOf(safer, trial), emptyList())
        assertEquals(requireNotNull(fit()).evaluate(requireNotNull(result)), policy.forecast)
        assertTrue(history.all { it.strategyId == champion.id })
        val stale = com.arisa.towerbot.core.SearchPolicy(history, 2, "updated", setOf(hp, coin, cash))
        assertNull(stale.select(champion, listOf(trial), emptyList()))
        assertNull(stale.forecast)
    }

    @Test fun identityPreservesObservedCphAndDoesNotGenerateEvidence() {
        val model = requireNotNull(fit())
        val result = requireNotNull(model.evaluate(champion))
        assertEquals(3, result.samples)
        assertEquals(6000.0, result.lowCph, 0.001)
        assertEquals(12000.0, result.centralCph, 0.001)
        assertEquals(18000.0, result.highCph, 0.001)
        assertEquals(0.0, result.conservativeGain, 0.0)
        assertEquals(model.evaluate(trial), model.evaluate(trial))
        assertEquals(3, history.size)
    }

    @Test fun calibrationCannotBorrowRunsAcrossConditions() {
        val r = history.last()
        for (invalid in listOf(r.copy(tier = 1), r.copy(farmingContext = "other"), r.copy(strategyId = "old"),
            r.copy(explore = true), r.copy(counted = false), r.copy(coins = null), r.copy(cards = listOf("A")),
            r.copy(gained = Double.NaN), r.copy(preparationMs = null), r.copy(learningMetric = "oleadas"),
            r.copy(endReason = "stopped"), r.copy(minutes = 0.0), history.first(),
            r.copy(startWave = 15), r.copy(startWave = 0), r.copy(startWave = 1, counted = false),
            r.copy(preparationMs = 60_000), r.copy(coins = 9999.0))) {
            assertNull(fit(history.take(2) + invalid))
        }
        assertEquals(24, requireNotNull(fit((1..40).map { r.copy(endedAt = 60000L + it) })).samples)
    }

    @Test fun unsupportedChangesCannotBeRanked() {
        val model = requireNotNull(fit())
        assertNull(model.evaluate(trial.copy(cards = listOf("X"))))
        assertNull(model.evaluate(trial.copy(phases = trial.phases.drop(1))))
        for (first in listOf(Phase(26, mapOf(hp to 1.0)), Phase(25, mapOf(coin to Double.NaN)),
            Phase(25, mapOf(Upgrade.DANO to 1.0)))) {
            assertNull(model.evaluate(trial.copy(phases = listOf(first, trial.phases.last()))))
        }
        val episode = model.episode(1)
        assertEquals(-1.0, episode.step(trial.phases.last()), 0.0)
        assertTrue(episode.done)
    }

    @Test fun independentStepsAndStressScenariosMatchForecast() {
        val model = requireNotNull(fit())
        val base = model.episode(1)
        val episode = model.episode(1)
        val first = episode.step(trial.phases.first())
        assertEquals(1, episode.index)
        assertTrue(episode.economy > 1.0 && episode.safety < 1.0)
        assertEquals(1.0, base.economy, 0.0)
        val reward = first + episode.step(trial.phases.last())
        assertTrue(episode.done)
        val result = requireNotNull(model.evaluate(trial))
        assertEquals(exp(reward) * model.baselineCph, result.centralCph, 1e-8)
        assertTrue(result.lowCph <= result.centralCph && result.centralCph <= result.highCph)
        assertTrue(result.conservativeGain in -0.1..0.1)
        val short = requireNotNull(fit(history.map { it.copy(wave = 10) })).episode(1)
        short.step(trial.phases.first())
        assertTrue(short.done)
    }
}
