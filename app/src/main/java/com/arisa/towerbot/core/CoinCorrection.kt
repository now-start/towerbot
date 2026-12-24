package com.arisa.towerbot.core

internal data class Correction(val runs: List<RunRecord>, val brain: BrainState)

/** Pure correction of a user-verified total. Never replays a duel or creates a new sample. */
internal object CoinCorrection {
    // Do not turn the first number of a pasted line, a negative value or an exponent into coins.
    private val input = Regex("""[0-9]+(?:[.,][0-9]+)?(?: *[KMBTqQsSOND])?""")

    fun parseInput(text: String): Double? = text.trim()
        .takeIf { it.length <= 64 && input.matches(it) }
        ?.let(NumberParser::parse)?.takeIf { it.isFinite() && it > 0.0 }

    fun eligible(run: RunRecord): Boolean {
        if (!run.counted || run.endReason != "muerte" || run.learningMetric != "CPH" ||
            run.endedAt <= run.startedAt || run.startedAt < 0 || (run.tier ?: 0) < 1 ||
            run.farmingContext.isNullOrBlank() || run.strategyId.isBlank() ||
            (run.preparationMs ?: -1L) < 0 || (run.startWave != null && run.startWave != 1) ||
            run.coins != run.gained) return false
        val rate = Farming.rate(run.coins, run.minutes) ?: return false
        return rate > 0 && rate == run.coinsPerMinute
    }

    fun apply(runs: List<RunRecord>, brain: BrainState, startedAt: Long, amount: Double): Correction? {
        val index = runs.indices.singleOrNull { runs[it].startedAt == startedAt } ?: return null
        val run = runs[index]
        if (!eligible(run) || amount == run.coins) return null
        val rate = Farming.rate(amount, run.minutes)?.takeIf { it > 0 } ?: return null
        val revised = run.copy(originalCoins = run.originalCoins ?: run.coins, coins = amount,
            gained = amount, coinsPerMinute = rate)
        val updated = runs.toMutableList().also { it[index] = revised }
        val oldScore = requireNotNull(run.coinsPerHour)
        // Tier exploration is recorded but never scored by Learner.report.
        // Several historical controls can share an ID and score, e.g. "blender".
        if (run.explore || runs.any { other ->
                other.startedAt != startedAt && other.counted && !other.explore &&
                    other.learningMetric == "CPH" && other.farmingContext == run.farmingContext &&
                    other.tier == run.tier && other.strategyTrial == run.strategyTrial &&
                    other.strategyId == run.strategyId && other.coinsPerHour == oldScore
            }) return Correction(updated, brain)
        return Correction(updated, patchPending(brain, run, oldScore, rate * 60.0))
    }

    private fun patchPending(brain: BrainState, run: RunRecord, from: Double, to: Double): BrainState {
        val tier = requireNotNull(run.tier)
        val key = requireNotNull(run.farmingContext)
        var matches = 0

        fun patch(state: LearnerState): LearnerState {
            val candidate = state.challenger ?: return state
            if (state.populationContext != key || candidate.id == state.champion.id) return state
            if (run.strategyTrial) {
                if (candidate.id != run.strategyId ||
                    (run.controlId != null && run.controlId != state.champion.id)) return state
            } else if (state.champion.id != run.strategyId) return state

            val scores = if (run.strategyTrial) state.challengerScores else state.championScores
            val replaced = scores.map { score ->
                if (score != from) score else {
                    matches++
                    to
                }
            }
            return if (run.strategyTrial) state.copy(challengerScores = replaced)
            else state.copy(championScores = replaced)
        }

        fun tiers(values: Map<Int, LearnerState>) = values.mapValues { (id, state) ->
            if (id == tier) patch(state) else state
        }
        fun plans(values: Map<String, LearnerState>) = values.mapValues { (id, state) ->
            if (id.startsWith("$tier:")) patch(state) else state
        }

        val active = brain.learningContext == key
        val result = brain.copy(
            tiers = if (active) tiers(brain.tiers) else brain.tiers,
            savedPlans = if (active) plans(brain.savedPlans) else brain.savedPlans,
            archive = brain.archive.map {
                if (it.key != key) it else it.copy(tiers = tiers(it.tiers), plans = plans(it.plans))
            },
        )
        // Score arrays don't contain run IDs. A collision across stages or snapshots
        // is ambiguous even if the two saved LearnerState objects look identical.
        return if (matches == 1) result else brain
    }
}
