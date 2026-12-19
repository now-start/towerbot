package com.arisa.towerbot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.arisa.towerbot.R
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.AdReward
import com.arisa.towerbot.core.Tab
import com.arisa.towerbot.ui.presets.CalibrationFiles

@Composable
fun CalibrationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = TowerBotApp.store
    val calibration by store.calibrationFlow.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(context.getString(R.string.calibration), onBack)
        CalibrationFiles(calibration, onImport = { imported ->
            if (imported.autoPreset != null) store.installAutomaticPreset(calibration, imported)
            else store.updateCalibration { imported }
        })

        Section(context.getString(R.string.guide)) {
            listOf(
                context.getString(R.string.capture),
                context.getString(R.string.home_guide),
                context.getString(R.string.run_guide),
                context.getString(R.string.buy_guide),
                context.getString(R.string.end_guide),
                context.getString(R.string.popup_guide),
                context.getString(R.string.ads_guide),
                context.getString(R.string.offer_guide),
                context.getString(R.string.claim_guide),
                context.getString(R.string.check_guide),
            ).forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall) }
            Text(context.getString(R.string.game, calibration.gamePackage), style = MaterialTheme.typography.bodySmall)
        }

        Section(context.getString(R.string.screens)) {
            if (calibration.screens.isEmpty()) Text(context.getString(R.string.empty))
            calibration.screens.forEach { s ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (s.name == s.role.label) s.role.displayName(context) else "${s.name} — ${s.role.displayName(context)}")
                        val extras = listOfNotNull(
                            context.getString(R.string.anchors, s.anchors.size),
                            s.tap?.let { context.getString(R.string.tap) },
                            s.waveBox?.let { context.getString(R.string.wave) },
                            s.coinsBox?.let { context.getString(R.string.coins) },
                            s.tierBox?.let { context.getString(R.string.level) },
                            s.homeTap?.let { context.getString(R.string.home) },
                            s.tierNext?.let { context.getString(R.string.arrows) },
                        )
                        Text(extras.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { store.updateCalibration { c -> c.copy(screens = c.screens - s) } }) { Text(context.getString(R.string.delete)) }
                }
            }
        }

        Section(context.getString(R.string.ad_buttons)) {
            AdReward.entries.forEach { reward ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${reward.displayName(context)}: " + if (reward in calibration.adButtons) context.getString(R.string.done) else context.getString(R.string.pending), Modifier.weight(1f))
                    if (reward in calibration.adButtons) TextButton(onClick = {
                        store.updateCalibration { it.copy(adButtons = it.adButtons - reward) }
                    }) { Text(context.getString(R.string.delete)) }
                }
            }
        }

        Section(context.getString(R.string.tabs)) {
            Tab.entries.forEach { t ->
                val point = calibration.tabs[t]?.let { context.getString(R.string.button_ok) } ?: context.getString(R.string.button_no)
                val header = if (t in calibration.tabHeaders) context.getString(R.string.title_ok) else context.getString(R.string.title_no)
                Text("${t.displayName(context)}: $point · $header")
            }
        }

        Section(context.getString(R.string.available)) {
            if (calibration.slots.isEmpty()) Text(context.getString(R.string.empty))
            Tab.entries.forEach { t ->
                val inTab = calibration.slots.filter { it.tab == t }
                if (inTab.isNotEmpty()) Text(t.displayName(context), style = MaterialTheme.typography.labelLarge)
                inTab.forEach { slot ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${slot.upgrade.displayName(context)} · ${slot.pos.displayName(context)}", Modifier.weight(1f))
                        TextButton(onClick = { store.updateCalibration { c -> c.copy(slots = c.slots - slot) } }) { Text(context.getString(R.string.delete)) }
                    }
                }
            }
        }
    }
}
