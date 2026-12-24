package com.arisa.towerbot.ui

import com.arisa.towerbot.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.NumberParser
import com.arisa.towerbot.core.FarmSummary
import java.time.LocalDate
import java.time.ZoneId
import com.arisa.towerbot.core.TierPlanner
import com.arisa.towerbot.core.TierStats
import kotlin.math.roundToInt

/** Una línea con lo que dicen los datos de un nivel. */
@Composable
fun tierSummary(s: TierStats): String {
    if (s.rate == null) return stringResource(R.string.no_data, s.tier)
    val parts = listOfNotNull(
        stringResource(R.string.per_min, NumberParser.format(s.rate * 60.0)) + if (s.known) "" else stringResource(R.string.few),
        stringResource(R.string.runs, s.runs, s.minutes.roundToInt()),
        s.bestWave?.let { stringResource(R.string.best, it) },
        s.medianDeathWave?.let { stringResource(R.string.median, it) },
    )
    return stringResource(R.string.prefix, s.tier) + parts.joinToString(" · ")
}

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = TowerBotApp.store
    val runs by store.runsFlow.collectAsState()
    val settings by store.settingsFlow.collectAsState()
    val now = System.currentTimeMillis()
    val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.history), onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Section(stringResource(R.string.farm_summary)) {
                    listOf(0, 1, 6, 24).forEach { hours ->
                        val since = if (hours == 0) midnight else now - hours * 3_600_000L
                        val summary = FarmSummary.between(runs, since, now)
                        val title = if (hours == 0) stringResource(R.string.farm_today) else "${hours}h"
                        val total = if (summary.cycles > 0) NumberParser.format(summary.coins) else "—"
                        Text(stringResource(R.string.farm_row, title, total,
                            summary.perHour?.let(NumberParser::format) ?: "—", summary.cycles))
                        if (hours == 24) Text(stringResource(R.string.farm_more, summary.preparationSeconds,
                            summary.purchased, summary.attempts, summary.excluded), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(stringResource(R.string.farm_scope), style = MaterialTheme.typography.bodySmall)
                }
            }
            item { Section(stringResource(R.string.week)) {
            TierPlanner.stats(runs, 1..settings.maxTier, now).forEach { Text(tierSummary(it)) }
            } }
            items(runs.asReversed()) { r ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val from = r.startWave?.takeIf { it > 1 }?.let { stringResource(R.string.start_wave, it) } ?: ""
                    Text(
                        "${formatTime(r.startedAt)} · " + (r.tier?.let { stringResource(R.string.tier, it) } ?: stringResource(R.string.unknown)) +
                            stringResource(R.string.wave_result, r.wave ?: "?", from),
                    )
                    Text(
                        stringResource(R.string.earned, r.coins?.let(NumberParser::format) ?: "?", r.coinsPerHour?.let(NumberParser::format) ?: "?") +
                            (r.minutes?.let { stringResource(R.string.duration, it.roundToInt()) } ?: "") +
                            stringResource(R.string.purchases, r.purchases) +
                            (r.purchaseAttempts?.let { stringResource(R.string.purchase_attempts, it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "${r.strategyId} · ${context.endReason(r.endReason)}" +
                            (if (r.explore) stringResource(R.string.testing) else "") +
                            (if (r.counted) stringResource(R.string.counted) else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (r.qChampion) Text(stringResource(R.string.q_champion), style = MaterialTheme.typography.bodySmall)
                    r.trialMethod?.let { method ->
                        Text(stringResource(R.string.executed_trial, method, r.controlId ?: "—",
                            r.policyPurchases ?: 0, r.changedChoices ?: 0), style = MaterialTheme.typography.bodySmall)
                    }
                    if (r.farmingContext?.startsWith("cycle2:") == true) {
                        Text(stringResource(R.string.farm_signals, r.emergencyCount,
                            r.lastHealthRatio?.let { "${(it * 100).roundToInt()}%" } ?: "—",
                            r.lastCashSample?.let(NumberParser::format) ?: "—", r.peakNearbySquares?.toString() ?: "—"),
                            style = MaterialTheme.typography.bodySmall)
                        if (r.bossBarSeen) Text(stringResource(R.string.farm_boss_bar))
                        Text(stringResource(R.string.farm_misses, r.missingSlots, r.rejectedLabels, r.unchangedButtons),
                            style = MaterialTheme.typography.bodySmall)
                        if (r.discoveredUpgrades.isNotEmpty()) Text(stringResource(R.string.farm_found,
                            r.discoveredUpgrades.joinToString { it.displayName(context) }))
                        if (r.upgradePurchases.isNotEmpty()) Text(r.upgradePurchases.entries.sortedByDescending { it.value }
                            .joinToString(" · ") { "${it.key.displayName(context)} ×${it.value}" },
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (r.adAttempts > 0) Text(stringResource(R.string.attempts, r.adAttempts), style = MaterialTheme.typography.bodySmall)
                    if (r.cards.isNotEmpty()) Text(stringResource(R.string.used_cards, r.cards.joinToString(), r.learningMetric), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
    }
}
