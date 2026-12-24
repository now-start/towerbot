package com.arisa.towerbot.core

import com.arisa.towerbot.core.simulation.FarmSimulator
import com.arisa.towerbot.core.simulation.Forecast

/** A forecast can rank a trial but cannot produce a score. */
internal class SearchPolicy(
    private val runs: List<RunRecord> = emptyList(),
    private val tier: Int = 0,
    private val context: String = "",
    private val available: Set<Upgrade> = emptySet(),
) : CandidateRanker {
    var method = "evolution"
        private set
    var forecast: Forecast? = null
        private set

    /** Revisit an untested pre-simulator nomination once we have a usable baseline.
     * Never mix two challengers in one set of observed pairs. */
    fun refreshPending(state: LearnerState, random: kotlin.random.Random): LearnerState {
        val pending = state.challenger ?: return state
        if (state.populationContext != context || state.challengerScores.isNotEmpty() ||
            state.forecast != null || "Q-learning" in state.selectionMethod ||
            runs.any { it.completedByBot && it.tier == tier && it.farmingContext == context && it.strategyId == pending.id }
        ) return state
        val selected = select(state.champion, listOf(pending), state.evaluations) ?: return state
        if ("Q-learning" !in method || selected === pending) return state
        val id = "g${state.generation + 1}-${random.nextLong().toString(16).removePrefix("-")}-p"
        return state.copy(challenger = selected.copy(id = id, parentId = state.champion.id),
            selectionMethod = method, forecast = forecast).withLog(Journal.TRIAL.line(id))
    }

    override fun select(champion: Strategy, candidates: List<Strategy>, history: List<Evaluation>): Strategy? {
        method = "evolution"
        forecast = null
        val sim = FarmSimulator.fit(runs, tier, context, champion, available)
        val learned = sim?.let { com.arisa.towerbot.core.rl.PhaseQLearner.propose(
            champion, available, it, "q-policy") }?.takeUnless { next ->
            // A deterministic model can return the exact allocation already judged in the same context.
            history.any { it.strategy.phases == next.phases && it.strategy.cards == next.cards }
        }
        val pool = if (learned == null) candidates else candidates + learned
        val estimates = BayesianRanker.estimate(history, pool)
        val forecasts = pool.mapNotNull { p -> sim?.evaluate(p)?.let { p to it } }.toMap()
        if (estimates.isEmpty() && forecasts.values.none { it.conservativeGain > 0.0 }) return null
        val selected = pool.maxByOrNull {
            (estimates[it]?.priority ?: 0.0) + (forecasts[it]?.conservativeGain ?: 0.0)
        } ?: return null
        forecast = forecasts[selected]
        method = listOfNotNull(
            "GP-UCB".takeIf { estimates.isNotEmpty() },
            "SIM".takeIf { forecasts.isNotEmpty() },
            "Q-learning".takeIf { selected === learned },
        ).joinToString(" + ")
        return selected
    }
}
