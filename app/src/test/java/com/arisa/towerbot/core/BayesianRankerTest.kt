package com.arisa.towerbot.core

import org.junit.Assert.*
import org.junit.Test

class BayesianRankerTest {
    private fun plan(id: String, h: Double) = Strategy(id, listOf(Phase(Int.MAX_VALUE,
        mapOf(Upgrade.SALUD to h, Upgrade.DEF_PCT to 1.0))))
    private val high = plan("A", 20.0)
    private val low = plan("B", 0.1)
    private val history = listOf(Evaluation(high, 140.0), Evaluation(low, 70.0))

    @Test fun betterNeighbourOutranksWorseAndNovelHasMoreUncertainty() {
        val near = plan("C", 19.0)
        val novel = plan("D", 1.0)
        val estimates = BayesianRanker.estimate(history, listOf(near, low, novel))
        assertTrue(estimates.getValue(near).priority > estimates.getValue(low).priority)
        assertTrue(estimates.getValue(novel).uncertainty > estimates.getValue(near).uncertainty)
        assertEquals(near, SearchPolicy().select(high, listOf(low, near), history))
    }

    @Test fun sparseAndInvalidSamplesAbstain() {
        val invalid = listOf(Evaluation(low, Double.NaN), Evaluation(low, 0.0), Evaluation(low, Double.POSITIVE_INFINITY))
        assertNull(SearchPolicy().select(high, listOf(low), List(20) { history.first() } + invalid))
        assertTrue(BayesianRanker.estimate(history, listOf(plan("bad", -1.0))).isEmpty())
    }

    @Test fun boundedAndInvariantToCoinScale() {
        val pool = listOf(high, low)
        val recent = List(16) { history[it % 2] }
        val a = BayesianRanker.estimate(recent, pool)
        assertEquals(a, BayesianRanker.estimate(listOf(Evaluation(low, 1e230)) + recent, pool))
        val b = BayesianRanker.estimate(recent.map { it.copy(score = it.score * 1000) }, pool)
        for (p in pool) assertEquals(a.getValue(p).priority, b.getValue(p).priority, 1e-10)
    }
}
