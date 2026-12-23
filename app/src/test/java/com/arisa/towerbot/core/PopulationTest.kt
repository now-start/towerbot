package com.arisa.towerbot.core

import kotlin.random.Random
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PopulationTest {
    private val base = DefaultStrategy.create()
    private val upgrades = Upgrade.entries.toSet()

    @Test fun crossoverIsBoundedAndPreservesTheDeckAndUnverifiedWeights() {
        val p = base.phases.last()
        val donor = base.copy(cards = listOf("extra"), phases = base.phases.dropLast(1) +
            p.copy(weights = mapOf(Upgrade.SALUD to 100.0, Upgrade.DANO to 200.0)))
        val mixed = Population.crossover(base, donor, setOf(Upgrade.SALUD), "x")
        assertEquals(75.0, mixed.phases.last().weights.getValue(Upgrade.SALUD), 0.0)
        assertFalse(Upgrade.DANO in mixed.phases.last().weights)
        assertEquals(base.cards, mixed.cards)
        assertEquals(base.phases.map { it.untilWave }, mixed.phases.map { it.untilWave })
    }

    @Test fun realDuelFeedsTheNextPoolAndSelectionCannotPromoteDirectly() {
        var calls = 0
        val learner = Learner(random = Random(12), ranker = CandidateRanker { _, pool, history ->
            calls++
            assertTrue(pool.size in 1..6)
            assertEquals(pool.size, pool.distinctBy { it.phases }.size)
            assertEquals((calls - 1) * 2, history.size)
            pool.first()
        })
        var state = LearnerState(base)
        repeat(4) { i ->
            val (next, plan) = learner.next(state, upgrades)
            assertEquals(base, next.champion)
            assertEquals(1, calls)
            assertTrue(next.evaluations.isEmpty())
            state = learner.report(next, plan.id, if (i % 2 == 0) 100.0 else 200.0)
        }
        assertEquals(base, state.evaluations.first().strategy)
        assertEquals(state.champion, state.evaluations.last().strategy)
        assertEquals(200.0, state.evaluations.last().score, 1e-6)
        learner.next(state, upgrades)
        assertEquals(2, calls)
    }

    @Test fun archiveIsBoundedAndSurvivesReloadButNotChangedConditions() {
        val learner = Learner(random = Random(55), context = "first")
        var state = LearnerState(base)
        repeat(40) {
            val (next, plan) = learner.next(state, upgrades)
            state = learner.report(next, plan.id, 100.0)
        }
        assertEquals(16, state.evaluations.size)
        val saved = Json.encodeToString(LearnerState.serializer(), state)
        assertEquals(state, Json.decodeFromString(LearnerState.serializer(), saved))
        val (reset, _) = Learner(context = "other").next(state, upgrades)
        assertTrue(reset.evaluations.isEmpty())
        assertEquals(base, reset.champion)
    }

    @Test fun injectedPlanCannotAlterUnverifiedUpgradesOrAddCards() {
        val bad = base.copy(cards = listOf("external"))
        val more = base.copy(phases = base.phases.map { it.copy(weights = it.weights + (Upgrade.DANO to 10.0)) })
        for (proposal in listOf(bad, more)) {
            val learner = Learner(random = Random(5), ranker = CandidateRanker { _, _, _ -> proposal })
            val (next, _) = learner.next(LearnerState(base), setOf(Upgrade.SALUD))
            val selected = requireNotNull(next.challenger)
            assertNull(selected.cards)
            assertFalse(selected.phases.any { Upgrade.DANO in it.weights })
        }
    }
}
