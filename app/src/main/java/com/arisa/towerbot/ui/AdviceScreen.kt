package com.arisa.towerbot.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arisa.towerbot.R
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.NumberParser
import com.arisa.towerbot.core.advice.*

@Composable
fun AdviceScreen(onBack: () -> Unit) {
    val runs by TowerBotApp.store.runsFlow.collectAsState()
    val prefs = LocalContext.current.getSharedPreferences("advice", Context.MODE_PRIVATE)
    var answers by remember(prefs) {
        mutableStateOf(AccountFact.entries.filter { prefs.contains(it.name) }
            .associateWith { prefs.getBoolean(it.name, false) })
    }
    val plan = remember(runs, answers) { InvestmentGuide.plan(runs, answers, System.currentTimeMillis()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(stringResource(R.string.advice_title), onBack)
        Section(stringResource(R.string.advice_workshop)) {
            Text(stringResource(R.string.advice_source), style = MaterialTheme.typography.bodySmall)
            Text(if (plan.hourly != null && plan.tier != null)
                stringResource(R.string.advice_sample, plan.tier, plan.samples, NumberParser.format(plan.hourly))
                else stringResource(R.string.advice_none))
            Text(stringResource(plan.workshops.label()))
        }
        Section(stringResource(R.string.advice_input)) {
            Text(stringResource(R.string.advice_manual), style = MaterialTheme.typography.bodySmall)
            for (fact in AccountFact.entries) {
                Text(stringResource(fact.label()))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((answer, caption) in listOf(null to R.string.advice_unknown,
                        true to R.string.advice_yes, false to R.string.advice_no)) {
                        FilterChip(selected = answers[fact] == answer, onClick = {
                            if (answer == null) {
                                prefs.edit().remove(fact.name).apply()
                                answers = answers - fact
                            } else {
                                prefs.edit().putBoolean(fact.name, answer).apply()
                                answers = answers + (fact to answer)
                            }
                        }, label = { Text(stringResource(caption)) })
                    }
                }
            }
        }
        for ((title, tip) in listOf(R.string.advice_lab to plan.laboratory, R.string.advice_weapon to plan.weapon,
            R.string.advice_card to plan.cards, R.string.advice_module to plan.modules)) {
            Section(stringResource(title)) { Text(stringResource(tip.label())) }
        }
        Section(stringResource(R.string.advice_perks)) {
            val message = when (plan.workshops) {
                Investment.STABILIZE -> R.string.advice_perks_safe
                Investment.KILL_BONUS -> R.string.advice_perks_test
                else -> R.string.advice_perks_unknown
            }
            Text(stringResource(message))
        }
    }
}

private fun AccountFact.label() = when (this) {
    AccountFact.GAME_SPEED_MAX -> R.string.advice_game_speed_max
    AccountFact.GOLDEN_TOWER -> R.string.advice_golden_tower
    AccountFact.BLACK_HOLE -> R.string.advice_black_hole
    AccountFact.COINS_CARD -> R.string.advice_coins_card
    AccountFact.GENERATOR -> R.string.advice_generator
}

private fun Investment.label() = when (this) {
    Investment.MORE_DATA -> R.string.advice_more_data
    Investment.STABILIZE -> R.string.advice_stabilize
    Investment.KILL_BONUS -> R.string.advice_kill_bonus
    Investment.CHECK_SPEED -> R.string.advice_check_speed
    Investment.GAME_SPEED -> R.string.advice_game_speed
    Investment.LAB_SPEED -> R.string.advice_lab_speed
    Investment.HOLE_LAB -> R.string.advice_hole_lab
    Investment.CHECK_WEAPONS -> R.string.advice_check_weapons
    Investment.SYNC -> R.string.advice_sync
    Investment.GOLDEN_BONUS -> R.string.advice_golden_bonus
    Investment.COMPARE_WEAPONS -> R.string.advice_compare_weapons
    Investment.CHECK_CARDS -> R.string.advice_check_cards
    Investment.TEST_COINS -> R.string.advice_test_coins
    Investment.KEEP_DECK -> R.string.advice_keep_deck
    Investment.CHECK_GENERATOR -> R.string.advice_check_generator
    Investment.COMPARE_GENERATORS -> R.string.advice_compare_generators
    Investment.SAVE_MODULES -> R.string.advice_save_modules
}
