package com.arisa.towerbot.core

/** Used once per new pool. Does not affect trial admission or promotion. */
internal class SearchPolicy : CandidateRanker {
    var method = "evolution"
        private set

    override fun select(champion: Strategy, candidates: List<Strategy>, history: List<Evaluation>): Strategy? {
        val estimates = BayesianRanker.estimate(history, candidates)
        if (estimates.isEmpty()) return null
        method = "GP-UCB"
        return estimates.maxByOrNull { it.value.priority }?.key
    }
}
