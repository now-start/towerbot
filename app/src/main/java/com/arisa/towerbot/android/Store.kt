package com.arisa.towerbot.android

import com.arisa.towerbot.core.BotMemory
import com.arisa.towerbot.core.BotSettings
import com.arisa.towerbot.core.BrainState
import com.arisa.towerbot.core.Calibration
import com.arisa.towerbot.core.CoinCorrection
import com.arisa.towerbot.core.Correction
import com.arisa.towerbot.core.RunRecord
import com.arisa.towerbot.core.CardLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Calendar

/** Todo lo que el bot recuerda, en archivos JSON dentro de la app. */
class Store(
    private val dir: File,
    private val trace: (String) -> Unit = {},
    private val busy: () -> Boolean = { false },
) : BotMemory {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        allowSpecialFloatingPointValues = true
    }

    private val warnings = MutableStateFlow<Set<String>>(emptySet())
    val storageWarnings: StateFlow<Set<String>> = warnings
    private val blocked = mutableSetOf<String>()
    private val unreadable = mutableSetOf<String>()
    override val unsafeToStart: Boolean get() = synchronized(this) { blocked.isNotEmpty() }

    private val _calibration = MutableStateFlow(load("calibration.json", Calibration.serializer()) ?: Calibration())
    private val _settings = MutableStateFlow(load("settings.json", BotSettings.serializer())
        ?: if ("settings.json" in unreadable) BotSettings(
            coinAdsEnabled = false, gemAdsEnabled = false, storeGemAdsEnabled = false,
            floatingGemsEnabled = false, cardStrategiesEnabled = false,
        ) else BotSettings())
    // learner.json era el aprendizaje de antes, sin niveles: se deja de usar.
    private val _brain = MutableStateFlow(load("brain.json", BrainState.serializer()) ?: BrainState())
    private val _runs = MutableStateFlow(load("runs.json", ListSerializer(RunRecord.serializer())) ?: emptyList())

    val calibrationFlow: StateFlow<Calibration> = _calibration
    val settingsFlow: StateFlow<BotSettings> = _settings
    val brainFlow: StateFlow<BrainState> = _brain
    val runsFlow: StateFlow<List<RunRecord>> = _runs

    override val calibration get() = _calibration.value
    override val settings get() = _settings.value
    @set:Synchronized
    override var brain: BrainState
        get() = _brain.value
        set(value) {
            commit("brain.json", BrainState.serializer(), _brain, value)
        }

    override val runs: List<RunRecord> get() = _runs.value

    @Synchronized
    override fun addRun(run: RunRecord) {
        commit("runs.json", ListSerializer(RunRecord.serializer()), _runs, (runs + run).takeLast(3000))
    }

    @Synchronized
    fun updateCalibration(change: (Calibration) -> Calibration) {
        commit("calibration.json", Calibration.serializer(), _calibration,
            change(calibration).copy(autoPreset = null), explicit = true)
    }

    @Synchronized
    fun installAutomaticPreset(original: Calibration, fitted: Calibration) {
        if (original == Calibration() && File(dir, "calibration.json").exists()) return
        if (calibration == original) commit("calibration.json", Calibration.serializer(), _calibration, fitted)
    }

    @Synchronized
    override fun updateCards(cards: CardLayout) {
        commit("calibration.json", Calibration.serializer(), _calibration, calibration.copy(cards = cards, autoPreset = null))
    }

    @Synchronized
    override fun raiseMaxTier(tier: Int) {
        if (tier > settings.maxTier) commit("settings.json", BotSettings.serializer(), _settings, settings.copy(maxTier = tier))
    }

    @Synchronized
    fun updateSettings(change: (BotSettings) -> BotSettings) {
        commit("settings.json", BotSettings.serializer(), _settings, change(settings), explicit = true)
    }

    // An interrupted manual correction must not leave the pending duel and ledger out of sync.
    @kotlinx.serialization.Serializable
    private data class Receipt(val start: Long, val before: Double, val after: Double)
    private val receipt = File(dir, "coin-correction.json")

    init {
        if (receipt.exists()) {
            val done = try {
                finishCorrection(json.decodeFromString(Receipt.serializer(), receipt.readText()))
            } catch (_: Exception) {
                false
            }
            if (!done) warn(receipt.name, block = true)
        }
    }

    @Synchronized
    fun confirmCoins(startedAt: Long, amount: Double): Boolean {
        if (busy() || unsafeToStart) return false
        val old = runs.singleOrNull { it.startedAt == startedAt }?.coins ?: return false
        val change = CoinCorrection.apply(runs, brain, startedAt, amount) ?: return false
        val entry = Receipt(startedAt, old, amount)
        if (!replace(receipt, json.encodeToString(Receipt.serializer(), entry))) return false
        val scoreChanged = change.brain != brain
        val done = finishCorrection(entry, change)
        if (!done) warn(receipt.name, block = true)
        else trace("Coin confirmed id=$startedAt old=$old new=$amount pendingScoreChanged=$scoreChanged")
        return done
    }

    private fun finishCorrection(entry: Receipt, prepared: Correction? = null): Boolean {
        if (unsafeToStart) return false
        val current = runs.singleOrNull { it.startedAt == entry.start } ?: return false
        if (current.coins != entry.after) {
            if (current.coins != entry.before) return false
            val update = prepared ?: CoinCorrection.apply(runs, brain, entry.start, entry.after) ?: return false
            // Score replacement only matches the exact old value and is idempotent on recovery.
            if (update.brain != brain) brain = update.brain
            if (unsafeToStart) return false
            commit("runs.json", ListSerializer(RunRecord.serializer()), _runs, update.runs)
            if (unsafeToStart) return false
        }
        return runCatching { Files.deleteIfExists(receipt.toPath()) }.getOrDefault(false)
    }

    /** An intentional reset must not leave an old learner as the recovery copy. */
    @Synchronized
    fun resetLearner() {
        commit("brain.json", BrainState.serializer(), _brain,
            BrainState().withLog(com.arisa.towerbot.core.Journal.RESET.line()), explicit = true, reset = true)
    }

    /** El próximo momento en que toca la hora de parar, o null si no hay hora de parar. */
    fun nextStopAt(nowMs: Long = System.currentTimeMillis()): Long? {
        val s = settings
        if (!s.stopAtEnabled) return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, s.stopHour)
            set(Calendar.MINUTE, s.stopMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMs) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    // Warn with a fixed filename only. Serialization exceptions can contain private JSON.
    private fun warn(name: String, block: Boolean) {
        if (block) blocked.add(name)
        warnings.value = warnings.value + name
    }

    private fun <T> load(name: String, serializer: KSerializer<T>): T? {
        val primary = File(dir, name)
        val backup = File(dir, "$name.bak")
        val missing = try {
            Files.notExists(primary.toPath()) && Files.notExists(backup.toPath())
        } catch (_: SecurityException) {
            false
        }
        if (missing) return null
        fun decode(file: File) = try {
            val data = file.readText()
            json.decodeFromString(serializer, data) to data
        } catch (_: Exception) {
            null
        }
        decode(primary)?.let { (value, raw) ->
            // Seed mirrors for 1.6.1 installations as well as new saves. A crash between
            // the two renames can also leave a stale backup alongside a valid primary.
            val matches = try { backup.readText() == raw } catch (_: Exception) { false }
            if (!matches && !replace(backup, raw)) warn(name, block = true)
            return value
        }
        val restored = decode(backup)
        if (restored == null) {
            unreadable.add(name)
            warn(name, block = true)
            return null
        }
        val repaired = replace(primary, restored.second)
        warn(name, block = !repaired)
        return restored.first
    }

    /** Serialize calls and publish the flow only after the primary rename has succeeded. */
    private fun <T> commit(
        name: String, serializer: KSerializer<T>, target: MutableStateFlow<T>, value: T,
        explicit: Boolean = false, reset: Boolean = false,
    ) {
        if (name in unreadable && !explicit) return
        if (!reset && name !in blocked && target.value == value) return
        val data = try {
            json.encodeToString(serializer, value)
        } catch (_: Exception) {
            warn(name, block = true)
            return
        }
        val primary = File(dir, name)
        val backup = File(dir, "$name.bak")
        // Removing the pre-reset backup before the commit prevents resurrection even if
        // the process dies between the primary and mirror replacements.
        if (!replace(primary, data, invalidate = if (reset) backup else null)) {
            warn(name, block = true)
            return
        }
        unreadable.remove(name)
        blocked.remove(name)
        if (replace(backup, data)) warnings.value = warnings.value - name
        else warn(name, block = true)
        target.value = value
    }

    /** Same-directory atomic rename. Never fall back to truncating a live file. */
    private fun replace(destination: File, data: String, invalidate: File? = null): Boolean {
        val temp = File(dir, destination.name + ".tmp")
        return try {
            temp.outputStream().use { stream ->
                stream.write(data.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (invalidate != null) Files.deleteIfExists(invalidate.toPath())
            Files.move(temp.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            true
        } catch (_: Exception) {
            runCatching { if (temp.isFile) temp.delete() }
            false
        }
    }
}
