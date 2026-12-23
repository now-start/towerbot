package com.arisa.towerbot.core

import com.arisa.towerbot.core.simulation.FarmSimulator
import com.arisa.towerbot.core.simulation.Forecast

/** Called only on new CPH pools. A forecast can rank a trial but cannot produce a score. */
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

    override fun select(champion: Strategy, candidates: List<Strategy>, history: List<Evaluation>): Strategy? {
        method = "evolution"
        forecast = null
        val sim = FarmSimulator.fit(runs, tier, context, champion, available)
        val pool = candidates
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
        ).joinToString(" + ")
        return selected
    }
}
