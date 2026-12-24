package com.arisa.towerbot.core

/** Una captura lista para mirar. */
interface Shot {
    val frame: Frame
}

/** Lo que el bot puede hacer con el teléfono. */
interface Device {
    suspend fun capture(): Shot?
    suspend fun tap(p: Pt)
    /** A battle is eligible only after our start/retry touch has completed. */
    suspend fun tapBattle(p: Pt): Boolean {
        tap(p)
        return true
    }
    suspend fun swipe(from: Pt, to: Pt, durationMs: Long)

    /** Arrastra despacio y se queda quieto antes de soltar, para que la lista no siga deslizándose. */
    suspend fun drag(from: Pt, to: Pt, durationMs: Long)
    fun launchGame(packageName: String)
    fun foregroundPackage(): String?
    fun ownPackage(): String
    fun batteryTempC(): Float?
    fun setOverlayVisible(visible: Boolean) {}

    /** Guarda [shot] en el teléfono para revisarla después. */
    fun keepCapture(shot: Shot, name: String) {}

    /** Botones de cerrar, saltar o reanudar que los anuncios anuncian por accesibilidad. */
    fun adExits(): List<AdExit> = emptyList()
}

/** Lee el texto de una zona de una captura. */
fun interface NumberReader {
    suspend fun read(shot: Shot, box: Box): String?
}

/** Donde el bot guarda lo que necesita entre noches. */
interface BotMemory {
    val unsafeToStart: Boolean get() = false
    val calibration: Calibration
    val settings: BotSettings
    var brain: BrainState
    val runs: List<RunRecord>
    fun addRun(run: RunRecord)
    fun updateCards(cards: CardLayout) {}
    /** Ya juegas el Nivel [tier]: pasa a ser el más alto desbloqueado si lo era uno menor. */
    fun raiseMaxTier(tier: Int) {}
}
