package com.arisa.towerbot.core

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CompatibilityTest {
    @Test fun retainsOptOutsAndUserLimits() {
        val settings = Json.decodeFromString(BotSettings.serializer(),
            """{"stopAtEnabled":false,"maxTier":7,"coinAdsEnabled":false,"waveLearningEnabled":false}""")
        assertFalse(settings.stopAtEnabled)
        assertFalse(settings.coinAdsEnabled)
        assertFalse(settings.waveLearningEnabled)
        assertEquals(7, settings.maxTier)
    }

    @Test fun loadsHistoryFromBeforeAttemptTracking() {
        val entry = Json.decodeFromString(RunRecord.serializer(),
            """{"startedAt":1,"endedAt":2,"wave":35,"coins":100.0,"coinsPerMinute":20.0,
               "strategyId":"pdf","counted":true,"purchases":4,"endReason":"muerte"}""")
        assertNull(entry.purchaseAttempts)
        assertEquals(4, entry.purchases)
        assertEquals(35, entry.wave)
    }

    @Test fun loadsLearningFromBeforeGrowthStages() {
        val brain = Json.decodeFromString(BrainState.serializer(),
            """{"tiers":{"1":{"champion":{"id":"legacy","phases":[{"untilWave":100,"weights":{"SALUD":1.0}}]},"generation":4}}}""")
        assertTrue(brain.stages.isEmpty())
        assertEquals(4, brain.learner(1).generation)
        assertEquals("legacy", brain.learner(1).champion.id)
        assertEquals(1.0, brain.learner(1).champion.phases.first().weights[Upgrade.SALUD])
    }
}
