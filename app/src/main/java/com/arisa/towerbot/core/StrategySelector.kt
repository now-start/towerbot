package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthPolicy
import kotlin.random.Random

/** A decision uses one snapshot of the available upgrades and comparable history. */
internal class StrategySelector(
    private val memory: BotMemory,
    private val random: Random,
    private val trace: (String) -> Unit,
) {
    fun choose(tier: Int, exploringTier: Boolean, calibration: Calibration, policy: String): Strategy {
        val settings = memory.settings
        val context = Farming.context(settings, calibration)
        val comparable = Farming.comparable(memory.runs, context)
        val previous = memory.brain
        var brain = previous.switchContext(context, policy,
            calibration.cards.takeIf { settings.cardStrategiesEnabled })
        val stage = if (settings.adaptiveGrowth) GrowthPolicy.default.select(tier, comparable, calibration.availableUpgrades()) else null
        brain = brain.forStage(tier, stage)
        trace("Plan tier=$tier stage=$stage context=${context.hashCode()} slots=${calibration.availableUpgrades().size} " +
            "restored=${previous.archive.any { it.key == context && it.policy == policy }}")
        var current = brain.learner(tier)
        val layout = calibration.cards.takeIf { settings.cardStrategiesEnabled }
        if (layout != null) {
            // Un mazo que no se puede poner (carta leída mal, espacio nuevo) nunca tuvo partidas que conservar.
            val deck = layout.fit(current.champion.cards)
            if (deck != current.champion.cards) current = current.copy(
                champion = current.champion.copy(cards = deck), challenger = null, forecast = null,
                championScores = emptyList(), challengerScores = emptyList(), evaluations = emptyList())
            val challenger = current.challenger
            if (challenger != null && layout.fit(challenger.cards) != challenger.cards) {
                current = current.copy(challenger = null, championScores = emptyList(), challengerScores = emptyList())
                    .withLog(Journal.MISSING.line(challenger.id))
            }
        }
        val deaths = comparable.filter { it.tier == tier && it.strategyId == current.champion.id && it.endReason == "muerte" }
            .mapNotNull { it.wave }.takeLast(6)
        val search = if (!settings.waveLearningEnabled) SearchPolicy(memory.runs, tier, context, calibration.availableUpgrades()) else null
        val (next, proposal) = Learner(settings.minPairs, settings.maxPairs, random = random,
            context = context, ranker = search).next(
            search?.refreshPending(current, random) ?: current, calibration.availableUpgrades(),
            deaths, layout,
        )
        val state = if (next.challenger?.id != current.challenger?.id) {
            val method = search?.method ?: "evolution"
            trace("Candidate tier=$tier method=$method pool=${next.populationSize} evaluations=${next.evaluations.size}")
            next.copy(selectionMethod = method, forecast = search?.forecast)
        } else next
        memory.brain = brain.with(tier, state)
        val trial = proposal.id != state.champion.id
        if (trial && !TrialBudget.allow(comparable, tier, exploringTier, state)) {
            trace("Trial deferred tier=$tier candidate=${proposal.id} exploring=$exploringTier")
            return state.champion
        }
        return proposal
    }
}
