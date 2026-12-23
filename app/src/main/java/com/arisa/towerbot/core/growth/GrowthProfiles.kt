package com.arisa.towerbot.core.growth

import com.arisa.towerbot.core.*

import com.arisa.towerbot.core.Upgrade.*

/** Starting allocations and emergency targets. Strategies remain mutable only through learning. */
object GrowthProfiles {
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

    // These are bounded hypotheses, not game constants. Only verified, ready rows can participate.
    // Prioritize skips early: a skipped level affects subsequent waves. Recovery is a survivability
    // option when health has started to fall. Emergency decisions cannot spend on economy.
    internal fun adapt(base: Map<Upgrade, Double>, ready: Set<Upgrade>, wave: Int,
                       stage: GrowthStage, urgent: Boolean, health: Double?): Map<Upgrade, Double> {
        val weights = base.filterKeys { it in ready }.toMutableMap()
        fun suggest(key: Upgrade, weight: Double) {
            if (key in ready) weights.putIfAbsent(key, weight)
        }
        if (urgent) {
            if (weights.isEmpty()) {
                suggest(DEF_ABS, 3.0)
                suggest(REGEN, 2.0)
                suggest(DEATH_DEFY, 1.0)
            }
            return weights
        }
        val strained = health != null && health < 0.85
        if (strained) {
            suggest(SALUD, 4.0)
            suggest(DEF_PCT, 3.0)
            suggest(PACKAGE_CHANCE, 2.0)
            suggest(RECOVERY_AMOUNT, 1.5)
            suggest(MAX_RECOVERY, 1.0)
            for (u in listOf(SALUD, DEF_PCT, ESPINAS, ROBO_VIDA)) {
                weights[u]?.let { weights[u] = it * 1.4 }
            }
        } else if (stage != GrowthStage.STARTER && wave in 0..100) {
            suggest(ENEMY_ATTACK_SKIP, 2.5)
            suggest(ENEMY_HEALTH_SKIP, 1.0)
            suggest(UTILIDAD_GRATIS, 1.5)
            suggest(MONEDAS_MUERTE, 2.0)
        }
        if (weights.isEmpty()) {
            suggest(MONEDAS_MUERTE, 2.0)
            suggest(VEL_ATAQUE, 1.0)
            suggest(SALUD, 2.0)
            suggest(DEF_PCT, 2.0)
            suggest(ESPINAS, 1.0)
        }
        return weights
    }

    fun emergency(stage: GrowthStage) = if (stage == GrowthStage.STARTER) survival + (SALUD to 7.0)
        else sustain + (SALUD to 10.0)
}
