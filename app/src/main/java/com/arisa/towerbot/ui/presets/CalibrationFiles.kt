package com.arisa.towerbot.ui.presets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.arisa.towerbot.R
import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.preset.AutoPreset
import com.arisa.towerbot.core.preset.PresetCodec
import com.arisa.towerbot.core.preset.PresetScaler
import com.arisa.towerbot.ui.Section
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CalibrationFiles(calibration: Calibration, onImport: (Calibration) -> Unit) {
    val context = LocalContext.current
    val manager = requireNotNull(context.getSystemService(android.view.WindowManager::class.java))
    val bounds = manager.maximumWindowMetrics.bounds
    val width = bounds.width()
    val height = bounds.height()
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
            requireNotNull(resolver.openInputStream(uri)).use(PresetCodec::read).copy(autoPreset = null)
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) transfer(R.string.save_error) {
            requireNotNull(resolver.openOutputStream(uri, "wt")).use { PresetCodec.write(calibration, it) }
            null
        }
    }
    Section(context.getString(R.string.files)) {
        Text(context.getString(R.string.display_size, width, height))
        TextButton(enabled = !busy && calibration.screenWidth > 0 &&
            (calibration.screenWidth != width || calibration.screenHeight != height),
            onClick = { pending = calibration.copy(autoPreset = null) }) { Text(context.getString(R.string.fit_screen)) }
        val presets = remember { context.assets.list("presets").orEmpty().filter { it.endsWith(".json") } }
        for (tag in presets.map { it.substringBefore('-') }.distinct()) {
            val match = AutoPreset.match(presets, tag, width, height) ?: continue
            val language = java.util.Locale.forLanguageTag(tag).getDisplayLanguage(context.resources.configuration.locales[0])
            TextButton(enabled = !busy, onClick = {
                transfer(R.string.fit_failed) {
                    AutoPreset.fit(match, width, height) { file ->
                        context.assets.open("presets/$file").use(PresetCodec::read)
                    }.copy(autoPreset = match.primary)
                }
            }) { Text(context.getString(R.string.auto_fit, language)) }
            match.secondary?.let { secondary ->
                Text(context.getString(R.string.blend_info,
                    match.primary.substringAfterLast('-').removeSuffix(".json"),
                    secondary.substringAfterLast('-').removeSuffix(".json")))
            }
        }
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
        val scaler = remember(imported, width, height) { PresetScaler(imported, width, height) }
        val adapted = remember(scaler) { runCatching { scaler.fit() }.getOrNull() }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(context.getString(R.string.apply_title)) },
            text = {
                Column {
                    if (adapted == null) {
                        Text(context.getString(R.string.fit_failed))
                    } else {
                        if (!scaler.originalSize) Text(context.getString(R.string.size_change,
                            imported.screenWidth, imported.screenHeight, width, height))
                        if (scaler.aspectChanged || imported.autoPreset?.endsWith("-${width}x${height}.json") == false)
                            Text(context.getString(R.string.fit_warning))
                        Text(context.getString(R.string.confirm, width, height, adapted.screens.size, adapted.slots.size))
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = adapted != null, onClick = {
                    onImport(requireNotNull(adapted))
                    pending = null
                    message = context.getString(R.string.applied)
                }) { Text(context.getString(R.string.apply_preset)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(context.getString(R.string.cancel)) } },
        )
    }
}
