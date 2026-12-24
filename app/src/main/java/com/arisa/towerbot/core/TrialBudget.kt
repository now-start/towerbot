package com.arisa.towerbot.core

/** The engine supplies comparable history in chronological order, across tiers. */
internal object TrialBudget {
    private const val MAX_TRIALS = 4
    private const val WINDOW = 12
    private const val REGULAR_SPACING = 5

    fun allow(
        history: List<RunRecord>, tier: Int, exploringTier: Boolean, state: LearnerState? = null,
    ): Boolean {
        if (exploringTier) return false
        val eligible = history.asReversed().asSequence().filter { it.completedByBot && !it.explore }
        // Include the prospective trial in both rolling windows. Switching tiers does not reset the cap.
        if (eligible.take(WINDOW - 1).count { it.strategyTrial } >= MAX_TRIALS) return false
        val recent = eligible.filter { it.tier == tier }.take(WINDOW - 1).toList()
        if (recent.count { it.strategyTrial } >= MAX_TRIALS) return false

        if (state != null) {
            val control = recent.firstOrNull() ?: return false
            if (state.challenger == null || control.strategyTrial || control.strategyId != state.champion.id ||
                state.championScores.size != state.challengerScores.size + 1) return false
            if (canAccelerate(state, control)) return true
        }
        return recent.take(REGULAR_SPACING - 1).none { it.strategyTrial }
    }

    private fun canAccelerate(state: LearnerState, control: RunRecord): Boolean {
        val prediction = state.forecast ?: return false
        val methods = state.selectionMethod.split(" + ")
        if ("SIM" !in methods || "Q-learning" !in methods ||
            prediction.samples < 3 || !prediction.conservativeGain.isFinite() || prediction.conservativeGain <= 0.0 ||
            control.learningMetric != "CPH" || state.challengerScores.size >= MAX_TRIALS) return false

        // Any severe loss, including the first pair, ends acceleration for this duel.
        // Leave the acceptance decision to the paired real-run judge.
        return state.championScores.all { it.isFinite() && it > 0.0 } &&
            state.challengerScores.indices.all { i ->
                val observed = state.challengerScores[i]
                observed.isFinite() && observed > 0.8 * state.championScores[i]
            }
    }
}
