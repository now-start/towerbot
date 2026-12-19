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
import com.arisa.towerbot.core.TierPlanner
import com.arisa.towerbot.core.TierStats
import kotlin.math.roundToInt

/** Una línea con lo que dicen los datos de un nivel. */
@Composable
fun tierSummary(s: TierStats): String {
    if (s.rate == null) return stringResource(R.string.no_data, s.tier)
    val parts = listOfNotNull(
        stringResource(R.string.per_min, NumberParser.format(s.rate)) + if (s.known) "" else stringResource(R.string.few),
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
    val today = runs.filter { it.endedAt >= now - 24 * 3_600_000L }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.history), onBack)
        Section(stringResource(R.string.week)) {
            TierPlanner.stats(runs, 1..settings.maxTier, now).forEach { Text(tierSummary(it)) }
        }
        Section(stringResource(R.string.day)) {
            Text(stringResource(R.string.daily, today.size, NumberParser.format(today.sumOf { it.gained ?: 0.0 })))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(runs.asReversed()) { r ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val from = r.startWave?.takeIf { it > 1 }?.let { stringResource(R.string.start_wave, it) } ?: ""
                    Text(
                        "${formatTime(r.startedAt)} · " + (r.tier?.let { stringResource(R.string.tier, it) } ?: stringResource(R.string.unknown)) +
                            stringResource(R.string.wave_result, r.wave ?: "?", from),
                    )
                    Text(
                        stringResource(R.string.earned, r.coins?.let(NumberParser::format) ?: "?", r.coinsPerMinute?.let(NumberParser::format) ?: "?") +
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
                    if (r.adAttempts > 0) Text(stringResource(R.string.attempts, r.adAttempts), style = MaterialTheme.typography.bodySmall)
                    if (r.cards.isNotEmpty()) Text(stringResource(R.string.used_cards, r.cards.joinToString(), r.learningMetric), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
    }
}
