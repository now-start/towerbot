package com.arisa.towerbot.core

import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** Geometric mean of real scores in one completed duel. Never a prediction. */
@Serializable
data class Evaluation(val strategy: Strategy, val score: Double)

fun interface CandidateRanker {
    /** May nominate one candidate, or abstain and use ordinary evolution. */
    fun select(champion: Strategy, candidates: List<Strategy>, history: List<Evaluation>): Strategy?
}

/** Bounded steady-state search. Keep elites as donors but never directly promote one. */
internal object Population {
    const val CAPACITY = 6
    const val HISTORY = 16

    fun record(state: LearnerState, challenger: Strategy): List<Evaluation> {
        fun sample(plan: Strategy, scores: List<Double>) = Evaluation(plan, exp(scores.map { ln(it) }.average()))
        val pair = listOf(sample(state.champion, state.championScores), sample(challenger, state.challengerScores))
        return (state.evaluations + pair).filter { it.score.isFinite() && it.score > 0 }.takeLast(HISTORY)
    }

    /** Blend weights at matching phase indices. Never copy a donor's deck or boundaries. */
    fun crossover(base: Strategy, donor: Strategy, available: Set<Upgrade>, id: String): Strategy {
        val phases = base.phases.mapIndexed { index, p ->
            val other = donor.phases[index]
            val weights = p.weights.toMutableMap()
            for ((key, value) in other.weights) {
                if (key in available) weights[key] = (value + (p.weights[key] ?: 0.0)) / 2
            }
            p.copy(weights = weights)
        }
        return base.copy(id = id, parentId = base.id, note = "× ${donor.id}", phases = phases)
    }

    private fun Strategy.valid() = phases.isNotEmpty() && phases.all { p ->
        p.weights.values.all { it.isFinite() && it >= 0 } && p.weights.values.sum().isFinite()
    }

    private fun Strategy.differs(base: Strategy) = phases != base.phases || cards != base.cards

    private fun eligibleProposal(base: Strategy, plan: Strategy, available: Set<Upgrade>): Boolean {
        if (plan.cards != base.cards || plan.phases.size != base.phases.size ||
            !plan.differs(base) || !plan.valid()) return false
        return plan.phases.zip(base.phases).all { (new, old) ->
            new.untilWave == old.untilWave &&
                new.weights.filterKeys { it !in available } == old.weights.filterKeys { it !in available } &&
                (new.weights == old.weights || new.weights.any { (key, weight) -> key in available && weight > 0 })
        }
    }

    fun nominate(
        state: LearnerState, available: Set<Upgrade>, deaths: List<Int>, cards: CardLayout?,
        random: Random, ranker: CandidateRanker?,
    ): LearnerState {
        val base = state.champion
        val history = state.evaluations.filter { it.strategy.valid() && it.score.isFinite() && it.score > 0 }
            .takeLast(HISTORY)
        val donors = history.sortedByDescending { it.score }.map { it.strategy }
            .filter { it.phases.size == base.phases.size && it.phases != base.phases }
            .distinctBy { it.phases }.take(3)
        val deck = base.cards
        val swaps = cards?.owned?.map { it.name }?.filter { it !in deck.orEmpty() }.orEmpty()
        val pool = mutableListOf<Strategy>()
        val prefix = "g${state.generation + 1}-${random.nextLong().toString(16).removePrefix("-")}"
        fun add(plan: Strategy) {
            if (pool.size < CAPACITY && plan.valid() && plan.differs(base) && pool.all { plan.differs(it) }) pool += plan
        }

        for ((index, donor) in donors.withIndex()) {
            add(crossover(base, donor, available, "$prefix-x$index"))
        }
        for (i in 0 until CAPACITY * 3) {
            if (pool.size >= CAPACITY) break
            val id = "$prefix-m$i"
            if (!deck.isNullOrEmpty() && swaps.isNotEmpty() && random.nextBoolean()) {
                val next = deck.toMutableList()
                val added = swaps.random(random)
                val removed = next.set(random.nextInt(next.size), added)
                add(base.copy(id = id, parentId = base.id, cards = next, note = "Cartas: $removed → $added"))
            } else {
                add(Mutator.mutate(base, available, random, id, deaths))
            }
        }
        if (pool.isEmpty()) return state.copy(populationSize = 0)
        val choice = ranker?.select(base, pool.toList(), history)
        val selected = when {
            choice == null -> pool.random(random)
            choice in pool -> choice
            eligibleProposal(base, choice, available) -> choice.copy(id = "$prefix-p", parentId = base.id)
            else -> pool.random(random)
        }
        return state.copy(challenger = selected, populationSize = pool.size).withLog(Journal.TRIAL.line(selected.id))
    }
}
