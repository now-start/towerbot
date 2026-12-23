package com.arisa.towerbot.core

import org.junit.Assert.*
import org.junit.Test

class FarmingTest {
    @Test fun setupTimeCanReverseTheWinningTier() {
        fun completed(tier: Int, coins: Double, prep: Long): RunRecord {
            val time = Farming.minutes(60_000, 120_000, prep)
            return RunRecord(60_000, 120_000, 100, coins, Farming.rate(coins, time), "A", true, 0,
                "muerte", tier, gained = coins, minutes = time, preparationMs = prep)
        }
        val slow = completed(1, 120.0, 60_000)
        val fast = completed(2, 100.0, 0)
        val runs = List(3) { slow } + List(3) { fast }
        assertEquals(3600.0, slow.coinsPerHour!!, 0.001)
        assertEquals(2, TierPlanner.choose(runs, 120_000, 2, 0.0, 1).tier)
        val invalid = listOf(fast.copy(counted=false), fast.copy(endReason="stop"),
            fast.copy(gained=Double.NaN), fast.copy(endedAt=121_000), fast.copy(minutes=Double.POSITIVE_INFINITY))
        assertEquals(0, TierPlanner.stats(invalid, 2..2, 120_000).single().runs)
    }

    @Test fun rejectsPartialTimeAndInvalidRates() {
        assertNull(Farming.minutes(0, 25_000, 300_000))
        assertNull(Farming.minutes(500, 100, 0))
        assertNull(Farming.minutes(0, 60_000, -1))
        assertNull(Farming.rate(null, 1.0))
        assertNull(Farming.rate(Double.NaN, 1.0))
        assertNull(Farming.rate(1.0, Double.NaN))
    }

    @Test fun contextChangesWithUnlocksAndSettingsButNotOrdering() {
        val s = BotSettings()
        val all = Upgrade.entries.toSet()
        val key = Farming.context(s, all, null)
        assertEquals(key, Farming.context(s, all.reversed().toSet(), null))
        assertNotEquals(key, Farming.context(s, all - Upgrade.SALUD, null))
        assertNotEquals(key, Farming.context(s.copy(waveLearningEnabled=true), all, null))
        assertNotEquals(key, Farming.context(s, all, "deck"))
    }
}
