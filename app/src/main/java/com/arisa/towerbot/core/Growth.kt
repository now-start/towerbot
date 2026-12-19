package com.arisa.towerbot.core

import com.arisa.towerbot.core.Upgrade.*
import kotlin.math.sqrt

enum class GrowthStage { STARTER, TRANSITION, BLENDER }

object Growth {
    private val orbKit = setOf(VEL_ATAQUE, KNOCKBACK_PROB, ESFERAS, ESFERA_VEL)

    fun select(tier: Int, runs: List<RunRecord>, available: Set<Upgrade>): GrowthStage? {
        if (!available.containsAll(setOf(DEF_ABS, ESPINAS, SALUD, DEF_PCT))) return null
        val recent = runs.filter { it.tier == tier && it.endReason == "muerte" }
            .mapNotNull { it.wave?.takeIf { wave -> wave > 0 } }.takeLast(5).sorted()
        val median = if (recent.isEmpty()) 0 else recent[(recent.size - 1) / 2]
        return when {
            available.containsAll(orbKit) && (tier >= 3 || recent.size >= 2 && median >= 120) -> GrowthStage.BLENDER
            tier >= 2 || median >= 60 -> GrowthStage.TRANSITION
            else -> GrowthStage.STARTER
        }
    }

    private val survival = mapOf(DEF_ABS to 6.0, ESPINAS to 4.0, DEF_PCT to 3.0, SALUD to 3.0)
    private val control = mapOf(VEL_ATAQUE to 5.0, KNOCKBACK_PROB to 4.0, KNOCKBACK_FUERZA to 2.0,
        MULTI_PROB to 2.0, ESFERAS to 4.0, ESFERA_VEL to 4.0)
    private val economy = mapOf(BONUS_DINERO to 4.0, DINERO_OLEADA to 3.0, MONEDAS_MUERTE to 2.0)
    private val sustain = mapOf(SALUD to 6.0, DEF_PCT to 5.0, ESPINAS to 3.0, ROBO_VIDA to 2.0)
    private fun Map<Upgrade, Double>.scale(factor: Double) = mapValues { it.value * factor }

    fun initial(stage: GrowthStage) = Strategy(
        id = stage.name.lowercase(),
        phases = when (stage) {
            GrowthStage.STARTER -> listOf(
                Phase(10, economy + survival.scale(0.55)),
                Phase(25, survival + economy.scale(0.35) + (VEL_ATAQUE to 2.0)),
                Phase(Int.MAX_VALUE, survival + (SALUD to 5.0) + (ROBO_VIDA to 2.0) + (VEL_ATAQUE to 2.0)))
            GrowthStage.TRANSITION -> listOf(
                Phase(15, economy + survival.scale(0.4)),
                Phase(45, survival + control.scale(0.5) + (MONEDAS_MUERTE to 2.0)),
                Phase(Int.MAX_VALUE, sustain + control + (DEF_ABS to 2.0)))
            GrowthStage.BLENDER -> listOf(
                Phase(25, economy + control.scale(0.5) + sustain.scale(0.3)),
                Phase(100, control + sustain.scale(0.6) + (MONEDAS_MUERTE to 2.0)),
                Phase(Int.MAX_VALUE, sustain + control.scale(0.45) + (SALUD to 12.0)))
        },
    )

    fun emergency(stage: GrowthStage) = if (stage == GrowthStage.STARTER) survival + (SALUD to 7.0)
        else sustain + (SALUD to 10.0)

    // A bounded price adjustment keeps expensive but essential upgrades eligible.
    fun efficient(weights: Map<Upgrade, Double>, prices: Map<Upgrade, Double>): Map<Upgrade, Double> {
        val known = weights.keys.mapNotNull { prices[it] }.filter { it.isFinite() && it > 0 }.sorted()
        if (known.size < 2) return weights
        val reference = known[known.size / 2]
        return weights.mapValues { (u, weight) ->
            val cost = prices[u]?.takeIf { it.isFinite() && it > 0 } ?: reference
            weight * sqrt(reference / cost).coerceIn(0.5, 2.0)
        }
    }

    data class Result(val tier: Int, val strategy: String, val runs: Int, val rate: Double?, val best: Int?)
    fun results(runs: List<RunRecord>) = runs.filter { it.tier != null && it.counted && it.endReason == "muerte" }
        .groupBy { it.tier!! to it.strategyId }.map { (key, group) ->
            val measured = group.filter { it.minutes != null && it.minutes > 0 && it.gained != null }
            val time = measured.sumOf { it.minutes!! }
            Result(key.first, key.second, group.size, if (time > 0) measured.sumOf { it.gained!! } / time else null,
                group.mapNotNull { it.wave }.maxOrNull())
        }.sortedWith(compareBy<Result> { it.tier }.thenByDescending { it.rate })
}

internal class HealthGuard {
    private var last: Double? = null
    var urgent = false
        private set

    fun update(ratio: Double?): Boolean {
        if (ratio == null || ratio !in 0.0..1.0) return urgent
        val hit = (last ?: ratio) - ratio >= 0.25
        last = ratio
        urgent = ratio <= 0.55 || hit || (urgent && ratio < 0.85)
        return urgent
    }

    companion object {
        // Read above and below the text, with a white frame as a layout check.
        fun ratio(frame: Frame, wave: Box?): Double? {
            if (frame.width != 1080 || frame.height != 2400 || wave == null || wave.top !in 1490..1530) return null
            fun white(x: Int): Boolean {
                val c = frame.argb(x, 1560)
                return (c shr 16 and 255) > 205 && (c shr 8 and 255) > 205 && (c and 255) > 205
            }
            if (!(28..36).any(::white) || !(508..518).any(::white)) return null
            fun filled(x: Int, y: Int): Boolean {
                val c = frame.argb(x, y)
                return (c shr 16 and 255) < 110 && (c shr 8 and 255) > 145 && (c and 255) > 95
            }
            val columns = 44..500 step 4
            val a = columns.count { filled(it, 1550) }
            val b = columns.count { filled(it, 1589) }
            if (kotlin.math.abs(a - b) > 10) return null
            return (a + b) / (2.0 * columns.count())
        }
    }
}
