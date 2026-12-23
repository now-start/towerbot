package com.arisa.towerbot.ui

import android.content.Context
import com.arisa.towerbot.R
import com.arisa.towerbot.core.*

internal fun CalibrationIssue.description(context: Context): String {
    val id = when (requirement) {
        Requirement.BATTLE -> R.string.need_battle
        Requirement.RUN -> R.string.need_run
        Requirement.RETRY -> R.string.need_retry
        Requirement.SLOT -> R.string.need_slot
        Requirement.TAB_BUTTON -> R.string.need_tab_button
        Requirement.TAB_TITLE -> R.string.need_tab_title
        Requirement.WAVE_BOX -> R.string.need_wave_box
        Requirement.REWARD_BOX -> R.string.need_reward_box
        Requirement.COUNTER -> R.string.need_counter
        Requirement.TIER_BOX -> R.string.need_tier_box
        Requirement.TIER_CONTROLS -> R.string.need_tier_controls
    }
    return if (tab == null) context.getString(id) else context.getString(id, tab.displayName(context))
}

internal fun Tab.displayName(context: Context): String = context.getString(
    when (this) {
        Tab.ATTACK -> R.string.tab_attack
        Tab.DEFENSE -> R.string.tab_defense
        Tab.UTILITY -> R.string.tab_utility
    }
)

internal fun ListPos.displayName(context: Context): String = context.getString(
    when (this) {
        ListPos.TOP -> R.string.listpos_top
        ListPos.BOTTOM -> R.string.listpos_bottom
    }
)

internal fun Upgrade.displayName(context: Context): String = context.getString(
    when (this) {
        Upgrade.DANO -> R.string.upgrade_dano
        Upgrade.VEL_ATAQUE -> R.string.upgrade_vel_ataque
        Upgrade.PROB_CRITICO -> R.string.upgrade_prob_critico
        Upgrade.FACTOR_CRITICO -> R.string.upgrade_factor_critico
        Upgrade.ALCANCE -> R.string.upgrade_alcance
        Upgrade.DANO_METRO -> R.string.upgrade_dano_metro
        Upgrade.MULTI_PROB -> R.string.upgrade_multi_prob
        Upgrade.MULTI_OBJ -> R.string.upgrade_multi_obj
        Upgrade.FUEGO_RAPIDO_PROB -> R.string.upgrade_fuego_rapido_prob
        Upgrade.FUEGO_RAPIDO_DUR -> R.string.upgrade_fuego_rapido_dur
        Upgrade.REBOTE_PROB -> R.string.upgrade_rebote_prob
        Upgrade.REBOTE_OBJ -> R.string.upgrade_rebote_obj
        Upgrade.REBOTE_ALCANCE -> R.string.upgrade_rebote_alcance
        Upgrade.SALUD -> R.string.upgrade_salud
        Upgrade.REGEN -> R.string.upgrade_regen
        Upgrade.DEF_PCT -> R.string.upgrade_def_pct
        Upgrade.DEF_ABS -> R.string.upgrade_def_abs
        Upgrade.ESPINAS -> R.string.upgrade_espinas
        Upgrade.ROBO_VIDA -> R.string.upgrade_robo_vida
        Upgrade.KNOCKBACK_PROB -> R.string.upgrade_knockback_prob
        Upgrade.KNOCKBACK_FUERZA -> R.string.upgrade_knockback_fuerza
        Upgrade.ESFERA_VEL -> R.string.upgrade_esfera_vel
        Upgrade.ESFERAS -> R.string.upgrade_esferas
        Upgrade.ONDA_TAMANO -> R.string.upgrade_onda_tamano
        Upgrade.ONDA_FREC -> R.string.upgrade_onda_frec
        Upgrade.BONUS_DINERO -> R.string.upgrade_bonus_dinero
        Upgrade.DINERO_OLEADA -> R.string.upgrade_dinero_oleada
        Upgrade.MONEDAS_MUERTE -> R.string.upgrade_monedas_muerte
        Upgrade.MONEDAS_OLEADA -> R.string.upgrade_monedas_oleada
        Upgrade.ATAQUE_GRATIS -> R.string.upgrade_ataque_gratis
        Upgrade.DEFENSA_GRATIS -> R.string.upgrade_defensa_gratis
        Upgrade.UTILIDAD_GRATIS -> R.string.upgrade_utilidad_gratis
        Upgrade.SUPER_CRIT_CHANCE -> R.string.upgrade_super_crit_chance
        Upgrade.SUPER_CRIT_MULT -> R.string.upgrade_super_crit_mult
        Upgrade.REND_CHANCE -> R.string.upgrade_rend_chance
        Upgrade.REND_MULT -> R.string.upgrade_rend_mult
        Upgrade.LAND_MINE_CHANCE -> R.string.upgrade_land_mine_chance
        Upgrade.LAND_MINE_DAMAGE -> R.string.upgrade_land_mine_damage
        Upgrade.LAND_MINE_RADIUS -> R.string.upgrade_land_mine_radius
        Upgrade.DEATH_DEFY -> R.string.upgrade_death_defy
        Upgrade.WALL_HEALTH -> R.string.upgrade_wall_health
        Upgrade.WALL_REBUILD -> R.string.upgrade_wall_rebuild
        Upgrade.RECOVERY_AMOUNT -> R.string.upgrade_recovery_amount
        Upgrade.MAX_RECOVERY -> R.string.upgrade_max_recovery
        Upgrade.PACKAGE_CHANCE -> R.string.upgrade_package_chance
        Upgrade.ENEMY_ATTACK_SKIP -> R.string.upgrade_enemy_attack_skip
        Upgrade.ENEMY_HEALTH_SKIP -> R.string.upgrade_enemy_health_skip
        Upgrade.INTERES_OLEADA -> R.string.upgrade_interes_oleada
    }
)

internal fun ScreenRole.displayName(context: Context): String = context.getString(
    when (this) {
        ScreenRole.HOME -> R.string.screenrole_home
        ScreenRole.IN_RUN -> R.string.screenrole_in_run
        ScreenRole.GAME_OVER -> R.string.screenrole_game_over
        ScreenRole.POPUP -> R.string.screenrole_popup
        ScreenRole.AD_PLAYING -> R.string.screenrole_ad_playing
        ScreenRole.AD_CLOSE -> R.string.screenrole_ad_close
        ScreenRole.AD_CLAIM -> R.string.screenrole_ad_claim
        ScreenRole.COIN_AD_OFFER -> R.string.screenrole_coin_ad_offer
        ScreenRole.GEM_AD_OFFER -> R.string.screenrole_gem_ad_offer
        ScreenRole.STORE -> R.string.screenrole_store
        ScreenRole.CARDS -> R.string.screenrole_cards
    }
)

internal fun AdReward.displayName(context: Context): String = context.getString(
    when (this) {
        AdReward.COINS -> R.string.adreward_coins
        AdReward.GEMS -> R.string.adreward_gems
    }
)

internal fun TierMode.displayName(context: Context): String = context.getString(
    when (this) {
        TierMode.AUTO -> R.string.tiermode_auto
        TierMode.FIXED -> R.string.tiermode_fixed
    }
)
