package com.arisa.towerbot.core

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
            val valid = ended.filter { it.counted && it.endReason == "muerte" && it.startedAt < it.endedAt &&
                it.coins != null && it.coins == it.gained && it.preparationMs != null && it.preparationMs >= 0 && Farming.rate(it.gained, it.minutes) != null }
            return FarmSummary(valid.size, ended.size - valid.size, valid.sumOf { it.gained!! },
                valid.sumOf { it.minutes!! }, valid.sumOf { it.preparationMs!! } / 1000,
                valid.sumOf { it.purchases }, valid.sumOf { it.purchaseAttempts ?: it.purchases })
        }
    }
}
