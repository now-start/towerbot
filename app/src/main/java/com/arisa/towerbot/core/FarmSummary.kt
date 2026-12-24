package com.arisa.towerbot.core

/** A late join may end in defeat and yield a HUD rate. It is still only a journal entry.
 * A missing first-wave reading is allowed for otherwise valid historical runs. */
internal val RunRecord.completedByBot: Boolean
    get() = counted && endReason == "muerte" && startedAt < endedAt && (startWave == null || startWave == 1)

/** CPH uses the whole cycle. Preserve prior measurement rules for other modes. */
internal val RunRecord.hasCoinMeasurement: Boolean
    get() = completedByBot && Farming.rate(gained, minutes) != null &&
        (learningMetric != "CPH" ||
            (coins == gained && preparationMs != null && preparationMs >= 0 && minutes != null &&
                preparationMs / 60_000.0 < minutes))

/**
 * Group by finish time. Never prorate a long run across the window boundary.
 * The numerator and denominator always come from the same validated cycles.
 */
internal data class FarmSummary(
    val cycles: Int, val excluded: Int, val coins: Double,
    val minutes: Double, val preparationSeconds: Long,
    val purchased: Int, val attempts: Int,
) {
    val perHour: Double? get() = Farming.rate(coins, minutes)?.times(60)

    companion object {
        fun between(history: List<RunRecord>, from: Long, now: Long): FarmSummary {
            val ended = history.filter { it.endedAt in from..now }
            val valid = ended.filter {
                it.hasCoinMeasurement && it.coins == it.gained && it.preparationMs != null && it.preparationMs >= 0
            }
            return FarmSummary(valid.size, ended.size - valid.size, valid.sumOf { it.gained!! },
                valid.sumOf { it.minutes!! }, valid.sumOf { it.preparationMs!! } / 1000,
                valid.sumOf { it.purchases }, valid.sumOf { it.purchaseAttempts ?: it.purchases })
        }
    }
}
