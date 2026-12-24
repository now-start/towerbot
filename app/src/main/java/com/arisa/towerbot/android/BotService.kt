package com.arisa.towerbot.android

import com.arisa.towerbot.android.updates.RevisionMonitor
import com.arisa.towerbot.ui.description
import com.arisa.towerbot.R

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.arisa.towerbot.core.BotEngine
import com.arisa.towerbot.core.DeadlineDevice
import com.arisa.towerbot.core.DeadlineReader
import com.arisa.towerbot.core.NumberParser
import com.arisa.towerbot.core.ScreenClassifier
import com.arisa.towerbot.core.vision.BattleTier
import com.arisa.towerbot.core.vision.HomeTier
import com.arisa.towerbot.core.ScreenRole
import com.arisa.towerbot.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * El servicio de accesibilidad: es lo que le deja al bot ver la pantalla y tocarla.
 * Lo enciendes en Ajustes > Accesibilidad > TowerBot.
 */
class BotService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var device: AndroidDevice
    private lateinit var overlay: Overlay
    private val session = BotSession(scope, Dispatchers.Main, { overlay.setRunning(it) }) {
        device.awaitGestureEnd()
        Log.i(TAG, "Session stopped; manual control ready")
    }

    val activeFlow get() = session.activeFlow
    val stoppingFlow get() = session.stoppingFlow
    val isRunning get() = activeFlow.value

    override fun onServiceConnected() {
        device = AndroidDevice(this)
        overlay = Overlay(this, onToggle = { toggleBot() }, onCapture = { captureForCalibration() }, onIdentify = { identify() }, onClose = { closeCompletely() })
        overlay.show()
        _instance.value = this
        // Todo lo que hace el bot queda en logcat (adb logcat -s TowerBot) para depurar.
        scope.launch {
            while (true) {
                delay(60_000)
                withContext(Dispatchers.IO) { RevisionMonitor.refresh(applicationContext) }
                val rt = Runtime.getRuntime()
                Log.d(TAG, "MEM usada ${(rt.totalMemory() - rt.freeMemory()) / 1_000_000} MB, capturas vivas ${synchronized(BitmapShot.live) { BitmapShot.live.size }}")
            }
        }
        scope.launch {
            TowerBotApp.status.collect {
                Log.i(TAG, "[${it.screen} · oleada ${it.wave} · compras ${it.runPurchases}] ${it.message}")
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != packageName) device.lastEventPackage = pkg
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        if (_instance.value !== this) return
        _instance.value = null
        stopBot()
        overlay.hide()
        scope.cancel()
    }

    fun toggleBot() = if (isRunning) stopBot() else startBot()

    /**
     * Para el bot, quita la burbuja y apaga el servicio de accesibilidad. Para volver a
     * tenerla: abre TowerBot y pulsa Activar.
     */
    private fun closeCompletely() {
        Log.i(TAG, "Cerrado desde la burbuja")
        shutdown()
        disableSelf()
    }
    fun setAutomationOverlayVisible(visible: Boolean) {
        mainExecutor.execute { overlay.setVisible(visible) }
    }

    fun startBot(oneBattle: Boolean = false) {
        session.start engine@{
            val store = TowerBotApp.store
            try {
                if (store.unsafeToStart) return@engine notify(getString(R.string.storage_blocked))
                // The overlay can start before MainActivity has prepared the new bundled data.
                val current = store.calibration
                if (current.autoPreset != null || current == com.arisa.towerbot.core.Calibration()) {
                    val next = withContext(Dispatchers.IO) {
                        try {
                            val bounds = getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
                            BundledPresets(assets).automatic(current, resources.configuration.locales[0].language,
                                minOf(bounds.width(), bounds.height()), maxOf(bounds.width(), bounds.height()))
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Preset refresh failed, keeping current calibration", e)
                            null
                        }
                    }
                    if (next != null) store.installAutomaticPreset(current, next)
                }
                val calibration = store.calibration
                val missing = calibration.missing().firstOrNull()
                if (missing != null) {
                    notify(getString(R.string.missing, missing.description(this@BotService)))
                    return@engine
                }
                withContext(Dispatchers.Main) {
                    if (device.foregroundPackage() != calibration.gamePackage) device.launchGame(calibration.gamePackage)
                }
                withContext(Dispatchers.IO) { RevisionMonitor.refresh(applicationContext) }
                val engine = BotEngine(device, store, TextReader, TowerBotApp.status, trace = {
                    Log.d(TAG, it)
                    RevisionMonitor.observeTrace(applicationContext, it)
                })
                engine.runLoop(store.nextStopAt(), oneBattle)
                if (store.unsafeToStart) notify(getString(R.string.storage_blocked))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "El bucle del bot terminó por un error", e)
                throw e
            }
        }
    }

    fun stopBot() {
        if (isRunning && !stoppingFlow.value) Log.i(TAG, "Stop requested")
        session.stop()
    }

    /** Captura lo que hay debajo de la burbuja y lo abre en el editor de calibración. */
    private fun captureForCalibration() = scope.launch {
        val pkg = device.foregroundPackage()
        withContext(Dispatchers.Main) { overlay.setVisible(false) }
        delay(350)
        val shot = DeadlineDevice(device).capture() as? BitmapShot
        withContext(Dispatchers.Main) { overlay.setVisible(true) }
        if (shot == null) {
            notify(getString(R.string.capture_failed))
            return@launch
        }
        val dir = File(filesDir, "captures").apply { mkdirs() }
        val file = File(dir, "cap_${System.currentTimeMillis()}.png")
        file.outputStream().use { shot.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        startActivity(
            Intent(this@BotService, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_CAPTURE, file.absolutePath)
                .putExtra(MainActivity.EXTRA_PACKAGE, pkg),
        )
    }

    /** Dice qué pantalla cree el bot que está viendo, para comprobar la calibración. */
    private fun identify() = scope.launch {
        withContext(Dispatchers.Main) { overlay.setVisible(false) }
        delay(350)
        val shot = DeadlineDevice(device).capture()
        withContext(Dispatchers.Main) { overlay.setVisible(true) }
        if (shot == null) return@launch notify(getString(R.string.capture_failed))
        val store = TowerBotApp.store
        val s = store.settings
        val match = ScreenClassifier.classify(shot.frame, store.calibration.screens, s.matchThreshold, s.matchShape)
        val best = ScreenClassifier.rank(shot.frame, store.calibration.screens).firstOrNull()
        // Lo que lee en las zonas de oleada y monedas, para comprobar que lee bien.
        val reader = DeadlineReader(TextReader)
        val readings = match?.screen?.let { screen ->
            listOfNotNull(
                screen.waveBox?.let { box ->
                    val text = reader.read(shot, box)
                    getString(R.string.reading, getString(R.string.wave), text ?: "—",
                        text?.let(NumberParser::parseInt) ?: "?")
                },
                screen.coinsBox?.let { box ->
                    val text = reader.read(shot, box)
                    getString(R.string.reading, getString(R.string.coins), text ?: "—",
                        text?.let(NumberParser::parse)?.let(NumberParser::format) ?: "?")
                },
                if (screen.role == ScreenRole.HOME && (screen.tierBox != null || screen.tierDigits.isNotEmpty())) {
                    val result = HomeTier.read(shot, screen, store.calibration.autoPreset, reader, TextReader)
                    getString(R.string.reading, getString(R.string.level), result.raw ?: "—", result.tier ?: "?")
                } else screen.tierBox?.let { box ->
                    val text = reader.read(shot, box)
                    getString(R.string.reading, getString(R.string.level), text ?: "—",
                        text?.let(NumberParser::parseTier) ?: "?")
                } ?: BattleTier.read(shot, screen, store.calibration.autoPreset, reader)?.let { tier ->
                    getString(R.string.reading, getString(R.string.level), tier.toString(), tier)
                },
            ).joinToString("") { "\n$it" }
        }.orEmpty()
        Log.i(TAG, "Identificar: ${match?.screen?.name}$readings")
        notify(
            when {
                match != null -> getString(R.string.match_found, match.screen.name, match.distance, match.shape) + readings
                best == null -> getString(R.string.no_screens)
                else -> getString(R.string.no_match, best.screen.name, best.distance, s.matchThreshold,
                    best.shape, s.matchShape)
            },
        )
    }

    private fun notify(text: String) {
        scope.launch(Dispatchers.Main) { overlay.showMessage(text) }
    }

    companion object {
        const val TAG = "TowerBot"
        private val _instance = MutableStateFlow<BotService?>(null)

        /** El servicio si está encendido; null si falta activarlo en Accesibilidad. */
        val instance: StateFlow<BotService?> = _instance
    }
}
