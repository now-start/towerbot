package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthStage
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ContextArchiveTest {
    private val plan = DefaultStrategy.create()
    private val state = LearnerState(plan, plan.copy(id = "candidate"), listOf(100.0),
        populationContext = "cycle:expanded", evaluations = listOf(Evaluation(plan, 123.0)))
    private val start = BrainState(tiers = mapOf(2 to state), learningContext = state.populationContext)

    @Test fun rediscoveryRestoresOnlyExactScoresEvenAfterRestart() {
        val base = start.switchContext("cycle:base", start.adPolicy, null)
        assertTrue(base.learner(2).evaluations.isEmpty())
        assertNull(base.learner(2).challenger)
        val raw = Json.encodeToString(BrainState.serializer(), base)
        val restored = Json.decodeFromString(BrainState.serializer(), raw)
        assertEquals(state, restored.switchContext(start.learningContext, start.adPolicy, null).learner(2))
        assertNull(restored.switchContext(start.learningContext, "other", null).learner(2).challenger)
        assertNull(restored.switchContext("cycle:new-revision", start.adPolicy, null).learner(2).challenger)
    }
    @Test fun historyIsBoundedAndResetClearsArchive() {
        var brain = start
        repeat(6) { brain = brain.switchContext("cycle:$it", start.adPolicy, null) }
        assertEquals(2, brain.archive.size)
        assertNull(brain.switchContext(start.learningContext, start.adPolicy, null).learner(2).challenger)
        assertTrue(BrainState().archive.isEmpty())
    }

    private val slots = listOf(Upgrade.DANO, Upgrade.MULTI_OBJ, Upgrade.LAND_MINE_RADIUS, Upgrade.MAX_RECOVERY)
    private fun key(count: Int) = Farming.context(BotSettings(), slots.take(count).toSet(), null) + ":game=test:data=1"

    @Test fun fullMeasuredPlanSurvivesThreePartialScansAndReload() {
        val full = key(4)
        val original = state.copy(populationContext = full, challengerScores = listOf(110.0))
        var brain = start.copy(learningContext = full, tiers = mapOf(2 to original))
        for (n in 1..3) {
            brain = brain.switchContext(key(n), start.adPolicy, null)
            assertTrue(brain.learner(2).championScores.isEmpty())
            assertNull(brain.learner(2).challenger)
            // Incomplete scan states can have a pending trial, or even a control score.
            brain = brain.with(2, brain.learner(2).copy(challenger = plan.copy(id = "scan$n"),
                championScores = listOf(42.0)))
            assertTrue(brain.archive.size <= 2)
            brain = Json.decodeFromString(BrainState.serializer(), Json.encodeToString(BrainState.serializer(), brain))
        }
        assertEquals(original, brain.switchContext(full, start.adPolicy, null).learner(2))
        assertTrue(brain.switchContext(full, "other", null).learner(2).championScores.isEmpty())
        assertTrue(brain.switchContext(full + "new", start.adPolicy, null).learner(2).evaluations.isEmpty())
    }

    @Test fun suspendedStageKeepsCandidateAndScoresOnlyForItsOwnTierAndContext() {
        val full = key(4)
        val original = state.copy(populationContext = full)
        var brain = start.copy(learningContext = full, tiers = mapOf(2 to original),
            stages = mapOf(2 to GrowthStage.STARTER))
        brain = brain.forStage(2, GrowthStage.BLENDER)
        assertTrue(brain.learner(2).championScores.isEmpty())
        assertNull(brain.forStage(1, GrowthStage.STARTER).learner(1).challenger)
        for (n in 1..3) brain = brain.switchContext(key(n), start.adPolicy, null)
        val different = brain.forStage(2, GrowthStage.STARTER).learner(2)
        assertTrue(different.championScores.isEmpty())
        assertNull(different.challenger)
        val exact = brain.switchContext(full, start.adPolicy, null).forStage(2, GrowthStage.STARTER)
        assertEquals(original, exact.learner(2))
    }

    @Test fun noResetNoticeForAnUnscoredTrialOrRepeatedRediscovery() {
        var brain = start.switchContext(key(1), start.adPolicy, null)
        val line = Journal.PAIRS.line()
        assertEquals(listOf(line), brain.learner(2).log)
        for (n in 2..4) {
            brain = brain.with(2, brain.learner(2).copy(challenger = plan.copy(id = "pending")))
                .switchContext(key(n), start.adPolicy, null)
            assertEquals(listOf(line), brain.learner(2).log)
            assertSame(brain, brain.switchContext(key(n), start.adPolicy, null))
        }
    }
}
