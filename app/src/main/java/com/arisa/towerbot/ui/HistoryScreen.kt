package com.arisa.towerbot.ui

import com.arisa.towerbot.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.NumberParser
import com.arisa.towerbot.core.FarmSummary
import com.arisa.towerbot.core.CoinCorrection
import com.arisa.towerbot.core.Farming
import com.arisa.towerbot.core.RunRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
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
    val status by TowerBotApp.status.collectAsState()
    var selected by remember { mutableStateOf<RunRecord?>(null) }
    selected?.let { run -> CoinCheckDialog(run, status.running) { selected = null } }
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
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(runTitle(r, from))
                            Text(
                                stringResource(R.string.earned, r.coins?.let(NumberParser::format) ?: "?", r.coinsPerHour?.let(NumberParser::format) ?: "?") +
                                    (r.minutes?.let { stringResource(R.string.duration, it.roundToInt()) } ?: "") +
                                    stringResource(R.string.purchases, r.purchases) +
                                    (r.purchaseAttempts?.let { stringResource(R.string.purchase_attempts, it) } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (!status.running && CoinCorrection.eligible(r)) {
                            TextButton(onClick = { selected = r }) { Text(stringResource(R.string.coin_check)) }
                        }
                    }
                    r.originalCoins?.takeIf { it.isFinite() && it != r.coins }?.let {
                        Text(stringResource(R.string.coin_source, exactAmount(it)), style = MaterialTheme.typography.bodySmall)
                    }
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

@Composable
private fun runTitle(run: RunRecord, from: String = "") =
    formatTime(run.startedAt) + " · " +
        (run.tier?.let { stringResource(R.string.tier, it) } ?: stringResource(R.string.unknown)) +
        stringResource(R.string.wave_result, run.wave ?: "?", from)

private fun exactAmount(value: Double): String {
    val number = BigDecimal.valueOf(value).stripTrailingZeros()
    // NumberParser interprets exactly three suffix-free decimal digits as thousands.
    return if (number.scale() == 3) number.setScale(4).toPlainString() else number.toPlainString()
}

@Composable
private fun CoinCheckDialog(run: RunRecord, running: Boolean, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var input by remember(run) { mutableStateOf("") }
    var saving by remember(run) { mutableStateOf(false) }
    var failed by remember(run) { mutableStateOf(false) }
    val amount = CoinCorrection.parseInput(input)
    val hourly = Farming.rate(amount, run.minutes)?.takeIf { it > 0 }?.times(60.0)
    val enabled = !running && !saving
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(stringResource(R.string.coin_check)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(runTitle(run))
                Text(stringResource(R.string.coin_current, exactAmount(requireNotNull(run.coins))))
                run.originalCoins?.takeIf { it.isFinite() && it != run.coins }?.let {
                    Text(stringResource(R.string.coin_source, exactAmount(it)))
                }
                Text(stringResource(R.string.coin_check_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; failed = false },
                    label = { Text(stringResource(R.string.coin_input)) },
                    placeholder = { Text("1250000 / 1.25M") },
                    singleLine = true,
                    enabled = enabled,
                    isError = input.isNotBlank() && hourly == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (amount != null && hourly != null) {
                    Text(stringResource(R.string.earned, exactAmount(amount), NumberParser.format(hourly)),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                } else if (input.isNotBlank()) {
                    Text(stringResource(R.string.coin_invalid), color = MaterialTheme.colorScheme.error)
                }
                if (running || failed) {
                    Text(stringResource(R.string.coin_save_failed), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = enabled && hourly != null && amount != run.coins, onClick = {
                if (amount != null && !saving && !TowerBotApp.status.value.running) {
                    saving = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { TowerBotApp.store.confirmCoins(run.startedAt, amount) }.getOrDefault(false)
                        }
                        saving = false
                        if (ok) dismiss() else failed = true
                    }
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = dismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
