package com.arisa.towerbot.core.advice

import com.arisa.towerbot.core.RunRecord
import org.junit.Assert.*
import org.junit.Test

class InvestmentGuideTest {
    private val run = RunRecord(0, 60_000, 100, 100.0, 100.0, "A", true, 2, "muerte",
        tier = 1, gained = 100.0, minutes = 1.0, farmingContext = "cycle2")

    @Test fun noDataIsDifferentFromNegativeAnswer() {
        val empty = InvestmentGuide.plan(emptyList(), emptyMap(), 60_000)
        assertNull(empty.hourly)
        assertEquals(Investment.MORE_DATA, empty.workshops)
        assertEquals(Investment.CHECK_GENERATOR, empty.modules)
        assertEquals(Investment.CHECK_CARDS, empty.cards)
        assertEquals(Investment.CHECK_WEAPONS, empty.weapon)
        val no = InvestmentGuide.plan(emptyList(), AccountFact.entries.associateWith { false }, 60_000)
        assertEquals(Investment.SAVE_MODULES, no.modules)
        assertEquals(Investment.KEEP_DECK, no.cards)
        assertEquals(Investment.COMPARE_WEAPONS, no.weapon)
        assertEquals(Investment.GAME_SPEED, no.laboratory)
    }

    @Test fun filtersInvalidAndUnrelatedHistoryAndUsesTotalTime() {
        val data = listOf(run.copy(tier = 2), run.copy(farmingContext = null), run.copy(farmingContext = "old"),
            run.copy(endedAt = 70_000), run.copy(counted = false), run.copy(gained = Double.NaN),
            run.copy(minutes = 3.0, emergencyCount = 2), run.copy(emergencyCount = 1), run)
        val plan = InvestmentGuide.plan(data, AccountFact.entries.associateWith { true }, 60_000)
        assertEquals(3, plan.samples)
        assertEquals(3600.0, plan.hourly!!, 0.01)
        assertEquals(Investment.STABILIZE, plan.workshops)
        assertEquals(Investment.SYNC, plan.weapon)
        assertEquals(Investment.HOLE_LAB, plan.laboratory)
        assertEquals(Investment.COMPARE_GENERATORS, plan.modules)
        assertEquals(Investment.TEST_COINS, plan.cards)
    }

    @Test fun windowIsBoundedAndExpires() {
        val data = List(15) { run }
        assertEquals(10, InvestmentGuide.plan(data, emptyMap(), 60_000).samples)
        assertEquals(Investment.KILL_BONUS, InvestmentGuide.plan(data, emptyMap(), 60_000).workshops)
        assertEquals(0, InvestmentGuide.plan(data, emptyMap(), 8L * 86_400_000).samples)
    }
}
