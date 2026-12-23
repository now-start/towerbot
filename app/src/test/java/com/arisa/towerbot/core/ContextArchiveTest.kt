package com.arisa.towerbot.core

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
}
