package com.arisa.towerbot.core.rl

import com.arisa.towerbot.core.Phase
import com.arisa.towerbot.core.RunRecord
import com.arisa.towerbot.core.Strategy
import com.arisa.towerbot.core.Upgrade
import com.arisa.towerbot.core.Upgrade.*
import com.arisa.towerbot.core.simulation.FarmSimulator
import org.junit.Assert.*
import org.junit.Test

class PhaseQLearnerTest {
    @Test fun delayedGainCanOutweighImmediateLossButNeverBootstrapsPastTerminal() {
        val q = PhaseQTable(listOf(2, 2))
        assertEquals(0, q.greedy(0))
        q.update(9, 1, 1.0, null)
        assertEquals(1, q.greedy(9))
        q.update(0, 1, -0.1, 9)
        assertEquals(1, q.greedy(0))
        q.update(1, 1, -0.1, null)
        assertEquals(0, q.greedy(1))
    }

    private val base = Strategy("base", listOf(
        Phase(30, mapOf(BONUS_DINERO to 1.0, MONEDAS_MUERTE to 1.0, SALUD to 1.0)),
        Phase(Int.MAX_VALUE, mapOf(MONEDAS_MUERTE to 1.0, SALUD to 1.0, VEL_ATAQUE to 1.0)),
    ))
    private val available = Upgrade.entries.toSet()
    private val history = List(6) { i ->
        val start = 1L + i * 60_000L
        RunRecord(start, start + 60_000, 100, 1000.0, 1000.0, base.id, true, 10, "muerte",
            tier = 1, gained = 1000.0, minutes = 1.0, preparationMs = 0, learningMetric = "CPH",
            farmingContext = "context")
    }

    @Test fun noRealBaselineOrNoUsefulActionAbstains() {
        fun proposal(runs: List<RunRecord>, keys: Set<Upgrade> = available) =
            PhaseQLearner.propose(base, keys, runs, 1, "context", "trial")
        assertNull(proposal(history.take(2)))
        assertNull(proposal(history.map { it.copy(farmingContext = "stale") }))
        assertNull(proposal(history.map { it.copy(explore = true) }))
        assertNull(proposal(history.map { it.copy(strategyId = "unrelated") }))
        assertNull(proposal(history, setOf(SALUD)))
    }

    @Test fun oneAdverseLossVetoesAnOtherwiseAttractiveChange() {
        val champion = base.copy(phases = listOf(Phase(Int.MAX_VALUE, mapOf(SALUD to 1.0, MONEDAS_MUERTE to 1.0))))
        val sim = requireNotNull(FarmSimulator.fit(history.map { it.copy(preparationMs = 9_000) },
            1, "context", champion, available))
        val moreCoins = champion.copy(phases = listOf(Phase(Int.MAX_VALUE, mapOf(SALUD to 1.0, MONEDAS_MUERTE to 1.2))))
        val forecast = requireNotNull(sim.evaluate(moreCoins))
        assertTrue(forecast.centralCph > forecast.baselineCph)
        assertTrue(forecast.conservativeGain < 0.0)
        assertNull(PhaseQLearner.propose(champion, available, sim, "trial"))
    }

    @Test fun policyCanNominateButCannotPromoteWithoutRealDuels() {
        val active = setOf(MONEDAS_MUERTE, BONUS_DINERO)
        val champion = base.copy(phases = listOf(Phase(Int.MAX_VALUE,
            mapOf(BONUS_DINERO to 1.0, MONEDAS_MUERTE to 1.0))))
        val search = com.arisa.towerbot.core.SearchPolicy(history, 1, "context", active)
        val negative = champion.copy(id = "cash", phases = listOf(Phase(Int.MAX_VALUE, mapOf(BONUS_DINERO to 1.0))))
        val learned = requireNotNull(search.select(champion, listOf(negative), emptyList()))
        assertTrue("Q-learning" in search.method)
        assertTrue(requireNotNull(search.forecast).conservativeGain > 0.0)
        val gate = com.arisa.towerbot.core.Learner(ranker = com.arisa.towerbot.core.CandidateRanker { _, _, _ -> learned })
        val (state, first) = gate.next(com.arisa.towerbot.core.LearnerState(champion), active)
        assertEquals(champion, first)
        assertEquals(champion, state.champion)
        assertEquals(learned.phases, requireNotNull(state.challenger).phases)
        assertTrue(state.evaluations.isEmpty())
        assertTrue(state.challengerScores.isEmpty())
    }

    @Test fun firstUsableBaselineReconsidersOnlyAnUntriedNominee() {
        val active = setOf(MONEDAS_MUERTE, BONUS_DINERO)
        val champion = base.copy(phases = listOf(Phase(Int.MAX_VALUE,
            mapOf(BONUS_DINERO to 1.0, MONEDAS_MUERTE to 1.0))))
        val pending = champion.copy(id = "cash", phases = listOf(Phase(Int.MAX_VALUE, mapOf(BONUS_DINERO to 1.0))))
        val state = com.arisa.towerbot.core.LearnerState(champion, pending, listOf(60_000.0),
            populationContext = "context")
        val search = com.arisa.towerbot.core.SearchPolicy(history, 1, "context", active)
        val random = kotlin.random.Random(2)
        val next = search.refreshPending(state, random)
        assertTrue("Q-learning" in next.selectionMethod)
        assertEquals(state.championScores, next.championScores)
        assertSame(next, search.refreshPending(next, random))
        val inProgress = state.copy(challengerScores = listOf(62_000.0))
        assertSame(inProgress, search.refreshPending(inProgress, random))
        val rejected = state.copy(evaluations = listOf(com.arisa.towerbot.core.Evaluation(
            requireNotNull(next.challenger), 48_000.0)))
        assertSame(rejected, search.refreshPending(rejected, random))
    }

    @Test fun deterministicPolicyOnlyChangesAvailableWeightsAndRequiresPositiveStressGain() {
        val active = setOf(MONEDAS_MUERTE, BONUS_DINERO)
        val champion = base.copy(phases = listOf(Phase(Int.MAX_VALUE,
            mapOf(BONUS_DINERO to 1.0, MONEDAS_MUERTE to 1.0, SALUD to 5.0))))
        val sim = requireNotNull(FarmSimulator.fit(history, 1, "context", champion, active))
        fun trial() = PhaseQLearner.propose(champion, active, sim, "trial")
        val proposal = requireNotNull(trial())
        assertEquals(proposal, trial())
        assertEquals(champion.id, proposal.parentId)
        assertEquals("trial", proposal.id)
        assertEquals(champion.cards, proposal.cards)
        assertEquals(Int.MAX_VALUE, proposal.phases.single().untilWave)
        assertEquals(mapOf(BONUS_DINERO to 1.0, MONEDAS_MUERTE to 1.2, SALUD to 5.0),
            proposal.phases.single().weights)
        assertTrue(requireNotNull(sim.evaluate(proposal)).conservativeGain > 0.0)
        assertNull(PhaseQLearner.propose(base, active, sim, "wrong-layout"))
        assertNull(PhaseQLearner.propose(champion, active, sim, champion.id))
    }
}
