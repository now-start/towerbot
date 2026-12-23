package com.arisa.towerbot.core

/** Time is wall-clock time, including shopping, retries and loading before the run. */
internal object Farming {
    // An update can change the meaning of a previous result even if the slots look identical.
    @Volatile internal var revisionKey: String = ""
    const val INVALID_DATA = ":invalid-data"

    fun minutes(start: Long, end: Long, preparationMs: Long): Double? {
        if (end <= start || preparationMs < 0) return null
        val active = end - start
        if (active < 30_000) return null
        return (active.toDouble() + preparationMs) / 60_000.0
    }

    fun rate(coins: Double?, minutes: Double?): Double? {
        if (coins == null || !coins.isFinite() || coins <= 0 ||
            minutes == null || !minutes.isFinite() || minutes < 0.5) return null
        return (coins / minutes).takeIf { (it * 60.0).isFinite() }
    }

    fun comparable(history: List<RunRecord>, context: String) =
        history.filter { it.counted && it.farmingContext == context }

    fun context(s: BotSettings, calibration: Calibration, available: Set<Upgrade> = calibration.availableUpgrades()) =
        context(s, available, if (s.cardStrategiesEnabled) calibration.cards?.fingerprint() else null)

    fun context(s: BotSettings, upgrades: Set<Upgrade>, cards: String?) = listOf(
        "cycle2", s.waveLearningEnabled, s.coinAdsEnabled, s.gemAdsEnabled, s.storeGemAdsEnabled,
        s.floatingGemsEnabled, s.adaptiveGrowth, s.buyIntervalMs, s.maxBuysPerStep,
        cards ?: "-", upgrades.map { it.name }.sorted().joinToString(",")
    ).joinToString(":") + revisionKey
}
