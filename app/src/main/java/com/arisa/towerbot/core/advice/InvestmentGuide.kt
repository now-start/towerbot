package com.arisa.towerbot.core.advice

import com.arisa.towerbot.core.completedByBot

import com.arisa.towerbot.core.RunRecord

/** User statements only. Never treat a bundled calibration as proof of ownership. */
enum class AccountFact { GAME_SPEED_MAX, GOLDEN_TOWER, BLACK_HOLE, COINS_CARD, GENERATOR }
enum class Investment {
    MORE_DATA, STABILIZE, KILL_BONUS,
    CHECK_SPEED, GAME_SPEED, LAB_SPEED, HOLE_LAB,
    CHECK_WEAPONS, SYNC, GOLDEN_BONUS, COMPARE_WEAPONS,
    CHECK_CARDS, TEST_COINS, KEEP_DECK,
    CHECK_GENERATOR, COMPARE_GENERATORS, SAVE_MODULES,
}
data class InvestmentPlan(
    val samples: Int, val tier: Int?, val hourly: Double?, val workshops: Investment,
    val laboratory: Investment, val weapon: Investment, val cards: Investment, val modules: Investment,
)

object InvestmentGuide {
    /** Last ten eligible runs on the most recent tier. Use real elapsed time and a single context. */
    fun plan(history: List<RunRecord>, answers: Map<AccountFact, Boolean>, now: Long): InvestmentPlan {
        val valid = history.asReversed().filter {
            it.completedByBot && (it.tier ?: 0) > 0 &&
                it.farmingContext != null && it.endedAt in (now - 7L * 86_400_000)..now &&
                it.endedAt > it.startedAt && it.minutes != null && it.minutes.isFinite() && it.minutes >= 0.5 &&
                it.gained != null && it.gained.isFinite() && it.gained > 0
        }
        val latest = valid.firstOrNull()
        val same = valid.filter { it.tier == latest?.tier && it.farmingContext == latest?.farmingContext }.take(10)
        val total = same.sumOf { it.minutes!! }
        val hourly = if (total > 0) (same.sumOf { it.gained!! } / total * 60).takeIf { it.isFinite() } else null
        val golden = answers[AccountFact.GOLDEN_TOWER]
        val hole = answers[AccountFact.BLACK_HOLE]
        return InvestmentPlan(same.size, latest?.tier, hourly,
            when {
                same.size < 3 -> Investment.MORE_DATA
                same.count { it.emergencyCount > 0 } * 2 >= same.size -> Investment.STABILIZE
                else -> Investment.KILL_BONUS
            },
            when (answers[AccountFact.GAME_SPEED_MAX]) {
                null -> Investment.CHECK_SPEED
                false -> Investment.GAME_SPEED
                true -> if (hole == true) Investment.HOLE_LAB else Investment.LAB_SPEED
            },
            when {
                golden == null || hole == null -> Investment.CHECK_WEAPONS
                golden && hole -> Investment.SYNC
                golden -> Investment.GOLDEN_BONUS
                else -> Investment.COMPARE_WEAPONS
            },
            when (answers[AccountFact.COINS_CARD]) {
                null -> Investment.CHECK_CARDS
                true -> Investment.TEST_COINS
                false -> Investment.KEEP_DECK
            },
            when (answers[AccountFact.GENERATOR]) {
                null -> Investment.CHECK_GENERATOR
                true -> Investment.COMPARE_GENERATORS
                false -> Investment.SAVE_MODULES
            },
        )
    }
}
