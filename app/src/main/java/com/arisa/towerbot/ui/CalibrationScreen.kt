package com.arisa.towerbot.ui

import com.arisa.towerbot.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.PresetCodec
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import com.arisa.towerbot.android.TowerBotApp
import com.arisa.towerbot.core.Tab
import com.arisa.towerbot.core.AdReward

@Composable
fun CalibrationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = TowerBotApp.store
    val calibration by store.calibrationFlow.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(context.getString(R.string.calibration), onBack)
        CalibrationFiles(calibration, onImport = { imported -> store.updateCalibration { imported } })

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

@Composable
private fun CalibrationFiles(calibration: Calibration, onImport: (Calibration) -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var pending by remember { mutableStateOf<Calibration?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    fun transfer(error: Int, operation: () -> Calibration?) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                pending = withContext(Dispatchers.IO) { operation() }
                if (pending == null) message = context.getString(R.string.saved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = context.getString(error)
            } finally {
                busy = false
            }
        }
    }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) transfer(R.string.invalid) {
            requireNotNull(resolver.openInputStream(uri)).use(PresetCodec::read)
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) transfer(R.string.save_error) {
            requireNotNull(resolver.openOutputStream(uri, "wt")).use { PresetCodec.write(calibration, it) }
            null
        }
    }
    Section(context.getString(R.string.files)) {
        val presets = remember { context.assets.list("presets").orEmpty().filter { it.endsWith(".json") } }
        for (file in presets) {
            val tag = file.substringBeforeLast('-')
            val size = file.substringAfterLast('-').removeSuffix(".json").replace('x', '×')
            val locale = java.util.Locale.forLanguageTag(tag)
            val language = locale.getDisplayLanguage(context.resources.configuration.locales[0])
            TextButton(enabled = !busy, onClick = {
                transfer(R.string.invalid) {
                    context.assets.open("presets/$file").use(PresetCodec::read)
                }
            }) { Text("$language · $size") }
        }
        Row {
            TextButton(enabled = !busy, onClick = { importFile.launch(arrayOf("application/json", "text/plain")) }) { Text(context.getString(R.string.load)) }
            TextButton(
                enabled = !busy && (calibration.screens.isNotEmpty() || calibration.slots.isNotEmpty()),
                onClick = { exportFile.launch("towerbot-${calibration.screenWidth}x${calibration.screenHeight}.json") },
            ) { Text(context.getString(R.string.export_file)) }
        }
        message?.let { Text(it) }
    }
    pending?.let { imported ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(context.getString(R.string.apply_title)) },
            text = {
                Text(context.getString(R.string.confirm, imported.screenWidth, imported.screenHeight, imported.screens.size, imported.slots.size))
            },
            confirmButton = {
                TextButton(onClick = {
                    onImport(imported)
                    pending = null
                    message = context.getString(R.string.applied)
                }) { Text(context.getString(R.string.apply_preset)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(context.getString(R.string.cancel)) } },
        )
    }
}
