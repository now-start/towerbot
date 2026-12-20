package com.arisa.towerbot.ui

import android.content.Context
import com.arisa.towerbot.R
import com.arisa.towerbot.core.AdReward
import com.arisa.towerbot.core.BotEvent
import com.arisa.towerbot.core.BotMessage

// Run records from previous versions use these Spanish identifiers.
internal fun Context.endReason(reason: String): String = when (reason) {
    "muerte" -> getString(R.string.death)
    "abandonada" -> getString(R.string.abandoned)
    "bot detenido" -> getString(R.string.stopped)
    else -> reason
}

internal fun BotMessage.render(context: Context): String {
    val id = when (event) {
        BotEvent.RUNNING -> R.string.event_running
        BotEvent.DEADLINE -> R.string.event_deadline
        BotEvent.HOT -> R.string.event_hot
        BotEvent.ERROR -> R.string.event_error
        BotEvent.PAUSED -> R.string.event_paused
        BotEvent.OUTSIDE -> R.string.event_outside
        BotEvent.REOPEN -> R.string.event_reopen
        BotEvent.RETURN_BONUS -> R.string.event_return_bonus
        BotEvent.DISABLED -> R.string.event_disabled
        BotEvent.CONFIRM_AD -> R.string.event_confirm_ad
        BotEvent.LOADING_AD -> R.string.event_loading_ad
        BotEvent.CLAIM -> R.string.event_claim
        BotEvent.CLOSE_AD -> R.string.event_close_ad
        BotEvent.WAIT_AD -> R.string.event_wait_ad
        BotEvent.EXTERNAL -> R.string.event_external
        BotEvent.STUCK -> R.string.event_stuck
        BotEvent.WAIT_REWARD -> R.string.event_wait_reward
        BotEvent.CLOSING -> R.string.event_closing
        BotEvent.OPEN_AD -> R.string.event_open_ad
        BotEvent.RESUME -> R.string.event_resume
        BotEvent.EXIT_AD -> R.string.event_exit_ad
        BotEvent.UNKNOWN -> if (arguments.size == 5) R.string.event_unknown_detail else R.string.event_unknown
        BotEvent.BATTLE -> R.string.event_battle
        BotEvent.SWITCH -> R.string.event_switch
        BotEvent.GIFT -> R.string.event_gift
        BotEvent.READ_TIER -> R.string.event_read_tier
        BotEvent.CARDS -> R.string.event_cards
        BotEvent.START -> R.string.event_start
        BotEvent.HOME -> R.string.event_home
        BotEvent.RETRY -> R.string.event_retry
        BotEvent.SHOP -> R.string.event_shop
        BotEvent.SHOP_AD -> R.string.reward_pending
        BotEvent.STORE_RECEIVED -> R.string.reward_received
        BotEvent.COOLDOWN -> R.string.event_cooldown
        BotEvent.NO_GIFT -> R.string.event_no_gift
        BotEvent.INVENTORY -> R.string.event_inventory
        BotEvent.DECK_RETRY -> R.string.event_deck_retry
        BotEvent.INVENTORY_RETRY -> R.string.event_inventory_retry
        BotEvent.CARDS_FAILED -> R.string.event_cards_failed
        BotEvent.NEW_RUN -> R.string.event_new_run
        BotEvent.EXPLORE_RUN -> R.string.event_explore_run
        BotEvent.JOINED -> R.string.event_joined
        BotEvent.FINISHED -> R.string.event_finished
    }
    if (arguments.isEmpty()) return context.getString(id)
    val args = arguments.mapIndexed { index, value ->
        when {
            value is AdReward -> value.displayName(context)
            value is com.arisa.towerbot.core.ScreenRole -> value.displayName(context)
            event == BotEvent.FINISHED && index == 0 -> context.endReason(value.toString())
            else -> value ?: "?"
        }
    }
    return context.getString(id, *args.toTypedArray())
}
