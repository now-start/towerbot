package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthStage
import com.arisa.towerbot.core.simulation.Forecast
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CoinCorrectionTest {
    private val minutes = 24.07251667
    private val context = "cycle2:example"
    private val original = 529590.0
    private val corrected = 629590.0
    private val before = original / minutes * 60
    private val after = corrected / minutes * 60
    private val run = RunRecord(10L, 1_434_361L, 142, original, original / minutes, "blender", true,
        54, "muerte", tier = 2, startWave = 1, gained = original, minutes = minutes, preparationMs = 10_000,
        farmingContext = context, learningMetric = "CPH")
    private val control = DefaultStrategy.create().copy(id = "blender")
    private val candidate = control.copy(id = "trial")
    private val active = LearnerState(control, candidate, listOf(before), populationContext = context,
        generation = 3, evaluations = listOf(Evaluation(control, before)),
        forecast = Forecast(3, 11.0, 10.0, 12.0, 13.0, 0.1))
    private val brain = BrainState(tiers = mapOf(2 to active), stages = mapOf(2 to GrowthStage.BLENDER),
        learningContext = context)
    private fun change(row: RunRecord = run, source: BrainState = brain) =
        requireNotNull(CoinCorrection.apply(listOf(row), source, row.startedAt, corrected))

    @Test fun confirmedInputMustBeOnePositiveNumber() {
        for (raw in listOf("629590", " 629.59 K ", "629,59K")) {
            assertEquals(629590.0, CoinCorrection.parseInput(raw)!!, 0.0)
        }
        for (raw in listOf("0", "-42", "1e3", "1K 2M", "150 629.59K", "640.47K/h", "1.2.3",
            "1".repeat(65))) assertNull(CoinCorrection.parseInput(raw))
    }

    @Test fun replaceRepeatedlyAndUndoAfterSerialization() {
        val first = change()
        val revised = first.runs.single()
        assertEquals(run.copy(originalCoins = original, coins = corrected, gained = corrected,
            coinsPerMinute = corrected / minutes), revised)
        assertEquals(active.copy(championScores = listOf(after)), first.brain.learner(2))
        val again = requireNotNull(CoinCorrection.apply(first.runs, first.brain, 10L, 600000.0))
        val stored = Json.encodeToString(RunRecord.serializer(), again.runs.single())
        val reloaded = Json.decodeFromString(RunRecord.serializer(), stored)
        assertEquals(original, reloaded.originalCoins)
        val undo = requireNotNull(CoinCorrection.apply(listOf(reloaded), again.brain, 10L, original))
        assertEquals(run.copy(originalCoins = original), undo.runs.single())
        assertEquals(brain, undo.brain)
        val legacy = Json.encodeToString(RunRecord.serializer(), run)
        assertFalse(legacy.contains("originalCoins"))
        assertNull(Json.decodeFromString(RunRecord.serializer(), legacy).originalCoins)
    }

    @Test fun rejectsInvalidInputsAndDuplicateIdentifiers() {
        for (value in listOf(-1.0, 0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE, original)) {
            assertNull(CoinCorrection.apply(listOf(run), brain, 10L, value))
        }
        assertNull(CoinCorrection.apply(listOf(run), brain, 11L, corrected))
        assertNull(CoinCorrection.apply(listOf(run, run.copy(tier = 3)), brain, 10L, corrected))
        for (invalid in listOf(run.copy(counted = false), run.copy(endReason = "stop"), run.copy(startWave = 3),
            run.copy(minutes = null), run.copy(learningMetric = "oleadas"), run.copy(coins = null),
            run.copy(tier = null), run.copy(gained = 99.0), run.copy(farmingContext = null),
            run.copy(endedAt = run.startedAt), run.copy(preparationMs = null))) {
            assertNull(CoinCorrection.apply(listOf(invalid), brain, 10L, corrected))
        }
    }

    @Test fun archivedTrialChangesOnlyExactTierPlanAndRole() {
        val pending = active.copy(challengerScores = listOf(before))
        val saved = ContextSnapshot(context, brain.adPolicy, mapOf(1 to pending), emptyMap(),
            mapOf("2:BLENDER" to pending, "22:BLENDER" to pending))
        val other = brain.copy(learningContext = "other", archive = listOf(saved))
        val row = run.copy(strategyTrial = true, strategyId = "trial", controlId = "blender")
        val result = change(row, other)
        val expected = saved.copy(plans = saved.plans +
            ("2:BLENDER" to pending.copy(challengerScores = listOf(after))))
        assertEquals(other.copy(archive = listOf(expected)), result.brain)
        assertSame(other, change(row.copy(controlId = "another"), other).brain)
        assertSame(other, change(row.copy(strategyTrial = false), other).brain)
    }

    @Test fun actualTierTwoCorrectionRemovesFalseLossWithoutPromoting() {
        val baseline = 1667000.2450653457
        val state = active.copy(championScores = listOf(baseline, 1400000.0),
            challengerScores = listOf(before), selectionMethod = "SIM + Q-learning")
        val trial = run.copy(strategyTrial = true, strategyId = "trial", controlId = "blender")
        val nextControl = run.copy(startedAt = 11L, coins = 560000.0)
        val runs = listOf(trial, nextControl)
        assertFalse(TrialBudget.allow(runs, 2, false, state))
        val changed = requireNotNull(CoinCorrection.apply(runs, brain.with(2, state), 10L, corrected))
        val afterState = changed.brain.learner(2)
        assertEquals(state.copy(challengerScores = listOf(after)), afterState)
        assertTrue(TrialBudget.allow(changed.runs, 2, false, afterState))
    }

    @Test fun ambiguousPendingScoresAndFinishedDuelsOnlyChangeHistory() {
        val saved = ContextSnapshot(context, brain.adPolicy, brain.tiers, brain.stages, emptyMap())
        for (source in listOf(brain.copy(archive = listOf(saved)),
            brain.copy(savedPlans = mapOf("2:STARTER" to active)),
            brain.with(2, active.copy(championScores = listOf(before, before))),
            brain.with(2, active.copy(populationContext = "other")),
            brain.with(2, active.copy(championScores = listOf(before + 0.00001))),
            brain.with(2, active.copy(challenger = null)))) {
            val result = change(source = source)
            assertSame(source, result.brain)
            assertEquals(corrected, result.runs.single().coins)
        }
        assertSame(brain, change(run.copy(explore = true)).brain)
        val twin = run.copy(startedAt = 11L)
        val result = requireNotNull(CoinCorrection.apply(listOf(run, twin), brain, 10L, corrected))
        assertSame(brain, result.brain)
        assertEquals(twin, result.runs.last())
    }
}
