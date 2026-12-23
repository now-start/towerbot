package com.arisa.towerbot.core.simulation

import com.arisa.towerbot.core.Farming
import com.arisa.towerbot.core.Phase
import com.arisa.towerbot.core.RunRecord
import com.arisa.towerbot.core.Strategy
import com.arisa.towerbot.core.Upgrade
import kotlin.math.ln

/** Scenario range, NOT a confidence interval. This type cannot be reported as a RunRecord. */
@kotlinx.serialization.Serializable
data class Forecast(
    val samples: Int,
    val baselineCph: Double,
    val lowCph: Double,
    val centralCph: Double,
    val highCph: Double,
    val conservativeGain: Double,
)

internal data class Mix(val cash: Double, val coins: Double, val survival: Double)

private fun mix(phase: Phase, available: Set<Upgrade>): Mix? {
    var cash = 0.0
    var coins = 0.0
    var survival = 0.0
    for ((key, weight) in phase.weights) {
        if (!weight.isFinite() || weight < 0) return null
        if (key !in available) continue
        when (key) {
            Upgrade.MONEDAS_MUERTE, Upgrade.MONEDAS_OLEADA -> coins += weight
            Upgrade.BONUS_DINERO, Upgrade.DINERO_OLEADA, Upgrade.INTERES_OLEADA,
            Upgrade.ATAQUE_GRATIS, Upgrade.UTILIDAD_GRATIS, Upgrade.DEFENSA_GRATIS -> cash += weight
            else -> survival += weight
        }
    }
    val total = cash + coins + survival
    if (!total.isFinite() || total <= 0) return null
    return Mix(cash / total, coins / total, survival / total)
}

internal data class Scenario(val cph: Double, val waves: Int, val stress: Double)

/** Fixed-length, deterministic relative model. One step is one purchase phase, never one wave. */
class Episode internal constructor(
    private val scenario: Scenario,
    private val limits: List<Int>,
    private val reference: List<Mix>,
    private val available: Set<Upgrade>,
    private val prepShare: Double,
    private val emergencyShare: Double,
) {
    var index = 0
        private set
    var economy = 1.0
        private set
    var safety = 1.0
        private set
    private var coins = 1.0
    internal var valid = true
        private set
    val done get() = !valid || index >= limits.size || (index > 0 && limits[index - 1] >= scenario.waves)

    // Longer survival amortizes setup time. The 0.25 term models a modest late-wave premium.
    internal fun relativeRate(): Double =
        coins * safety * (1.0 + 0.25 * (safety - 1)) / (prepShare + (1.0 - prepShare) * safety)

    /** Incremental log CPH ratio. Summed rewards telescope to the final log ratio. */
    fun step(phase: Phase): Double {
        check(!done)
        val action = mix(phase, available)
        if (action == null || phase.untilWave != limits[index]) {
            valid = false
            return -1.0
        }
        val base = reference[index]
        val start = limits.getOrNull(index - 1) ?: 0
        val end = minOf(scenario.waves, phase.untilWave)
        val share = (end - start).toDouble() / scenario.waves
        val before = relativeRate()
        // Use the previous cash balance for this phase. Cash can help only later phases.
        val extraBudget = economy - 1.0
        val coinDelta = action.coins - base.coins + extraBudget * action.coins
        val defenceDelta = action.survival - base.survival + extraBudget * action.survival
        val pressure = 0.45 + 0.25 * emergencyShare + 0.2 * scenario.stress
        coins = (coins + share * coinDelta * (0.30 - 0.08 * scenario.stress)).coerceIn(0.6, 1.4)
        safety = (safety + share * defenceDelta * pressure).coerceIn(0.55, 1.45)
        economy = (economy + share * (action.cash - base.cash) * 0.65).coerceIn(0.35, 1.65)
        index++
        return ln(relativeRate() / before)
    }
}

/** No random draws, timers, Android APIs or writes. Scenario coefficients are hypotheses. */
class FarmSimulator private constructor(
    private val scenarios: List<Scenario>,
    private val limits: List<Int>,
    private val reference: List<Mix>,
    private val cards: List<String>,
    private val available: Set<Upgrade>,
    private val prepShare: Double,
    private val emergencyShare: Double,
    val samples: Int,
) {
    val baselineCph get() = scenarios[1].cph

    /** 0 adverse, 1 central, 2 favorable. Every call starts with a fresh budget. */
    fun episode(scenario: Int): Episode {
        require(scenario in scenarios.indices)
        return Episode(scenarios[scenario], limits, reference, available, prepShare, emergencyShare)
    }

    fun evaluate(candidate: Strategy): Forecast? {
        if (candidate.cards.orEmpty() != cards || candidate.phases.size != limits.size) return null
        if (candidate.phases.withIndex().any { (i, p) ->
                p.untilWave != limits[i] || mix(p, available) == null
            }) return null
        val results = DoubleArray(scenarios.size)
        var worst = Double.POSITIVE_INFINITY
        for (i in scenarios.indices) {
            val episode = episode(i)
            while (!episode.done) episode.step(candidate.phases[episode.index])
            if (!episode.valid) return null
            val rate = episode.relativeRate()
            worst = minOf(worst, rate - 1.0)
            results[i] = rate * scenarios[i].cph
            if (!results[i].isFinite() || results[i] <= 0) return null
        }
        return Forecast(samples, baselineCph, results.min(), results[1], results.max(),
            (worst * samples / (samples + 6.0)).coerceIn(-0.1, 0.1))
    }

    companion object {
        fun fit(history: List<RunRecord>, tier: Int, context: String, champion: Strategy,
                available: Set<Upgrade>): FarmSimulator? {
            if (tier <= 0 || context.isBlank() || champion.phases.size !in 1..16) return null
            val limits = champion.phases.map { it.untilWave }
            if (limits.first() <= 0 || limits.last() != Int.MAX_VALUE ||
                limits.zipWithNext().any { (a, b) -> a >= b }) return null
            val reference = champion.phases.map { mix(it, available) ?: return null }
            val rows = history.asReversed().asSequence().filter {
                it.counted && !it.explore && it.tier == tier && it.farmingContext == context &&
                    it.strategyId == champion.id && it.cards == champion.cards.orEmpty() &&
                    it.endReason == "muerte" && it.learningMetric == "CPH" && (it.wave ?: 0) > 0 &&
                    it.startedAt < it.endedAt && it.coins != null && it.coins == it.gained &&
                    it.preparationMs != null && it.preparationMs >= 0 && it.minutes != null &&
                    it.preparationMs / 60_000.0 < it.minutes && Farming.rate(it.gained, it.minutes) != null
            }.distinctBy { it.endedAt }.take(24).toList()
            if (rows.size < 3) return null
            val rates = rows.map { it.gained!! / it.minutes!! * 60.0 }.sorted()
            val waves = rows.map { it.wave!! }.sorted()
            // Marginal quartiles are stress inputs, not observed wave/CPH pairs.
            val scenarios = listOf(rows.lastIndex / 4, rows.lastIndex / 2, rows.lastIndex - rows.lastIndex / 4)
                .mapIndexed { i, j -> Scenario(rates[j], waves[j], 1.0 - i) }
            return FarmSimulator(scenarios, limits, reference, champion.cards.orEmpty().toList(), available.toSet(),
                rows.map { it.preparationMs!! / 60_000.0 / it.minutes!! }.average(),
                rows.count { it.emergencyCount > 0 }.toDouble() / rows.size, rows.size)
        }
    }
}
