package com.arisa.towerbot.ui

import com.arisa.towerbot.core.completedByBot

import com.arisa.towerbot.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.Duel
import com.arisa.towerbot.core.Farming
import com.arisa.towerbot.core.growth.GrowthPolicy
import com.arisa.towerbot.core.growth.StrategyResults
import com.arisa.towerbot.core.growth.GrowthStage
import com.arisa.towerbot.core.LearnerState
import com.arisa.towerbot.core.NumberParser
import com.arisa.towerbot.core.Strategy
import com.arisa.towerbot.core.TierMode
import com.arisa.towerbot.core.TierPlanner
import com.arisa.towerbot.core.Upgrade
import kotlin.math.roundToInt

internal fun GrowthStage.titleId(): Int = when (this) {
    GrowthStage.STARTER -> R.string.starter
    GrowthStage.TRANSITION -> R.string.transition
    GrowthStage.BLENDER -> R.string.blender
}

@Composable
fun StrategyScreen(onBack: () -> Unit) {
    val store = TowerBotApp.store
    val brain by store.brainFlow.collectAsState()
    val history by store.runsFlow.collectAsState()
    val calibration by store.calibrationFlow.collectAsState()
    val settings by store.settingsFlow.collectAsState()
    val status by TowerBotApp.status.collectAsState()
    val available = calibration.availableUpgrades() + status.sessionUpgrades
    val current = Farming.context(settings, calibration, available)
    val runs = Farming.comparable(history, current)
    val last = history.lastOrNull { it.completedByBot && it.farmingContext != null }?.farmingContext
    val showPrevious = !status.running && last != null && last != current
    val resultsRuns = if (showPrevious) Farming.comparable(history, last) else runs

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(stringResource(R.string.strategy), onBack)
        if (settings.adaptiveGrowth) Section(stringResource(R.string.adaptive)) {
            Text(stringResource(R.string.growth_details))
            for (tier in 1..settings.maxTier) {
                val stage = GrowthPolicy.default.select(tier, runs, available) ?: continue
                Text(stringResource(R.string.prefix, tier) + stringResource(stage.titleId()))
            }
        }
        Section(stringResource(R.string.comparison)) {
            if (showPrevious) Text(stringResource(R.string.last_session_context))
            val results = StrategyResults.summarize(resultsRuns)
            if (results.isEmpty()) Text(stringResource(R.string.empty))
            results.forEach {
                Text(stringResource(R.string.performance, it.tier, it.strategy, it.runs,
                    it.rate?.let { value -> NumberParser.format(value * 60.0) } ?: "—", it.best ?: "—"))
            }
        }

        Section(stringResource(R.string.how)) {
            Text(stringResource(R.string.goal) + if (settings.waveLearningEnabled) stringResource(R.string.more_waves) else stringResource(R.string.more_coins), style = MaterialTheme.typography.labelLarge)
            Text(
                stringResource(R.string.how_test),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.how_compare, settings.minPairs, settings.maxPairs),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        calibration.cards?.let { cards ->
            Section(stringResource(R.string.cards, cards.slots)) {
                Text(stringResource(R.string.deck, cards.initialDeck.joinToString()), style = MaterialTheme.typography.bodySmall)
                cards.owned.forEach { Text("${it.name} · ${it.stars} ★", style = MaterialTheme.typography.bodySmall) }
                Text(stringResource(R.string.checked, formatTime(cards.reviewedAt)), style = MaterialTheme.typography.bodySmall)
            }
        }

        Section(stringResource(R.string.tiers)) {
            val mode = if (settings.tierMode == TierMode.AUTO && calibration.canChooseTier()) {
                stringResource(R.string.test_time, (settings.exploreShare * 100).roundToInt())
            } else if (settings.tierMode == TierMode.AUTO) {
                stringResource(R.string.fallback)
            } else {
                stringResource(R.string.fixed)
            }
            Text(mode, style = MaterialTheme.typography.bodySmall)
            if (showPrevious) Text(stringResource(R.string.last_session_context))
            TierPlanner.stats(resultsRuns, 1..settings.maxTier, System.currentTimeMillis()).forEach { Text(tierSummary(it)) }
            if (brain.log.isNotEmpty()) Text(stringResource(R.string.decisions), style = MaterialTheme.typography.labelLarge)
            brain.log.takeLast(12).reversed().forEach { Text(journalText(it), style = MaterialTheme.typography.bodySmall) }
        }

        if (brain.tiers.isEmpty() && !settings.adaptiveGrowth) {
            Section(stringResource(R.string.champion)) { Text(stringResource(R.string.first_run)) }
        }
        brain.tiers.toSortedMap().forEach { (tier, learner) ->
            TierLearner(tier, learner, available, settings.minPairs, settings.maxPairs, if (settings.waveLearningEnabled) stringResource(R.string.waves) else stringResource(R.string.rate))
        }

        Section(stringResource(R.string.reset_learning)) {
            Text(
                stringResource(R.string.reset_info),
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = store::resetLearner) { Text(stringResource(R.string.reset_plan)) }
        }
    }
}

@Composable
private fun TierLearner(tier: Int, learner: LearnerState, available: Set<Upgrade>, minPairs: Int, maxPairs: Int, unit: String) {
    Section(stringResource(R.string.champ, tier, learner.champion.id, learner.generation)) {
        Text(stringResource(R.string.evolution_pool, learner.populationSize, learner.evaluations.size), style = MaterialTheme.typography.bodySmall)
        if (learner.champion.note == "Q-learning") Text(stringResource(R.string.q_champion))
        PhaseTable(learner.champion, available)
        learner.champion.cards?.let { Text(stringResource(R.string.champ_cards, it.joinToString()), style = MaterialTheme.typography.bodySmall) }
        learner.challenger?.let { ch ->
            Text(stringResource(R.string.search_method, learner.selectionMethod), style = MaterialTheme.typography.bodySmall)
            learner.forecast?.let { f ->
                Text(stringResource(R.string.simulated_cph, f.samples, NumberParser.format(f.lowCph),
                    NumberParser.format(f.centralCph), NumberParser.format(f.highCph)), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.challenger, ch.id), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.journal_changes, ch.parentId ?: learner.champion.id), style = MaterialTheme.typography.bodySmall)
            PhaseTable(ch, available)
            ch.cards?.let { Text(stringResource(R.string.candidate_cards, it.joinToString()), style = MaterialTheme.typography.bodySmall) }
            val pairs = learner.championScores.zip(learner.challengerScores)
            if (pairs.isEmpty()) {
                Text(stringResource(R.string.no_pairs), style = MaterialTheme.typography.bodySmall)
            } else {
                pairs.forEachIndexed { i, (a, b) ->
                    Text(
                        stringResource(R.string.pair, i + 1, NumberParser.format(a), NumberParser.format(b), unit),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val r = Duel.judge(learner.championScores, learner.challengerScores, minPairs, maxPairs, 0.03)
                Text(
                    stringResource(R.string.gain, pct(r.gain)) +
                        if (r.pairs >= 2) stringResource(R.string.range, pct(r.low), pct(r.high)) else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (learner.log.isNotEmpty()) Text(stringResource(R.string.journal), style = MaterialTheme.typography.labelLarge)
        learner.log.takeLast(15).reversed().forEach { Text(journalText(it), style = MaterialTheme.typography.bodySmall) }
    }
}

private fun pct(g: Double) =
    if (g.isInfinite()) "∞" else (if (g >= 0) "+" else "") + (g * 100).roundToInt() + " %"

@Composable
private fun PhaseTable(strategy: Strategy, available: Set<Upgrade>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    strategy.phases.forEachIndexed { i, phase ->
        val from = if (i == 0) 1 else strategy.phases[i - 1].untilWave + 1
        val to = if (phase.untilWave == Int.MAX_VALUE) "∞" else phase.untilWave.toString()
        val usable = phase.weights.filter { (u, w) -> w > 0 && u in available }
        val total = usable.values.sum()
        Text(stringResource(R.string.phase, from, to), style = MaterialTheme.typography.labelLarge)
        if (usable.isEmpty()) {
            Text(stringResource(R.string.none_ready), style = MaterialTheme.typography.bodySmall)
        }
        usable.entries.sortedByDescending { it.value }.forEach { (u, w) ->
            Text("  ${(w / total * 100).roundToInt()} %  ${u.displayName(context)}", style = MaterialTheme.typography.bodySmall)
        }
        val missing = phase.weights.keys.filter { it !in available }
        if (missing.isNotEmpty()) {
            Text(
                stringResource(R.string.uncalibrated, missing.joinToString { it.displayName(context) }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
