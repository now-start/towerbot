package com.arisa.towerbot.ui

import com.arisa.towerbot.BuildConfig
import com.arisa.towerbot.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.arisa.towerbot.android.BotService
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.NumberParser
import com.arisa.towerbot.core.TierPlanner

@Composable
fun HomeScreen(navigate: (Route) -> Unit) {
    val context = LocalContext.current
    val store = TowerBotApp.store
    val service by BotService.instance.collectAsState()
    val stopping = service?.stoppingFlow?.collectAsState()?.value == true
    val active = service?.activeFlow?.collectAsState()?.value == true
    val status by TowerBotApp.status.collectAsState()
    val calibration by store.calibrationFlow.collectAsState()
    val settings by store.settingsFlow.collectAsState()
    val runs by store.runsFlow.collectAsState()
    val brain by store.brainFlow.collectAsState()
    val warnings by store.storageWarnings.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.tower_mark), contentDescription = null,
                modifier = Modifier.size(40.dp).background(colorResource(R.color.tower_night), CircleShape),
            )
            Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Section(stringResource(R.string.access)) {
            if (service != null) {
                Text(stringResource(R.string.enabled))
            } else {
                Text(stringResource(R.string.required))
                Text(
                    stringResource(R.string.restricted),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                        Text(stringResource(R.string.open_access))
                    }
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                    }) { Text(stringResource(R.string.info)) }
                }
            }
        }

        if (warnings.isNotEmpty()) {
            Section(stringResource(R.string.storage_notice)) {
                Text(stringResource(if (store.unsafeToStart) R.string.storage_blocked else R.string.storage_recovered))
                Text(warnings.sorted().joinToString(), style = MaterialTheme.typography.bodySmall)
            }
        }
        Section(stringResource(R.string.calibration)) {
            calibration.autoPreset?.let { file ->
                val language = java.util.Locale.forLanguageTag(file.substringBeforeLast('-'))
                Text(stringResource(R.string.auto_calibrated, language.getDisplayLanguage(context.resources.configuration.locales[0]),
                    calibration.screenWidth, calibration.screenHeight))
                if (!file.endsWith("-${calibration.screenWidth}x${calibration.screenHeight}.json")) {
                    Text(stringResource(R.string.fit_warning), style = MaterialTheme.typography.bodySmall)
                }
            }
            val missing = calibration.missing()
            if (missing.isEmpty()) Text(stringResource(R.string.ready, calibration.slots.size, calibration.screens.size))
            else missing.forEach { Text(stringResource(R.string.missing, it.description(context))) }
            calibration.recommended().forEach { Text(stringResource(R.string.recommended, it.description(context)), style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(onClick = { navigate(Route.CALIBRATION) }) { Text(stringResource(R.string.manage)) }
        }

        Section(stringResource(R.string.bot)) {
            if (!stopping) {
                if (!status.running) Text(stringResource(R.string.stopped))
                status.message?.let { Text(it.render(context)) }
            }
            if (status.running) {
                Text(
                    stringResource(R.string.screen, status.screen) + (status.tier?.let { stringResource(R.string.tier, it) } ?: "") +
                        stringResource(R.string.progress, status.wave, status.runPurchases) +
                        stringResource(R.string.purchase_attempts, status.purchaseAttempts),
                )
                Text(stringResource(R.string.strategy_id, status.strategyId ?: "—"))
                status.stage?.let { Text(stringResource(it.titleId())) }
                if (status.pendingUpgrades > 0) Text(stringResource(R.string.slot_recovery, status.pendingUpgrades))
                if (status.emergency) Text(stringResource(R.string.urgent))
                Text(stringResource(R.string.session, status.sessionRuns, NumberParser.format(status.sessionCoins)))
            }
            val stop = if (settings.stopAtEnabled) stringResource(R.string.stop_at, settings.stopHour, settings.stopMinute)
            else stringResource(R.string.no_stop)
            Text(stringResource(R.string.charging, stop), style = MaterialTheme.typography.bodySmall)
            val ready = service != null && calibration.missing().isEmpty()
            Text(stringResource(R.string.manual_play), style = MaterialTheme.typography.bodySmall)
            if (stopping) {
                Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.stopping))
                }
            } else if (status.running || active) {
                Button(onClick = { service?.stopBot() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.stop)) }
            } else {
                Button(onClick = { service?.startBot() }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.start))
                }
                OutlinedButton(onClick = { service?.startBot(oneBattle = true) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.one_run))
                }
            }
        }

        OutlinedButton(onClick = { navigate(Route.ADVICE) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.advice_title))
        }

        com.arisa.towerbot.android.updates.RevisionPanel()

        Section(stringResource(R.string.learning)) {
            Text(stringResource(R.string.historical_rates), style = MaterialTheme.typography.bodySmall)
            TierPlanner.stats(runs, 1..settings.maxTier, System.currentTimeMillis()).forEach {
                Text(tierSummary(it), style = MaterialTheme.typography.bodySmall)
            }
            brain.tiers.toSortedMap().forEach { (t, l) ->
                Text(stringResource(R.string.generation, t, l.generation, l.champion.id), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.valid, runs.count { it.counted }, runs.size), style = MaterialTheme.typography.bodySmall)
            brain.log.lastOrNull()?.let { Text(journalText(it), style = MaterialTheme.typography.bodySmall) }
        }

        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { navigate(Route.STRATEGY) }, Modifier.weight(1f)) { Text(stringResource(R.string.strategy)) }
            OutlinedButton(onClick = { navigate(Route.HISTORY) }, Modifier.weight(1f)) { Text(stringResource(R.string.history)) }
            OutlinedButton(onClick = { navigate(Route.SETTINGS) }, Modifier.weight(1f)) { Text(stringResource(R.string.settings)) }
        }
    }
}
