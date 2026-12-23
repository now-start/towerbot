package com.arisa.towerbot.core

/**
 * Tier exploration already has a time budget. Do not combine it with a new purchase experiment.
 * Bootstrap one matched pair, then spend about one in twenty eligible runs on a challenger.
 * Retain only the most recent unmatched control observation between trials.
 */
internal object TrialBudget {
    fun allow(history: List<RunRecord>, tier: Int, exploringTier: Boolean): Boolean {
        if (exploringTier) return false
        val eligible = history.asReversed().asSequence()
            .filter { it.tier == tier && it.counted && !it.explore }.take(19)
        return eligible.none { it.strategyTrial }
    }
}
