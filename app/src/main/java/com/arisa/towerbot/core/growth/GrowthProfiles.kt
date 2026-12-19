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

    fun emergency(stage: GrowthStage) = if (stage == GrowthStage.STARTER) survival + (SALUD to 7.0)
        else sustain + (SALUD to 10.0)
}
