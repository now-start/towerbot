package com.arisa.towerbot.ui

import com.arisa.towerbot.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.BotSettings
import com.arisa.towerbot.core.AdReward
import com.arisa.towerbot.core.ScreenRole
import com.arisa.towerbot.core.TierMode
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = TowerBotApp.store
    val settings by store.settingsFlow.collectAsState()
    val calibration by store.calibrationFlow.collectAsState()
    val update: ((BotSettings) -> BotSettings) -> Unit = store::updateSettings

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(stringResource(R.string.settings), onBack)
        androidx.compose.material3.OutlinedButton(onClick = { update { it.enableFeatures() } }) {
            Text(stringResource(R.string.all_features))
        }
        Text(stringResource(R.string.inactive_setup), style = MaterialTheme.typography.bodySmall)

        Section(stringResource(R.string.schedule)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.scheduled_stop), Modifier.weight(1f))
                Switch(settings.stopAtEnabled, { on -> update { it.copy(stopAtEnabled = on) } })
            }
            if (settings.stopAtEnabled) {
                NumberField(stringResource(R.string.hour), settings.stopHour.toString()) { v ->
                    v.toIntOrNull()?.takeIf { it in 0..23 }?.let { h -> update { it.copy(stopHour = h) } }
                }
                NumberField(stringResource(R.string.minute), settings.stopMinute.toString()) { v ->
                    v.toIntOrNull()?.takeIf { it in 0..59 }?.let { m -> update { it.copy(stopMinute = m) } }
                }
            }
        }

        Section(stringResource(R.string.temperature)) {
            NumberField(stringResource(R.string.battery), settings.maxBatteryTempC.toString()) { v ->
                v.toFloatOrNull()?.takeIf { it in 30f..60f }?.let { t -> update { it.copy(maxBatteryTempC = t) } }
            }
        }

        Section(stringResource(R.string.buy)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.adaptive), Modifier.weight(1f))
                Switch(settings.adaptiveGrowth, { on -> update { it.copy(adaptiveGrowth = on) } })
            }
            Text(stringResource(R.string.growth_details), style = MaterialTheme.typography.bodySmall)
            NumberField(stringResource(R.string.interval), settings.buyIntervalMs.toString()) { v ->
                v.toLongOrNull()?.takeIf { it >= 500 }?.let { ms -> update { it.copy(buyIntervalMs = ms) } }
            }
            NumberField(stringResource(R.string.max_buys), settings.maxBuysPerStep.toString()) { v ->
                v.toIntOrNull()?.takeIf { it in 1..20 }?.let { n -> update { it.copy(maxBuysPerStep = n) } }
            }
            Text(
                stringResource(R.string.multiplier),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Section(stringResource(R.string.rewards)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.floating_gems), Modifier.weight(1f))
                Switch(settings.floatingGemsEnabled, { on -> update { it.copy(floatingGemsEnabled = on) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.coin_ads), Modifier.weight(1f))
                Switch(settings.coinAdsEnabled, { on -> update { it.copy(coinAdsEnabled = on) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.gem_ads), Modifier.weight(1f))
                Switch(settings.gemAdsEnabled, { on -> update { it.copy(gemAdsEnabled = on) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.store_gems), Modifier.weight(1f))
                Switch(settings.storeGemAdsEnabled, { on -> update { it.copy(storeGemAdsEnabled = on) } })
            }
            Text(stringResource(R.string.gift_help), style = MaterialTheme.typography.bodySmall)
            if (calibration.storeAd == null) Text(stringResource(R.string.gift_missing), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.ads_help), style = MaterialTheme.typography.bodySmall)
            AdReward.entries.forEach { reward ->
                Text("${reward.displayName(context)}: " + if (reward in calibration.adButtons) stringResource(R.string.ad_ready) else stringResource(R.string.ad_missing), style = MaterialTheme.typography.bodySmall)
            }
            if (calibration.screensOf(ScreenRole.AD_CLOSE).none { it.tap != null }) {
                Text(stringResource(R.string.ad_close), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.ad_time), style = MaterialTheme.typography.bodySmall)
        }

        Section(stringResource(R.string.tiers)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.auto_tier), Modifier.weight(1f))
                Switch(
                    settings.tierMode == TierMode.AUTO,
                    { on -> update { it.copy(tierMode = if (on) TierMode.AUTO else TierMode.FIXED) } },
                )
            }
            Text(settings.tierMode.displayName(context), style = MaterialTheme.typography.bodySmall)
            if (settings.tierMode == TierMode.AUTO) {
                NumberField(stringResource(R.string.max_tier), settings.maxTier.toString()) { v ->
                    v.toIntOrNull()?.takeIf { it in 1..30 }?.let { n -> update { it.copy(maxTier = n) } }
                }
                NumberField(stringResource(R.string.explore), (settings.exploreShare * 100).roundToInt().toString()) { v ->
                    v.toIntOrNull()?.takeIf { it in 0..50 }?.let { n -> update { it.copy(exploreShare = n / 100.0) } }
                }
                if (!calibration.canChooseTier()) {
                    Text(
                        stringResource(R.string.tier_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Section(stringResource(R.string.learning)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.cards_test), Modifier.weight(1f))
                Switch(settings.cardStrategiesEnabled, { on -> update { it.copy(cardStrategiesEnabled = on) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.waves_test), Modifier.weight(1f))
                Switch(settings.waveLearningEnabled, { on -> update { it.copy(waveLearningEnabled = on) } })
            }
            Text(stringResource(R.string.deck_help, calibration.cards?.owned?.size ?: 0, calibration.cards?.slots ?: 0), style = MaterialTheme.typography.bodySmall)
            NumberField(stringResource(R.string.min_pairs), settings.minPairs.toString()) { v ->
                v.toIntOrNull()?.takeIf { it in 1..settings.maxPairs }?.let { n -> update { it.copy(minPairs = n) } }
            }
            NumberField(stringResource(R.string.max_pairs), settings.maxPairs.toString()) { v ->
                v.toIntOrNull()?.takeIf { it in settings.minPairs..10 }?.let { n -> update { it.copy(maxPairs = n) } }
            }
        }

        Section(stringResource(R.string.advanced)) {
            NumberField(stringResource(R.string.threshold), settings.matchThreshold.toString()) { v ->
                v.toDoubleOrNull()?.takeIf { it in 0.02..0.30 }?.let { t -> update { it.copy(matchThreshold = t) } }
            }
            NumberField(stringResource(R.string.shape), settings.matchShape.toString()) { v ->
                v.toDoubleOrNull()?.takeIf { it in 0.0..1.0 }?.let { t -> update { it.copy(matchShape = t) } }
            }
            NumberField(stringResource(R.string.similarity), settings.slotSimilarity.toString()) { v ->
                v.toDoubleOrNull()?.takeIf { it in 0.0..1.0 }?.let { t -> update { it.copy(slotSimilarity = t) } }
            }
            NumberField(stringResource(R.string.change), settings.buyChangeThreshold.toString()) { v ->
                v.toDoubleOrNull()?.takeIf { it in 0.005..0.1 }?.let { t -> update { it.copy(buyChangeThreshold = t) } }
            }
            Text(stringResource(R.string.game_package, calibration.gamePackage), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Un campo numérico que guarda en cuanto el valor es válido. */
@Composable
private fun NumberField(label: String, value: String, onValid: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onValid(it)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}
