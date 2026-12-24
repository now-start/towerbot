package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthStage
import kotlinx.serialization.Serializable

@Serializable
data class BotSettings(
    val stopAtEnabled: Boolean = true,
    val stopHour: Int = 7,
    val stopMinute: Int = 0,
    val maxBatteryTempC: Float = 43f,
    val buyIntervalMs: Long = 2500,
    val maxBuysPerStep: Int = 4,
    val matchThreshold: Double = 0.10,
    val matchShape: Double = 0.6,
    val slotSimilarity: Double = 0.8,
    val buyChangeThreshold: Double = 0.01,
    val unaffordableCooldownMs: Long = 10_000,
    val tierMode: TierMode = TierMode.AUTO,
    /** El nivel más alto que tienes desbloqueado. */
    val maxTier: Int = 3,
    /** Parte del tiempo que dedica a probar otros niveles. */
    val exploreShare: Double = 0.15,
    /** Un duelo decide como pronto tras [minPairs] pares de partidas y como tarde tras [maxPairs]. */
    val minPairs: Int = 2,
    val maxPairs: Int = 4,
    val coinAdsEnabled: Boolean = true,
    val gemAdsEnabled: Boolean = true,
    val storeGemAdsEnabled: Boolean = true,
    val cardStrategiesEnabled: Boolean = true,
    val waveLearningEnabled: Boolean = false,
    val floatingGemsEnabled: Boolean = true,
    val adaptiveGrowth: Boolean = true,
) {
    fun enableFeatures() = copy(
        stopAtEnabled = true, tierMode = TierMode.AUTO, adaptiveGrowth = true,
        coinAdsEnabled = true, gemAdsEnabled = true, storeGemAdsEnabled = true,
        cardStrategiesEnabled = true, floatingGemsEnabled = true,
    )
}

/**
 * Una partida. [coins]: lo que dice el resumen al morir (la partida entera). [gained] y
 * [minutes]: las monedas que el bot vio entrar y en cuánto tiempo, de donde sale
 * [coinsPerMinute]; si el bot no vio empezar la partida, salen del contador de arriba.
 * [startWave]: la oleada en la que el bot la cogió (1 si la empezó él).
 * [explore]: el nivel se eligió para aprender, no por ser el mejor.
 */
@Serializable
data class RunRecord(
    val startedAt: Long,
    val endedAt: Long,
    val wave: Int?,
    val coins: Double?,
    val coinsPerMinute: Double?,
    val strategyId: String,
    val counted: Boolean,
    val purchases: Int,
    val endReason: String,
    val tier: Int? = null,
    val startWave: Int? = null,
    val gained: Double? = null,
    val minutes: Double? = null,
    val explore: Boolean = false,
    val adAttempts: Int = 0,
    val cards: List<String> = emptyList(),
    val learningMetric: String = "monedas/min",
    val purchaseAttempts: Int? = null,
    // Preparation is charged to the upcoming run, exactly once. Null identifies legacy runs.
    val preparationMs: Long? = null,
    val farmingContext: String? = null,
    val strategyTrial: Boolean = false,
    val upgradePurchases: Map<Upgrade, Int> = emptyMap(),
    val emergencyCount: Int = 0,
    val lastCashSample: Double? = null,
    val bossBarSeen: Boolean = false,
    val peakNearbySquares: Int? = null,
    val missingSlots: Int = 0,
    val rejectedLabels: Int = 0,
    val unchangedButtons: Int = 0,
    val discoveredUpgrades: List<Upgrade> = emptyList(),
    val lastHealthRatio: Double? = null,
    // Origin of the executed strategy. Old records do not identify the selector.
    val trialMethod: String? = null,
    val qChampion: Boolean = false,
    val controlId: String? = null,
    val policyPurchases: Int? = null,
    val changedChoices: Int? = null,
    /** First OCR reading, retained even if a correction is undone. */
    val originalCoins: Double? = null,
) {
    val coinsPerHour: Double? get() = coinsPerMinute?.times(60.0)?.takeIf { it.isFinite() }
}

data class BotStatus(
    val sessionUpgrades: Set<Upgrade> = emptySet(),
    val pendingUpgrades: Int = 0,
    val running: Boolean = false,
    val screen: String = "—",
    val tier: Int? = null,
    val wave: Int = 0,
    val strategyId: String? = null,
    val runPurchases: Int = 0,
    val purchaseAttempts: Int = 0,
    val sessionRuns: Int = 0,
    val sessionCoins: Double = 0.0,
    val message: BotMessage? = null,
    val stage: GrowthStage? = null,
    val emergency: Boolean = false,
)
