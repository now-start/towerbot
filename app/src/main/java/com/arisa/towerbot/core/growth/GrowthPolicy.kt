package com.arisa.towerbot.core.growth

import com.arisa.towerbot.core.*

import com.arisa.towerbot.core.Upgrade.*

enum class GrowthStage { STARTER, TRANSITION, BLENDER }

/** Thresholds are deliberately independent from the purchase weights. */
data class GrowthPolicy(
    val historySize: Int = 5,
    val transitionWave: Int = 60,
    val blenderWave: Int = 120,
    val transitionTier: Int = 2,
    val blenderTier: Int = 3,
) {
    init {
        require(historySize >= 2 && transitionWave in 1 until blenderWave && transitionTier in 1 until blenderTier)
    }
    private val orbKit = setOf(VEL_ATAQUE, KNOCKBACK_PROB, ESFERAS, ESFERA_VEL)

    fun select(tier: Int, runs: List<RunRecord>, available: Set<Upgrade>): GrowthStage? {
        if (!available.containsAll(setOf(DEF_ABS, ESPINAS, SALUD, DEF_PCT))) return null
        val recent = runs.filter { it.tier == tier && it.endReason == "muerte" }
            .mapNotNull { it.wave?.takeIf { wave -> wave > 0 } }.takeLast(historySize).sorted()
        val median = if (recent.isEmpty()) 0 else recent[(recent.size - 1) / 2]
        return when {
            available.containsAll(orbKit) && (tier >= blenderTier || recent.size >= 2 && median >= blenderWave) -> GrowthStage.BLENDER
            tier >= transitionTier || median >= transitionWave -> GrowthStage.TRANSITION
            else -> GrowthStage.STARTER
        }
    }

    companion object { val default = GrowthPolicy() }
}
