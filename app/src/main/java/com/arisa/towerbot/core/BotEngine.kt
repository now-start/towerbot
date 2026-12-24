package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthStage
import com.arisa.towerbot.core.growth.PurchasePlanner
import com.arisa.towerbot.core.vision.UpgradeDiscovery
import com.arisa.towerbot.core.vision.UpgradeLabelReader
import com.arisa.towerbot.core.vision.BattleHud
import com.arisa.towerbot.core.vision.BattleTier
import com.arisa.towerbot.core.vision.HomeTier
import com.arisa.towerbot.core.vision.BattleSignals
import com.arisa.towerbot.core.vision.FloatingGemTracker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import java.util.Calendar
import kotlin.random.Random

/**
 * El bucle del bot: mirar la pantalla, decidir qué es y actuar.
 * No sabe nada de Android, así que se puede probar con un teléfono de mentira.
 */
class BotEngine(
    device: Device,
    private val memory: BotMemory,
    reader: NumberReader,
    val status: MutableStateFlow<BotStatus>,
    private val now: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
    /** Detalle de cada paso (qué busca, qué compra): para depurar con adb logcat. */
    private val trace: (String) -> Unit = {},
) {
    val stats = FlowStats(now)
    private val device: Device = MeasuredDevice(DeadlineDevice(device, trace), stats, now)
    private val labels = reader as? UpgradeLabelReader
    private val discovery = UpgradeDiscovery(labels, this.device, now, trace)
    private var observedRevision = Farming.revisionKey
    private var recoveryAttempted = false
    private val reader: NumberReader = MeasuredReader(DeadlineReader(reader, trace), stats, now)
    private var lastSummaryAt = 0L
    /**
     * [learnerTier]: el nivel cuyo aprendizaje eligió la estrategia. Si luego resulta que
     * [tier] es otro (el lector se equivocó al empezar), la partida no cuenta para aprender.
     */
    private class ActiveRun(
        val strategy: Strategy,
        val startedAt: Long,
        val clean: Boolean,
        val learnerTier: Int?,
        var tier: Int?,
        val explore: Boolean,
        val adPolicy: String,
        val learningContext: String,
        val preparedCards: Boolean,
        val stage: GrowthStage?,
    ) {
        var recovery: RecoveryPlan? = null
        var contextLost = false
        var strategyTrial = false
        var trialMethod: String? = null
        var control: Strategy? = null
        var policyPurchases = 0
        var changedChoices = 0
        var cash: Double? = null
        var bossBarSeen = false
        var peakNearby: Int? = null
        var missing = 0
        var rejected = 0
        var unchanged = 0
        var preparationMs = 0L
        val planner = PurchasePlanner(strategy, stage)
        var wave = 0
        var startWave: Int? = null
        var lastWaveReadAt = 0L
        val coins = CoinTracker()
        var hudTaps = 0
        var lastHudTapAt = 0L
        val cooldownUntil = mutableMapOf<Upgrade, Long>()
        /** Cómo se veía el botón (azul − rojo) cuando no alcanzó el dinero. */
        val brokeTone = mutableMapOf<Upgrade, Int>()
        /** Veces seguidas que una mejora se vio sin dinero: cuantas más, más espera. */
        val greyStreak = mutableMapOf<Upgrade, Int>()
        val maxed = mutableSetOf<Upgrade>()
        var purchases = 0
        var purchaseAttempts = 0
        var lastBuyAt = 0L
        var adAttempts = 0
    }

    private var run: ActiveRun? = null
    private var cycleStart: Long? = null
    // Seeing a menu does not mean we started the next battle (e.g. manual play).
    private var battleRequestedAt: Long? = null
    private var unknownSince: Long? = null
    private var lastUnknownUpdate: Long? = null
    private var lastKnownRole: ScreenRole? = null
    private var notInGameSince: Long? = null
    private var adStartedAt: Long? = null
    private val lastAdAttempt = mutableMapOf<AdReward, Long>()
    private var lastAdCloseAt: Long? = null
    private var lastAdConfirmAt: Long? = null
    /** Dónde vio la X sin calibrar la vez anterior: sólo se pulsa si sigue en el mismo sitio. */
    private var pendingMark: Pt? = null
    /** Sitios ya pulsados en este anuncio, para no insistir en una X que no hace nada. */
    private val exitTaps = mutableListOf<Pt>()
    private var noExitUntil = 0L
    private var xMissingNoted = false
    private var storeChecked = false
    /** El regalo de la Tienda tarda en volver: no se mira en cada muerte. */
    private var storeNextCheckAt = 0L
    private var storeSearching = false
    private var storePages = 0
    private var firstGameFrame = true
    private var awaitingReceipt = false
    private var expectedStoreGems = 20
    private var pendingGemBalance: Int? = null
    private var preparedStrategy: Strategy? = null
    private var preparedTier: Int? = null
    private var cardsVerified = false
    /** Ya leyó el inventario de cartas desde que arrancó el bot. */
    private var cardsReviewed = false
    /** Visitas a Cartas desde la última vez que el mazo quedó comprobado. */
    private var cardAttempts = 0
    /** Tras fallar varias veces en Cartas, juega con el mazo puesto hasta entonces. */
    private var cardsPausedUntil = 0L

    /** El nivel de la próxima partida, ya comprobado en pantalla. */
    private var plan: TierChoice? = null
    private var tierTries = 0
    private var lastHomeTier: Int? = null
    private var pendingPopup: String? = null
    private var lastChoice: TierChoice? = null

    /** Si las flechas no pasan de un nivel, es el más alto desbloqueado. */
    private var tierCeiling = Int.MAX_VALUE

    private val settings get() = memory.settings
    private val calibration get() = discovery.calibration(memory.calibration)
    private val floatingGems = FloatingGemTracker()

    private var singleBattle = false
    private var completed = false

    suspend fun runLoop(stopAt: Long?, oneBattle: Boolean = false) {
        cycleStart = now()
        battleRequestedAt = null
        singleBattle = oneBattle
        completed = false
        status.update { it.copy(running = true, message = BotMessage(BotEvent.RUNNING), sessionRuns = 0, sessionCoins = 0.0) }
        try {
            while (currentCoroutineContext().isActive) {
                if (memory.unsafeToStart) {
                    trace("Storage unavailable; stopping automation")
                    break
                }
                if (stopAt != null && now() >= stopAt) {
                    say(BotEvent.DEADLINE)
                    break
                }
                val temp = device.batteryTempC()
                if (temp != null && temp >= settings.maxBatteryTempC) {
                    say(BotEvent.HOT, temp)
                    delay(5 * 60_000L)
                    continue
                }
                val revision = Farming.revisionKey
                if (revision == Farming.INVALID_DATA) {
                    say(BotEvent.ERROR, "Invalid knowledge data")
                    break
                }
                if (observedRevision != revision) {
                    run?.contextLost = true
                    discovery.invalidate()
                    recoveryAttempted = false
                    observedRevision = revision
                    preparedStrategy = null
                    cardsVerified = false
                    status.update { it.copy(sessionUpgrades = emptySet()) }
                }
                if (!gameInFront()) {
                    delay(2000)
                    continue
                }
                val shot = device.capture()
                if (shot == null) {
                    delay(1000)
                    continue
                }
                val stepStart = now()
                try {
                    step(shot)
                    if (completed) break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    trace("Error en un paso, sigo: $e")
                    say(BotEvent.ERROR, e.javaClass.simpleName)
                }
                delay(TICK_MS)
                stats.spent(status.value.screen, now() - stepStart)
                if (now() - lastSummaryAt >= SUMMARY_MS) {
                    lastSummaryAt = now()
                    trace(stats.summary())
                }
            }
        } finally {
            try {
                trace(stats.summary())
                run?.takeIf { it.wave > 0 || it.purchaseAttempts > 0 || it.adAttempts > 0 }
                    ?.let { finishRun(it, it.wave.takeIf { w -> w > 0 }, null, "bot detenido") }
            } finally {
                run = null
                battleRequestedAt = null
                status.update { it.copy(running = false, emergency = false, sessionUpgrades = emptySet(), pendingUpgrades = 0) }
            }
        }
    }

    private fun say(event: BotEvent, vararg args: Any?) = status.update {
        it.copy(message = BotMessage(event, args.toList()))
    }

    private fun gameInFront(): Boolean {
        val fg = device.foregroundPackage()
        val game = calibration.gamePackage
        if (fg == null || fg == game) {
            notInGameSince = null
            return true
        }
        battleRequestedAt = null
        // Tu propia app o la cortina de notificaciones: esperar sin molestar.
        if (fg == device.ownPackage() || fg == "com.android.systemui") {
            say(BotEvent.PAUSED)
            notInGameSince = null
            return false
        }
        if (adStartedAt != null) {
            say(BotEvent.OUTSIDE)
            return true
        }
        val since = notInGameSince ?: now().also { notInGameSince = it }
        if (now() - since > 15_000) {
            say(BotEvent.REOPEN)
            device.launchGame(game)
            notInGameSince = now()
        }
        return false
    }

    private suspend fun step(shot: Shot) {
        val atStartup = firstGameFrame
        firstGameFrame = false
        // El cierre calibrado tiene prioridad sobre las anclas del juego que puedan
        // seguir visibles debajo de un anuncio. Nunca se pulsa una X por coordenadas a ciegas.
        val adMatch = ScreenClassifier.classify(
            shot.frame, calibration.screens.filter { it.role in setOf(ScreenRole.AD_CLOSE, ScreenRole.AD_PLAYING, ScreenRole.AD_CLAIM,
                ScreenRole.COIN_AD_OFFER, ScreenRole.GEM_AD_OFFER) },
            settings.matchThreshold, settings.matchShape,
        )
        if (adMatch != null) {
            val screen = adMatch.screen
            status.update { it.copy(screen = screen.name) }
            if (screen.role == ScreenRole.COIN_AD_OFFER || screen.role == ScreenRole.GEM_AD_OFFER) {
                val enabled = if (screen.role == ScreenRole.COIN_AD_OFFER) settings.coinAdsEnabled else settings.gemAdsEnabled
                val available = screen.adAvailable?.let {
                    it.distance(shot.frame) <= settings.matchThreshold && it.similarity(shot.frame) >= settings.matchShape
                } ?: true
                if (!enabled || !available || (adStartedAt != null && lastAdCloseAt != null)) {
                    screen.homeTap?.let { device.tap(it); delay(1000) }
                    endAd()
                    say(if (enabled) BotEvent.RETURN_BONUS else BotEvent.DISABLED)
                } else if (screen.tap != null &&
                    (lastAdConfirmAt == null || now() - lastAdConfirmAt!! >= AD_RETRY_GAP_MS)) {
                    if (adStartedAt == null) { adStartedAt = now(); run?.let { it.adAttempts++ } }
                    lastAdConfirmAt = now()
                    say(BotEvent.CONFIRM_AD)
                    device.tap(screen.tap)
                    delay(1500)
                } else say(BotEvent.LOADING_AD)
                return
            }
            if (adStartedAt == null) adStartedAt = now()
            unknownSince = null
            lastUnknownUpdate = null
            val tap = screen.tap
            if ((screen.role == ScreenRole.AD_CLOSE || screen.role == ScreenRole.AD_CLAIM) && tap != null &&
                (lastAdCloseAt == null || now() - lastAdCloseAt!! >= AD_CLOSE_GAP_MS)) {
                // Si el ancla no cubre la X (por ejemplo, el panel de abajo de un anuncio, que
                // se ve durante todo el video), hay que ver la X antes de pulsar.
                if (screen.role == ScreenRole.AD_CLAIM || screen.anchors.any { it.box.covers(tap, ANCHOR_TAP_MARGIN) } ||
                    CloseMark.findNear(shot.frame, tap) != null) {
                    say(if (screen.role == ScreenRole.AD_CLAIM) BotEvent.CLAIM else BotEvent.CLOSE_AD)
                    lastAdCloseAt = now()
                    device.tap(tap)
                    delay(1000)
                    return
                }
                if (!xMissingNoted) trace("«${screen.name}»: aún no hay X donde se calibró; no pulso hasta verla")
                xMissingNoted = true
            }
            if (!exitAd(shot)) say(BotEvent.WAIT_AD)
            return
        }
        val foreground = device.foregroundPackage()
        if (adStartedAt != null && foreground != null && foreground != calibration.gamePackage) {
            if (!exitAd(shot)) say(BotEvent.EXTERNAL)
            return
        }
        // A restart loses the pre-claim balance. Recover only the exact Korean
        // 40-gem receipt on the first game frame and never infer a payout.
        if (atStartup && foreground == calibration.gamePackage && calibration.storeAd != null &&
            settings.gemAdsEnabled && settings.storeGemAdsEnabled &&
            StoreReceipt.isForty(shot.frame) && StoreReceipt.button(shot.frame) != null) {
            expectedStoreGems = 40
            awaitingReceipt = true
            storeChecked = true
            storeNextCheckAt = now() + STORE_RECHECK_MS
            adStartedAt = now()
            trace("Resuming 40-gem receipt; prior balance unavailable")
        }
        if (awaitingReceipt && foreground != null && foreground == calibration.gamePackage &&
            settings.gemAdsEnabled && settings.storeGemAdsEnabled) {
            val button = StoreReceipt.button(shot.frame, pendingTwenty = expectedStoreGems == 20)
            if (button != null) {
                val amount = reader.read(shot, StoreReceipt.amount(shot.frame))
                if (StoreReceipt.accepts(shot.frame, expectedStoreGems, amount, awaitingReceipt,
                        calibration.gamePackage, device.foregroundPackage())) {
                    awaitingReceipt = false
                    trace("Free store receipt: $expectedStoreGems, confirming once")
                    device.tap(button)
                    delay(1500)
                } else say(BotEvent.WAIT_REWARD)
                return
            }
        }
        val match = classify(shot)
        status.update { it.copy(screen = match?.screen?.name ?: "—") }
        if (match == null) {
            if (adStartedAt != null) {
                if (exitAd(shot)) return
                say(if (now() - adStartedAt!! >= AD_WAIT_NOTICE_MS) BotEvent.STUCK else BotEvent.WAIT_REWARD)
                return
            }
            onUnknown(shot)
            return
        }
        val screen = match.screen
        if (screen.role != ScreenRole.IN_RUN) battleRequestedAt = null
        if (screen.role == ScreenRole.POPUP && pendingPopup == screen.id) {
            onUnknown(shot)
            return
        }
        if (screen.role != ScreenRole.POPUP) pendingPopup = null
        unknownSince = null
        lastUnknownUpdate = null
        if (status.value.message?.event == BotEvent.UNKNOWN) say(BotEvent.RUNNING)
        lastKnownRole = screen.role
        if (adStartedAt != null && screen.role != ScreenRole.POPUP) {
            trace("De vuelta al juego después del anuncio (recompensa a cargo del juego)")
            endAd()
            say(BotEvent.RUNNING)
        }
        if (screen.role in setOf(ScreenRole.HOME, ScreenRole.GAME_OVER) && tryAd(shot)) return
        when (screen.role) {
            ScreenRole.HOME -> onHome(screen, shot)
            ScreenRole.IN_RUN -> onInRun(screen, shot)
            ScreenRole.GAME_OVER -> onGameOver(screen)
            ScreenRole.POPUP -> screen.tap?.let {
                pendingPopup = screen.id
                say(BotEvent.CLOSING, screen.name)
                device.tap(it)
                delay(800)
            }
            ScreenRole.STORE -> onStore(shot)
            ScreenRole.CARDS -> onCards()
            ScreenRole.AD_PLAYING, ScreenRole.AD_CLOSE, ScreenRole.AD_CLAIM, ScreenRole.COIN_AD_OFFER, ScreenRole.GEM_AD_OFFER -> Unit
        }
    }

    /** El fin de partida con líneas de más (récord, causa de muerte): sin esto se perdía la partida. */
    private fun stretchedGameOver(shot: Shot): ScreenMatch? {
        val screen = calibration.screensOf(ScreenRole.GAME_OVER).firstNotNullOfOrNull {
            ScreenClassifier.stretched(shot.frame, it, settings.matchThreshold, settings.matchShape)
        } ?: return null
        trace("Fin de partida con el panel más alto: pulso en ${screen.tap}")
        return ScreenMatch(screen, 0.0, 1.0)
    }

    private suspend fun tryAd(shot: Shot): Boolean {
        for (reward in AdReward.entries) {
            val enabled = when (reward) {
                AdReward.COINS -> settings.coinAdsEnabled
                AdReward.GEMS -> settings.gemAdsEnabled
            }
            if (!enabled) continue
            val last = lastAdAttempt[reward]
            if (last != null && now() - last < AD_RETRY_GAP_MS) continue
            val button = calibration.adButtons[reward] ?: continue
            if (button.distance(shot.frame) > settings.matchThreshold ||
                button.similarity(shot.frame) < settings.matchShape) continue
            lastAdAttempt[reward] = now()
            adStartedAt = now()
            run?.let { it.adAttempts++ }
            say(BotEvent.OPEN_AD, reward)
            trace("Reward button tapped: ${reward.name}; payout unverified")
            device.tap(button.box.center)
            delay(1500)
            return true
        }
        return false
    }

    private fun endAd() {
        awaitingReceipt = false
        adStartedAt = null
        lastAdCloseAt = null
        pendingMark = null
        exitTaps.clear()
        noExitUntil = 0L
        xMissingNoted = false
    }

    /**
     * Sale de un anuncio cuyo final no está calibrado. Primero, los botones con nombre
     * («Cerrar», «Skip», «Reanudar»); si no hay, una X dibujada en una esquina de arriba
     * que se vea dos veces seguidas en el mismo sitio (en un video, lo que se mueve no
     * se repite). Nunca antes de [AD_MIN_WATCH_MS]: cerrar pronto puede perder el premio.
     */
    private suspend fun exitAd(shot: Shot): Boolean {
        val started = adStartedAt ?: return false
        val t = now()
        if (t - started < AD_MIN_WATCH_MS || t < noExitUntil) return false
        if (lastAdCloseAt?.let { t - it < AD_CLOSE_GAP_MS } == true) return false
        fun spent(p: Pt) = exitTaps.count { it.near(p, EXIT_SAME_SPOT) } >= MAX_EXIT_TAPS
        val exits = device.adExits().filterNot { spent(it.at) }
        val exit = AdExit.Kind.entries.firstNotNullOfOrNull { kind -> exits.firstOrNull { it.kind == kind } }
        val (at, what) = if (exit != null) {
            pendingMark = null
            exit.at to "«${exit.label}»"
        } else {
            val mark = CloseMark.find(shot.frame)?.center?.takeUnless(::spent)
            val seen = pendingMark
            pendingMark = mark
            if (mark == null || seen == null || !mark.near(seen, EXIT_SAME_SPOT)) {
                if (mark != null) trace("Posible X del anuncio en $mark: compruebo que sigue ahí")
                return false
            }
            pendingMark = null
            mark to "X"
        }
        // Al pulsar Cerrar durante un video, algunos preguntan si quieres perder el premio.
        if (exit?.kind == AdExit.Kind.RESUME) noExitUntil = t + AD_RESUME_PAUSE_MS
        say(if (exit?.kind == AdExit.Kind.RESUME) BotEvent.RESUME else BotEvent.EXIT_AD, what)
        trace("Salida de anuncio sin calibrar: $what en $at")
        exitTaps += at
        lastAdCloseAt = t
        device.tap(at)
        delay(1000)
        return true
    }

    private fun onUnknown(shot: Shot) {
        val since = unknownSince ?: now().also { unknownSince = it }
        val last = lastUnknownUpdate
        if (now() - since > 25_000 && (last == null || now() - last >= 30_000)) {
            // Se guarda para poder calibrarla: suele ser una variante de una pantalla conocida.
            if (last == null) device.keepCapture(shot, "desconocida")
            val best = ScreenClassifier.rank(shot.frame, calibration.screens).firstOrNull()
            say(BotEvent.UNKNOWN, (now() - since) / 1000, best?.screen?.role ?: "—",
                best?.let { (it.distance * 100).toInt() } ?: 100,
                best?.let { (it.shape * 100).toInt() } ?: 0, lastKnownRole ?: "—")
            lastUnknownUpdate = now()
        }
    }

    private suspend fun readTier(shot: Shot?, box: Box?): Int? {
        shot ?: return null
        box ?: return null
        val raw = reader.read(shot, box)
        val tier = raw?.let(NumberParser::parseTier)
        trace("Tier OCR: ${raw ?: "—"} → ${tier ?: "?"}")
        return tier
    }

    /** El nivel que toca según tus datos, o null si el bot no debe elegirlo. */
    private fun decideTier(current: Int?): TierChoice? {
        if (settings.tierMode != TierMode.AUTO || !calibration.canChooseTier()) return null
        // Uno más del más alto conocido: si ya lo desbloqueaste, las flechas llegan y lo prueba.
        // Si no, la flecha no avanza y [tierCeiling] lo descarta hasta que vuelva a arrancar.
        val choice = TierPlanner.choose(
            comparableRuns(), now(), minOf(settings.maxTier + 1, tierCeiling), settings.exploreShare, current,
        )
        // Al diario sólo va cuando cambia lo que decide, no en cada partida.
        if (choice.tier != lastChoice?.tier || choice.explore != lastChoice?.explore) {
            val event = when {
                choice.awaitingData -> Journal.WAIT
                choice.explore -> Journal.TRY
                else -> Journal.BEST
            }
            memory.brain = memory.brain.withLog(event.line(choice.tier, time = clock(now())))
        }
        lastChoice = choice
        return choice
    }

    private suspend fun onHome(screen: ScreenDef, shot: Shot) {
        run?.let { finishRun(it, it.wave.takeIf { w -> w > 0 }, null, "abandonada") }
        run = null
        stats.runOver()
        val tap = screen.tap ?: return say(BotEvent.BATTLE)
        // Use the frame that matched HOME so a new dialog cannot supply the tier.
        val reading = HomeTier.read(shot, screen, calibration.autoPreset, reader, labels, trace)
        if (reading.row != null) {
            val fresh = device.capture() ?: return
            if (device.foregroundPackage() != calibration.gamePackage ||
                classify(fresh)?.screen?.id != screen.id || !reading.unchanged(fresh.frame)) {
                trace("Home tier changed during OCR, waiting for a new frame")
                return
            }
        }
        val current = reading.tier
        if (current == null && settings.tierMode == TierMode.AUTO && calibration.canChooseTier()) {
            status.update { it.copy(tier = null) }
            say(BotEvent.READ_TIER)
            delay(900)
            return
        }
        if (current != lastHomeTier) tierTries = 0
        lastHomeTier = current
        status.update { it.copy(tier = current) }
        // Las flechas no pasan del nivel más alto que tienes: si se ve el siguiente, ya es tuyo.
        if (current == settings.maxTier + 1) unlocked(current)
        val wanted = plan?.tier ?: decideTier(current)?.also { plan = it }?.tier
        val prev = screen.tierPrev
        val next = screen.tierNext
        if (wanted != null && current != null && wanted != current && prev != null && next != null) {
            if (tierTries < MAX_TIER_TAPS) {
                tierTries++
                say(BotEvent.SWITCH, wanted, current)
                device.tap(if (wanted > current) next else prev)
                delay(900)
                return
            }
            // Las flechas no llegan: ese nivel no está desbloqueado.
            tierTries = 0
            // If the next tier is locked, re-evaluate the reachable tiers before starting.
            if (wanted > current) {
                tierCeiling = current
                memory.brain = memory.brain.withLog(Journal.FALLBACK.line(wanted, current, time = clock(now())))
                plan = decideTier(current)
                if (plan?.tier != current) return
            } else {
                say(BotEvent.READ_TIER)
                delay(15_000)
                return
            }
        }
        tierTries = 0
        // Sólo se apunta el nivel si se ha leído: si no, lo leerá ya en partida.
        plan = if (current == null) null else plan?.takeIf { it.tier == current } ?: TierChoice(current, false)
        if (settings.gemAdsEnabled && settings.storeGemAdsEnabled && calibration.storeAd != null && !storeChecked) {
            say(BotEvent.GIFT)
            device.tap(calibration.storeAd!!.tab)
            pendingGemBalance = null
            storeSearching = false
            delay(1000)
            return
        }
        if (preparesCards()) {
            if (current == null) return say(BotEvent.READ_TIER)
            if (preparedTier != current || preparedStrategy == null) {
                preparedStrategy = chooseStrategy(current)
                preparedTier = current
                cardsVerified = false
            }
            if (!cardsVerified) {
                // Si Cartas no llega a comprobarse (pantalla que no reconoce, Atrás), no insiste sin fin.
                if (++cardAttempts > MAX_CARD_ATTEMPTS) return pauseCards()
                say(BotEvent.CARDS, current)
                device.tap(calibration.cards!!.tab)
                delay(1000)
                return
            }
        }
        say(BotEvent.START, current ?: "?")
        requestBattle(tap)
    }

    private fun unlocked(tier: Int) {
        memory.raiseMaxTier(tier)
        tierCeiling = Int.MAX_VALUE
        memory.brain = memory.brain.withLog(Journal.UNLOCK.line(tier, time = clock(now())))
    }

    private fun classify(shot: Shot): ScreenMatch? =
        ScreenClassifier.classify(shot.frame, calibration.screens, settings.matchThreshold, settings.matchShape)
            ?: stretchedGameOver(shot)

    private suspend fun onGameOver(detected: ScreenDef) {
        val r = run
        stats.runOver()
        val shot: Shot?
        val screen: ScreenDef
        if (r != null) {
            // Never score or tap a different screen that appeared while the result settled.
            delay(2000)
            shot = device.capture() ?: return
            if (device.foregroundPackage()?.let { it != calibration.gamePackage } == true) return
            screen = classify(shot)?.screen?.takeIf { it.role == ScreenRole.GAME_OVER } ?: return
            val wave = screen.waveBox?.let { reader.read(shot, it) }
                ?.let(NumberParser::parseInt)?.takeIf { it > 0 && (r.wave == 0 || it in r.wave..r.wave + 30) }
                ?: r.wave.takeIf { it > 0 }
            val coins = ResultCoins.read(shot, screen, calibration.autoPreset, reader, r.coins.minimumTotal(), trace)
            if (r.tier == null) r.tier = readTier(shot, screen.tierBox)
            finishRun(r, wave, coins, "muerte")
            run = null
            if (singleBattle) {
                completed = true
                return
            }
            storeChecked = now() < storeNextCheckAt
            preparedStrategy = null
            preparedTier = null
            cardsVerified = false
        } else {
            shot = null
            screen = detected
        }
        val current = readTier(shot ?: device.capture(), screen.tierBox)
        val choice = decideTier(current)
        val home = screen.homeTap
        val sameTier = choice == null || choice.tier == current
        val checkStore = settings.gemAdsEnabled && settings.storeGemAdsEnabled && calibration.storeAd != null && !storeChecked
        val prepareCards = preparesCards() && !(sameTier && deckAlreadyOn(current, choice?.explore == true))
        if (home != null && shouldReturnHome(sameTier, checkStore, prepareCards)) {
            // Para cambiar de nivel hay que ir al inicio; allí se mueven las flechas.
            plan = choice
            tierTries = 0
            say(BotEvent.HOME)
            delay(1000)
            device.tap(home)
            delay(3000)
            return
        }
        plan = current?.let { t -> choice?.takeIf { it.tier == t } ?: TierChoice(t, false) }
        val tap = screen.tap ?: return say(BotEvent.RETRY)
        delay(1000)
        requestBattle(tap)
    }

    private suspend fun requestBattle(tap: Pt) {
        battleRequestedAt = if (device.tapBattle(tap)) now() else null
        delay(3000)
    }

    /**
     * Prepara ya la estrategia de la próxima partida. Si su mazo es el que quedó puesto y
     * comprobado, no hace falta ir a Cartas: se puede reintentar directamente.
     */
    private fun deckAlreadyOn(tier: Int?, exploringTier: Boolean): Boolean {
        val layout = calibration.cards ?: return false
        if (tier == null || !cardsReviewed || now() - layout.reviewedAt >= CARD_REVIEW_MS) return false
        if (preparedTier != tier || preparedStrategy == null) {
            preparedStrategy = chooseStrategy(tier, exploringTier)
            preparedTier = tier
        }
        val deck = preparedStrategy?.cards ?: return false
        cardsVerified = deck.size == layout.slots && deck.toSet() == layout.equipped.toSet()
        if (cardsVerified) trace("El mazo de ${preparedStrategy?.id} ya está puesto: reintento sin pasar por Cartas")
        return cardsVerified
    }

    private suspend fun onStore(shot: Shot) {
        val layout = calibration.storeAd ?: return say(BotEvent.SHOP)
        val previous = pendingGemBalance
        pendingGemBalance = null
        if (previous == null && storeChecked && expectedStoreGems == 40 && layout.gemBalance != null) {
            val balance = reader.read(shot, layout.gemBalance.balanceDigits())?.let(NumberParser::parseInt)
            trace("Free store balance after return: $balance; payout unverified")
        }
        if (previous != null && layout.gemBalance != null) {
            val after = reader.read(shot, layout.gemBalance.balanceDigits())?.let(NumberParser::parseInt)
            if (verifiedStoreReward(previous, after, expectedStoreGems)) {
                trace("Free store reward confirmed: $previous -> $after")
                say(BotEvent.STORE_RECEIVED)
            } else trace("Free store reward not confirmed: $previous -> $after")
        }
        if (!settings.gemAdsEnabled || !settings.storeGemAdsEnabled || storeChecked) {
            device.tap(layout.battleTab)
            delay(1000)
            return
        }
        if (!storeSearching) {
            storeSearching = true
            storePages = 0
            BetweenRuns.top(device, layout.area)
            return
        }
        val found = layout.locateOffer(shot.frame)
        if (found != null) {
            val dy = found.dy
            val video = layout.video.shifted(dy)
            val action = found.layout.action(shot.frame, dy, settings.matchThreshold)
            trace("Free store card: ${found.amount}, action=$action")
            if (action == StoreAction.SCROLL && ++storePages < 8) {
                BetweenRuns.down(device, layout.area)
                return
            }
            // El anuncio no siempre está disponible; un contador o botón distinto no sirve.
            storeChecked = true
            storeNextCheckAt = now() + STORE_RECHECK_MS
            if (action == StoreAction.VIDEO || action == StoreAction.CLAIM) {
                adStartedAt = now()
                say(BotEvent.SHOP_AD)
                expectedStoreGems = found.amount
                awaitingReceipt = action == StoreAction.CLAIM
                pendingGemBalance = layout.gemBalance?.balanceDigits()?.let { reader.read(shot, it)?.let(NumberParser::parseInt) }
                trace("Free store reward requested: $action, payout unverified")
                device.tap(video.box.center)
                delay(1500)
            } else {
                say(BotEvent.COOLDOWN)
                device.tap(layout.battleTab)
                delay(1000)
            }
            return
        }
        if (++storePages >= 8) {
            storeChecked = true
            storeNextCheckAt = now() + STORE_RECHECK_MS
            say(BotEvent.NO_GIFT)
            device.tap(layout.battleTab)
            delay(1000)
        } else BetweenRuns.down(device, layout.area)
    }

    private suspend fun onCards() {
        var layout = calibration.cards ?: return say(BotEvent.INVENTORY)
        val strategy = preparedStrategy.takeIf { preparesCards() } ?: run {
            device.tap(layout.battleTab)
            delay(1000)
            return
        }
        var problem = BotEvent.DECK_RETRY
        device.setOverlayVisible(false)
        val equipped = try {
            delay(350)
            val equipment = CardEquipment(device, reader, { calibration }, { settings }, trace)
            // Las cartas sólo cambian si las compras o mejoras tú: basta leerlas al arrancar
            // y cada pocas horas, no después de cada muerte.
            val fresh = cardsReviewed && now() - layout.reviewedAt < CARD_REVIEW_MS
            val reviewed = if (fresh) layout else equipment.review(layout, now())?.let { withCapacity(it, equipment) }
            if (reviewed == null) {
                problem = BotEvent.INVENTORY_RETRY
                false
            } else {
                // Se vuelve a elegir si cambiaron los espacios o el mazo usa una carta que no aparece.
                val stale = reviewed.fingerprint() != layout.fingerprint() || strategy.cards?.let { reviewed.fit(it) != it } != false
                memory.updateCards(reviewed)
                layout = reviewed
                cardsReviewed = true
                val selected = if (stale) chooseStrategy(preparedTier ?: 1).also { preparedStrategy = it } else strategy
                val deck = selected.cards
                (deck != null && equipment.equip(layout, deck)).also { ok ->
                    // Si algo falla a medias, no se sabe qué quedó puesto: se vuelve a leer.
                    if (ok) memory.updateCards(layout.copy(equipped = deck!!)) else cardsReviewed = false
                }
            }
        } finally { device.setOverlayVisible(true) }
        if (!equipped) {
            // Se guarda para ver qué había en pantalla: suele ser algo que cambió en el juego.
            device.capture()?.let { device.keepCapture(it, "cartas") }
            if (++cardAttempts > MAX_CARD_ATTEMPTS) return pauseCards()
            say(problem)
            delay(3000)
            return
        }
        cardAttempts = 0
        cardsVerified = true
        device.tap(layout.battleTab)
        delay(1000)
    }

    /** Al desbloquear un espacio el contador pasa de «4/4» a «4/5»: los mazos crecen con él. */
    private suspend fun withCapacity(layout: CardLayout, equipment: CardEquipment): CardLayout {
        val n = equipment.capacity(layout)?.takeIf { it != layout.slots } ?: return layout
        memory.brain = memory.brain.withLog(Journal.SLOTS.line(n, time = clock(now())))
        trace("Capacidad de cartas: ${layout.slots} → $n")
        return layout.withCapacity(n)
    }

    private fun cardsEnabled() = settings.cardStrategiesEnabled && calibration.cards != null
    private fun preparesCards() = cardsEnabled() && now() >= cardsPausedUntil

    /**
     * Cartas no se deja preparar: mejor jugar con el mazo que esté puesto que quedarse
     * parado toda la noche. Esas partidas no cuentan para aprender; vuelve a intentarlo luego.
     */
    private suspend fun pauseCards() {
        cardAttempts = 0
        cardsReviewed = false
        cardsPausedUntil = now() + CARD_PAUSE_MS
        memory.brain = memory.brain.withLog(Journal.CARDS.line(CARD_PAUSE_MS / 60_000, time = clock(now())))
        say(BotEvent.CARDS_FAILED, CARD_PAUSE_MS / 60_000)
        calibration.cards?.let { device.tap(it.battleTab) }
        delay(1000)
    }

    private fun policy() = "${settings.coinAdsEnabled}:${settings.gemAdsEnabled}"
    private fun learningContext() = Farming.context(settings, calibration)

    private fun comparableRuns() = Farming.comparable(memory.runs, learningContext())

    private fun chooseStrategy(tier: Int, exploringTier: Boolean = plan?.explore == true) =
        StrategySelector(memory, random, trace).choose(tier, exploringTier, calibration, policy())

    private fun inRunBox(screen: ScreenDef, pick: (ScreenDef) -> Box?): Box? =
        pick(screen) ?: calibration.screensOf(ScreenRole.IN_RUN).firstNotNullOfOrNull(pick)

    private fun updateHealth(r: ActiveRun, shot: Shot, hud: BattleHud?): Boolean {
        if (hud == null || r.stage == null) return false
        val hp = hud.health(shot.frame)
        val healthChanged = r.planner.updateHealth(hp)
        if (healthChanged) {
            trace("Emergency=${r.planner.urgent} hp=$hp")
            status.update { it.copy(emergency = r.planner.urgent) }
        }
        return healthChanged && r.planner.urgent
    }

    private suspend fun onInRun(screen: ScreenDef, shot: Shot) {
        val r = run ?: startRun(screen, shot).also { run = it }
        val urgent = updateHealth(r, shot, BattleHud.resolve(shot.frame, screen.waveBox))
        if (!r.bossBarSeen && calibration.autoPreset?.startsWith("ko-") == true &&
            BattleSignals.bossBarVisible(shot.frame)) {
            r.bossBarSeen = true
            trace("Boss health bar observed")
        }
        if (tryAd(shot)) return
        if (settings.floatingGemsEnabled) {
            val hud = inRunBox(screen) { it.waveBox }?.top
            if (hud != null && floatingGems.collect(shot, hud, now(), device, ::inRun)) {
                trace("Floating gem tap requested, wave=${r.wave}")
                return
            }
        }
        if (now() - r.lastWaveReadAt > WAVE_READ_MS) {
            r.lastWaveReadAt = now()
            if (!r.planner.urgent && calibration.autoPreset?.startsWith("ko-") == true) {
                BattleSignals.cashBox(shot.frame)?.let { box ->
                    BattleSignals.parseCash(reader.read(shot, box))?.let { r.cash = it }
                }
                BattleSignals.nearbyRedSquares(shot.frame)?.let { r.peakNearby = maxOf(it, r.peakNearby ?: 0) }
            }
            inRunBox(screen) { it.waveBox }?.let { box ->
                val text = reader.read(shot, box)
                trace("Oleada leída: «$text»")
                text?.let(NumberParser::parseInt)?.let { w ->
                    // Descarta lecturas absurdas (el lector a veces confunde dígitos).
                    if (r.wave == 0 || w in r.wave..r.wave + 300) r.wave = w
                }
                if (r.startWave == null && r.wave > 0) r.startWave = if (r.clean) 1 else r.wave
            }
            if (r.tier == null) r.tier = readTier(shot, inRunBox(screen) { it.tierBox })
            inRunBox(screen) { it.coinsBox }?.let { box ->
                val text = reader.read(shot, box)
                if (text != null && "/" in text) {
                    // El contador enseña el ritmo («315/min») en vez del saldo. Pulsarlo lo
                    // devuelve al saldo; pocas veces y con pausa, por si no responde.
                    if (r.hudTaps < MAX_HUD_TAPS && now() - r.lastHudTapAt > HUD_TAP_GAP_MS) {
                        trace("El contador de monedas enseña «$text»: lo pulso para ver el saldo")
                        r.hudTaps++
                        r.lastHudTapAt = now()
                        device.tap(box.center)
                        delay(600)
                    }
                } else {
                    text?.let(NumberParser::parse)?.let { r.coins.add(now(), it) }
                }
            }
            status.update { it.copy(wave = r.wave, tier = r.tier) }
        }
        if (urgent || now() - r.lastBuyAt >= settings.buyIntervalMs) {
            if (!r.planner.urgent) {
                val recovery = r.recovery
                discovery.scan(memory.calibration, settings, recovery?.expected.orEmpty())
                val visible = calibration.availableUpgrades()
                if (recovery != null && !recovery.resolved) {
                    val restored = recovery.observe(learningContext(), policy(), memory.brain)
                    if (restored != null) {
                        if (memory.brain !== restored) memory.brain = restored
                        trace("Recovery confirmed id=${r.startedAt} slots=${visible.size} strategy=${r.strategy.id} " +
                            "equivalent=${recovery.equivalent}")
                    } else if (recovery.resolved) trace("Recovery incompatible id=${r.startedAt}")
                }
                status.update { it.copy(sessionUpgrades = visible,
                    pendingUpgrades = if (recovery?.resolved == false) recovery.missing(visible).size else 0) }
            }
            buyStep(r)
            r.lastBuyAt = now()
            status.update { it.copy(runPurchases = r.purchases, purchaseAttempts = r.purchaseAttempts) }
        }
    }

    private suspend fun startRun(screen: ScreenDef, shot: Shot): ActiveRun {
        // Una partida sólo cuenta para aprender si el bot la vio empezar.
        val requested = battleRequestedAt?.let { now() - it in 0L until 90_000L } == true
        battleRequestedAt = null
        val planned = plan?.takeIf { requested }
        plan = null
        stats.runStarted()?.let { trace("Entre partidas: %.1f s hasta la nueva partida".format(it / 1000.0)) }
        val box = inRunBox(screen) { it.tierBox }
        val observed = if (box != null) readTier(shot, box)
            else BattleTier.read(shot, screen, calibration.autoPreset, reader)
        val tier = observed ?: planned?.tier
        val clean = requested && tier != null && (planned == null || planned.tier == tier)
        val explore = clean && planned?.explore == true
        // Never borrow a learned strategy, trial or deck from a guessed tier.
        val learnerTier = tier
        val policy = policy()
        val verified = learnerTier != null && clean && cardsVerified && preparedTier == tier && preparedStrategy != null &&
            memory.brain.learningContext == learningContext() && memory.brain.adPolicy == policy &&
            (!explore || preparedStrategy == memory.brain.learner(learnerTier).champion)
        // One provisional champion per cold start. Never try an unconfirmed candidate.
        val recovery = if (learnerTier != null && !recoveryAttempted && !cardsEnabled() && settings.adaptiveGrowth &&
            calibration.autoPreset?.startsWith("ko-") == true && !explore) {
            RecoveryPlan.find(memory.brain, learningContext(), policy, learnerTier, memory.runs)
        } else null
        if (recovery != null) {
            recoveryAttempted = true
            trace("Recovery pending tier=$learnerTier strategy=${recovery.champion.id} " +
                "visible=${calibration.availableUpgrades().size} expected=${recovery.expected.size}")
        }
        // A mid-run restart rediscovering slots is not a new experiment. Never replace
        // the saved duel with one for the temporary, incomplete set of visible buttons.
        val strategy = when {
            learnerTier == null -> DefaultStrategy.create().copy(id = "unverified-tier")
            recovery != null -> recovery.champion
            !clean -> {
                val joined = memory.brain.joinContext(learningContext(), policy,
                    calibration.cards.takeIf { settings.cardStrategiesEnabled })
                if (joined !== memory.brain) memory.brain = joined
                joined.learner(learnerTier).champion
            }
            verified -> preparedStrategy!!
            else -> chooseStrategy(learnerTier, explore)
        }
        preparedStrategy = null
        preparedTier = null
        cardsVerified = false
        val stage = if (recovery != null) recovery.stage else learnerTier?.let { memory.brain.stages[it] }
        status.update { it.copy(strategyId = strategy.id, tier = tier, wave = 0, runPurchases = 0, purchaseAttempts = 0,
            stage = stage, emergency = false, pendingUpgrades = recovery?.missing(calibration.availableUpgrades())?.size ?: 0) }
        if (clean) say(if (explore) BotEvent.EXPLORE_RUN else BotEvent.NEW_RUN, tier, strategy.id)
        else say(BotEvent.JOINED, tier ?: "?")
        val started = now()
        val targetContext = recovery?.target ?: learningContext()
        return ActiveRun(strategy, started, clean, learnerTier, tier, explore, policy, targetContext, verified, stage).also {
            it.recovery = recovery
            it.preparationMs = started - (cycleStart ?: started)
            if (learnerTier == null) {
                trace("Policy unverified id=$started tier=null clean=false trial=false strategy=${strategy.id}")
                return@also
            }
            val active = recovery?.learner ?: memory.brain.learner(learnerTier)
            it.strategyTrial = recovery == null && clean && active.challenger == strategy
            if (it.strategyTrial) {
                it.trialMethod = active.selectionMethod
                it.control = active.champion
            }
            val controlRun = if (it.strategyTrial) memory.runs.lastOrNull { row ->
                row.tier == tier && row.completedByBot && !row.explore && row.farmingContext == it.learningContext
            }?.startedAt else null
            trace("Policy start id=$started tier=$tier stage=$stage clean=$clean explore=$explore controlRun=$controlRun " +
                "context=${it.learningContext.hashCode()} strategy=${strategy.id} trial=${it.strategyTrial} " +
                "qChampion=${!it.strategyTrial && strategy.note == "Q-learning"} " +
                "champion=${active.champion.id} candidate=${active.challenger?.id} " +
                "method=${active.selectionMethod.replace(" ", "")} pairs=${active.challengerScores.size} " +
                "controls=${active.championScores.size} samples=${active.forecast?.samples}")
        }
    }

    private suspend fun buyStep(r: ActiveRun) {
        val started = now()
        try {
            buyAll(r)
        } finally {
            stats.buyMs += now() - started
        }
    }

    private suspend fun buyAll(r: ActiveRun) {
        val cal = calibration
        // If slots transiently disappear, even a later exact match cannot validate
        // decisions taken in the gap. Cold-start equivalence is checked separately.
        if (r.recovery?.resolved != false && r.learningContext != learningContext()) r.contextLost = true
        var buys = 0
        var attempts = 0
        wakeAffordable(r)
        while (buys < settings.maxBuysPerStep && attempts < settings.maxBuysPerStep + 2) {
            attempts++
            val t = now()
            val ready = cal.slots.map { it.upgrade }
                .filter { it !in r.maxed && (r.cooldownUntil[it] ?: 0L) <= t }.toSet()
            val choice = r.planner.choose(r.wave, ready, r.control)
            r.recovery?.checkChoice(cal.availableUpgrades(), r.planner, r.wave, ready, choice)
            if (choice == null) {
                trace("Fase ${r.planner.phaseIndex + 1}: nada que comprar ahora (en espera o al máximo)")
                return
            }
            val slot = cal.slotFor(choice) ?: return
            val spot = showSlot(slot)
            stats.buyAttempts++
            if (spot == null) {
                stats.notFound++
                r.missing++
                trace("No encuentro ${choice.label}: espero ${settings.unaffordableCooldownMs / 1000} s")
                r.cooldownUntil[choice] = now() + settings.unaffordableCooldownMs
                continue
            }
            val button = (slot.button ?: slot.box).shifted(spot.dy)
            if (ScreenClassifier.looksMaxed(spot.shot.frame, button)) {
                // Al máximo en esta partida: no se vuelve a intentar hasta la siguiente.
                trace("${choice.label} está al máximo")
                r.maxed += choice
                continue
            }
            val tone = ScreenClassifier.tone(spot.shot.frame, button)
            val broke = r.brokeTone[choice]
            if (broke != null && tone < broke + TONE_GAIN) {
                // Sigue gris como cuando no alcanzó: pulsarlo sólo gasta tiempo.
                stats.skippedTaps++
                trace("${choice.label} Sigue gris (tono $tone): no lo pulso")
                waitForMoney(r, choice)
                continue
            }
            if (!discovery.verify(slot, spot.shot, spot.dy, settings)) {
                r.rejected++
                trace("Unconfirmed upgrade ${choice.name}; skip")
                r.cooldownUntil[choice] = now() + settings.unaffordableCooldownMs
                continue
            }
            val look = Template.sample(spot.shot.frame, button, 40)
            r.purchaseAttempts++
            trace("Purchase attempt ${r.purchaseAttempts}: ${choice.name}, wave=${r.wave}")
            device.tap(button.center)
            delay(450)
            val after = device.capture() ?: return
            if (!inRun(after)) return
            val change = look.distance(after.frame)
            val waveBox = cal.screensOf(ScreenRole.IN_RUN).firstNotNullOfOrNull { it.waveBox }
            val hud = BattleHud.resolve(after.frame, waveBox)
            if (r.stage != null && slot.button != null) {
                hud?.priceBox(button)?.let { box ->
                    val price = r.planner.observePrice(choice, reader.read(after, box))
                    trace("Cost ${choice.name}=${price ?: "unverified"}")
                }
            }
            if (change >= settings.buyChangeThreshold) {
                trace("Comprado ${choice.label} (cambio ${"%.3f".format(change)}, oleada ${r.wave})")
                if (!r.planner.urgent) r.policyPurchases++
                if (r.planner.differsFromControl) {
                    r.changedChoices++
                    if (r.changedChoices == 1) trace("Policy applied id=${r.startedAt} strategy=${r.strategy.id} " +
                        "wave=${r.wave} choice=${choice.name} method=${r.trialMethod?.replace(" ", "")}")
                }
                r.planner.purchased(choice)
                r.brokeTone -= choice
                r.greyStreak -= choice
                r.purchases++
                stats.buys++
                buys++
            } else {
                // No cambió nada: no alcanzaba el dinero o ya está al máximo.
                trace("${choice.label} no cambió (${"%.3f".format(change)}): falta dinero, espero")
                r.unchanged++
                r.brokeTone[choice] = tone
                waitForMoney(r, choice)
            }
            updateHealth(r, after, hud)
        }
    }

    /**
     * Las mejoras en espera por falta de dinero que se ven ahora en pantalla y ya se han
     * iluminado vuelven a estar disponibles, sin esperar a que acabe su espera.
     */
    private suspend fun wakeAffordable(r: ActiveRun) {
        val waiting = r.brokeTone.keys.filter { (r.cooldownUntil[it] ?: 0L) > now() && it !in r.maxed }
        if (waiting.isEmpty()) return
        val cal = calibration
        val area = cal.listArea() ?: return
        val shot = device.capture() ?: return
        if (!inRun(shot)) return
        val tab = if (cal.tabHeaders.isEmpty()) null else ScreenClassifier.activeTab(shot.frame, cal.tabHeaders, settings.matchThreshold) ?: return
        for (upgrade in waiting) {
            val slot = cal.slotFor(upgrade) ?: continue
            if (tab != null && slot.tab != tab) continue
            val dy = discovery.locate(shot.frame, slot, cal, area, settings.slotSimilarity) ?: continue
            val tone = ScreenClassifier.tone(shot.frame, (slot.button ?: slot.box).shifted(dy))
            if (tone >= r.brokeTone.getValue(upgrade) + TONE_GAIN) {
                trace("${upgrade.label} ya se ilumina: lo intento sin esperar")
                r.cooldownUntil -= upgrade
                r.greyStreak -= upgrade
            }
        }
    }

    /**
     * Espera 10 s, 20 s y luego 30 s si sigue sin alcanzar: ir a mirarla cambia de pestaña o
     * mueve la lista. Si se ilumina estando a la vista, se compra antes (ver [wakeAffordable]).
     */
    private fun waitForMoney(r: ActiveRun, upgrade: Upgrade) {
        val streak = (r.greyStreak[upgrade] ?: 0) + 1
        r.greyStreak[upgrade] = streak
        r.cooldownUntil[upgrade] = now() + minOf(settings.unaffordableCooldownMs * streak, MAX_MONEY_WAIT_MS)
    }

    private fun inRun(shot: Shot) =
        ScreenClassifier.classify(shot.frame, calibration.screens, settings.matchThreshold, settings.matchShape)
            ?.screen?.role == ScreenRole.IN_RUN

    private class Spot(val shot: Shot, val dy: Int)

    /**
     * Deja [slot] a la vista y devuelve la captura y cuánto se ha movido desde donde se
     * calibró. Primero abre su pestaña (sin tocarla si ya está abierta, porque eso cierra
     * el panel); luego sube la lista del todo y la va bajando a pasos hasta encontrarla.
     */
    private suspend fun showSlot(slot: UpgradeSlot): Spot? {
        val cal = calibration
        val area = cal.listArea() ?: return null
        var wentTop = false
        var beforeStep: Template? = null
        repeat(MAX_SEARCH_STEPS) {
            val shot = device.capture() ?: return null
            if (!inRun(shot)) return null
            if (cal.tabHeaders.isNotEmpty() &&
                ScreenClassifier.activeTab(shot.frame, cal.tabHeaders, settings.matchThreshold) != slot.tab
            ) {
                trace("Abro la pestaña ${slot.tab.label}")
                stats.tabOpens++
                device.tap(cal.tabs[slot.tab] ?: return null)
                delay(700)
                wentTop = false
                beforeStep = null
                return@repeat
            }
            discovery.locate(shot.frame, slot, cal, area, settings.slotSimilarity)
                ?.let { return Spot(shot, it) }
            if (!wentTop) {
                scrollToTop(area)
                wentTop = true
                return@repeat
            }
            // Si la lista no se movió con el último paso, ya estaba al fondo: no está.
            if (beforeStep?.let { it.distance(shot.frame) < LIST_STILL } == true) return null
            beforeStep = Template.sample(shot.frame, area, 24)
            stepDown(area)
        }
        return null
    }

    private suspend fun scrollToTop(area: Box) {
        stats.scrolls++
        // Por el hueco entre las dos columnas, para no pulsar ningún botón.
        val x = area.center.x
        repeat(2) { device.swipe(Pt(x, area.top + 40), Pt(x, area.bottom - 20), 150) }
        delay(800)
    }

    private suspend fun stepDown(area: Box) {
        stats.scrolls++
        val x = area.center.x
        val from = area.bottom - 30
        device.drag(Pt(x, from), Pt(x, from - area.height / 2), 500)
        delay(300)
    }

    private fun finishRun(r: ActiveRun, wave: Int?, coins: Double?, reason: String) {
        val end = now()
        cycleStart = end
        val whole = r.clean && reason == "muerte" && coins != null
        val gained = if (whole) coins else r.coins.gained()
        val minutes = if (whole) Farming.minutes(r.startedAt, end, r.preparationMs) else r.coins.minutes()
        val cpm = if (whole || !r.clean) Farming.rate(gained, minutes) else null
        val metric = if (settings.waveLearningEnabled) "oleadas" else "CPH"
        val score = if (settings.waveLearningEnabled) wave?.takeIf { it > 0 }?.toDouble() else if (whole) cpm?.times(60.0) else null
        val brainAtEnd = memory.brain
        val active = r.learnerTier?.let { brainAtEnd.learner(it) }
        val aligned = active != null && brainAtEnd.learningContext == r.learningContext && brainAtEnd.adPolicy == r.adPolicy &&
            brainAtEnd.stages[r.learnerTier] == r.stage &&
            (if (r.strategyTrial) active.challenger == r.strategy else active.champion == r.strategy)
        val recoveryOk = !r.contextLost && (r.recovery?.eligible ?: true)
        val counted = recoveryOk && aligned && r.clean && reason == "muerte" && score != null && r.tier != null && r.tier == r.learnerTier &&
            r.adPolicy == policy() && r.learningContext == learningContext() &&
            (!cardsEnabled() || r.preparedCards)
        trace("Run summary tier=${r.tier} metric=$metric counted=$counted score=$score " +
            "complete=$whole sameContext=${r.learningContext == learningContext()} prepMs=${r.preparationMs} " +
            "id=${r.startedAt} strategy=${r.strategy.id} trial=${r.strategyTrial} explore=${r.explore} " +
            "aligned=$aligned recoveryOk=$recoveryOk wave=$wave coins=$coins minutes=$minutes policyBuys=${r.policyPurchases} " +
            "changed=${r.changedChoices} context=${r.learningContext.hashCode()} reason=${reason.replace(" ", "_")}")
        memory.addRun(
            RunRecord(
                r.startedAt, end, wave, coins, cpm, r.strategy.id, counted, r.purchases, reason,
                tier = r.tier,
                startWave = r.startWave,
                gained = gained.takeIf { cpm != null },
                minutes = minutes.takeIf { cpm != null },
                explore = r.explore,
                adAttempts = r.adAttempts,
                purchaseAttempts = r.purchaseAttempts,
                cards = r.strategy.cards.orEmpty().takeIf { r.preparedCards }.orEmpty(),
                learningMetric = metric,
                preparationMs = r.preparationMs,
                farmingContext = r.learningContext,
                strategyTrial = r.strategyTrial,
                trialMethod = r.trialMethod, controlId = r.control?.id,
                qChampion = !r.strategyTrial && r.strategy.note == "Q-learning",
                policyPurchases = r.policyPurchases, changedChoices = r.changedChoices,
                upgradePurchases = r.planner.totalBought.toMap(),
                emergencyCount = r.planner.emergencyCount,
                lastCashSample = r.cash,
                bossBarSeen = r.bossBarSeen,
                peakNearbySquares = r.peakNearby,
                missingSlots = r.missing,
                rejectedLabels = r.rejected,
                unchangedButtons = r.unchanged,
                discoveredUpgrades = (calibration.availableUpgrades() - memory.calibration.availableUpgrades()).toList(),
                lastHealthRatio = r.planner.lastHealthRatio,
            ),
        )
        // Los niveles se desbloquean de uno en uno: una partida en el siguiente prueba que ya lo tienes.
        r.tier?.takeIf { r.clean && reason == "muerte" && it == settings.maxTier + 1 }?.let(::unlocked)
        if (counted && !r.explore && !memory.unsafeToStart) {
            val learner = Learner(settings.minPairs, settings.maxPairs, random = random)
            val brain = memory.brain
            val updated = learner.report(active, r.strategy.id, score, metric)
            memory.brain = brain.with(r.learnerTier, updated)
            trace("Policy result id=${r.startedAt} strategy=${r.strategy.id} champion=${updated.champion.id} " +
                "candidate=${updated.challenger?.id} controls=${updated.championScores.size} pairs=${updated.challengerScores.size} " +
                "promoted=${active.champion != updated.champion} generation=${updated.generation}")
        }
        status.update {
            it.copy(
                sessionRuns = it.sessionRuns + 1,
                sessionCoins = it.sessionCoins + (gained ?: 0.0),
                message = BotMessage(
                    BotEvent.FINISHED,
                    listOf(reason, r.tier ?: "?", wave ?: "?", coins?.let(NumberParser::format) ?: "?",
                        cpm?.let { rate -> NumberParser.format(rate * 60.0) } ?: "?"),
                ),
            )
        }
    }

    private fun clock(t: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = t }
        return "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    companion object {
        const val TICK_MS = 500L
        const val SUMMARY_MS = 60_000L
        /** Cuánto más azul tiene que verse un botón para que valga la pena volver a pulsarlo. */
        const val TONE_GAIN = 5
        const val MAX_MONEY_WAIT_MS = 30_000L
        const val STORE_RECHECK_MS = 20 * 60_000L
        const val CARD_REVIEW_MS = 6 * 60 * 60_000L
        /** Visitas a Cartas sin comprobar el mazo antes de jugar con el que esté puesto. */
        const val MAX_CARD_ATTEMPTS = 3
        const val CARD_PAUSE_MS = 60 * 60_000L
        const val WAVE_READ_MS = 15_000L
        const val MAX_SEARCH_STEPS = 14
        const val LIST_STILL = 0.01
        const val MAX_TIER_TAPS = 6
        const val MAX_HUD_TAPS = 3
        const val HUD_TAP_GAP_MS = 20_000L
        const val AD_RETRY_GAP_MS = 60_000L
        const val AD_CLOSE_GAP_MS = 2000L
        const val AD_WAIT_NOTICE_MS = 180_000L
        /** Lo que dura como mucho un video con recompensa antes de dar el premio. */
        const val AD_MIN_WATCH_MS = 30_000L
        const val AD_RESUME_PAUSE_MS = 20_000L
        const val ANCHOR_TAP_MARGIN = 20
        const val EXIT_SAME_SPOT = 12
        const val MAX_EXIT_TAPS = 3
    }
}
