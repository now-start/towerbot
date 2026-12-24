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
        history.filter { it.completedByBot && it.farmingContext == context }

    fun context(s: BotSettings, calibration: Calibration, available: Set<Upgrade> = calibration.availableUpgrades()) =
        context(s, available, if (s.cardStrategiesEnabled) calibration.cards?.fingerprint() else null)

    private const val VERSION = "cycle2"
    private val upgradeNames = Upgrade.entries.associateBy { it.name }
    private fun encode(upgrades: Set<Upgrade>) = upgrades.map { it.name }.sorted().joinToString(",")

    // Only the canonical on-device format may supply previously measured slot names.
    // The six booleans, buy interval, burst limit and deck fingerprint form the settings.
    private val contextPattern = Regex(
        "($VERSION:(?:(?:true|false):){6}(0|[1-9][0-9]*):(0|[1-9][0-9]*):(-|/(?:0|[1-9][0-9]*))):" +
            "([A-Z_,0-9]*)(:game=[^:]+:data=[a-f0-9]{1,16})?"
    )

    internal data class DiscoveryKey(val settings: String, val upgrades: Set<Upgrade>, val revision: String) {
        fun covers(other: DiscoveryKey) = settings == other.settings && revision == other.revision &&
            upgrades.containsAll(other.upgrades)
    }

    internal fun discoveryKey(context: String): DiscoveryKey? {
        val (settings, interval, burst, cards, raw, revision) = contextPattern.matchEntire(context)?.destructured
            ?: return null
        if (interval.toLongOrNull() == null || burst.toIntOrNull() == null ||
            (cards != "-" && cards.drop(1).toIntOrNull() == null)) return null
        val upgrades = if (raw.isEmpty()) emptySet() else raw.split(',').map { upgradeNames[it] ?: return null }.toSet()
        if (encode(upgrades) != raw) return null // also rejects repeated or unordered IDs
        return DiscoveryKey(settings, upgrades, revision)
    }

    fun upgradesIn(context: String): Set<Upgrade>? = discoveryKey(context)?.upgrades

    fun context(s: BotSettings, upgrades: Set<Upgrade>, cards: String?) = listOf(
        VERSION, s.waveLearningEnabled, s.coinAdsEnabled, s.gemAdsEnabled, s.storeGemAdsEnabled,
        s.floatingGemsEnabled, s.adaptiveGrowth, s.buyIntervalMs, s.maxBuysPerStep,
        cards ?: "-", encode(upgrades)
    ).joinToString(":") + revisionKey
}
