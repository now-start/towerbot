package com.arisa.towerbot.core

import com.arisa.towerbot.core.simulation.Forecast
import org.junit.Assert.*
import org.junit.Test

class RecoveryTargetTest {
    private val upgrades = listOf(Upgrade.DANO, Upgrade.SALUD, Upgrade.MULTI_OBJ, Upgrade.MAX_RECOVERY)
    private val policy = "true:true"
    private val plan = DefaultStrategy.create()
    private fun key(n: Int, cards: String? = "/2", settings: BotSettings = BotSettings()) =
        Farming.context(settings, upgrades.take(n).toSet(), cards) + ":game=30.0.2 (1330):data=0123456789abcdef"

    private fun measured(n: Int) = LearnerState(plan, populationContext = key(n), championScores = listOf(100.0))
    private fun snapshot(n: Int) = ContextSnapshot(key(n), policy, mapOf(1 to measured(n)), emptyMap(), emptyMap())
    private fun brain(state: LearnerState) = BrainState(learningContext = key(4), adPolicy = policy,
        tiers = mapOf(1 to state))

    @Test fun onlyCanonicalCycleKeysSupplyUpgradeNames() {
        assertEquals(upgrades.toSet(), Farming.upgradesIn(key(4)))
        assertEquals(emptySet<Upgrade>(), Farming.upgradesIn(key(0, cards = null)))
        val valid = key(2)
        val malformed = listOf(
            valid.replace("cycle2", "cycle1"), valid.replace("/2", "/+2"),
            valid.replace("DANO", "DANO,DANO"), valid.replace("DANO", "DANO_OTHER"),
            valid.replace("DANO,SALUD", "SALUD,DANO"), valid.replace("DANO", "DANO,"),
            valid.replaceFirst("true", "False"), valid.replace("2500", "2500.0"),
            valid.replace(":game=", ":unexpected="), valid + ":extra",
        )
        malformed.forEach { assertNull(it, Farming.upgradesIn(it)) }
    }

    @Test fun largestMeasuredStrictSupersetWinsAcrossCurrentAndArchive() {
        val archive = listOf(snapshot(4), snapshot(3))
        val first = BrainState(learningContext = key(2), adPolicy = policy,
            tiers = mapOf(1 to measured(2)), archive = archive)
        assertEquals(key(4), first.recoveryTarget(key(1), policy, 1))
        assertEquals(key(4), brain(measured(4)).copy(archive = listOf(snapshot(3))).recoveryTarget(key(2), policy, 1))
        assertNull(first.recoveryTarget(key(4), policy, 1))
        assertNull(first.recoveryTarget(key(1).replace("DANO", "DEF_ABS"), policy, 1))
        assertNull(first.recoveryTarget(key(1), policy, 2))
        assertNull(first.recoveryTarget(key(1), "false:false", 1))
        assertNull(first.recoveryTarget(key(1, cards = "/3"), policy, 1))
        assertNull(first.recoveryTarget(key(1, settings = BotSettings(maxBuysPerStep = 1)), policy, 1))
        assertNull(first.recoveryTarget(key(1).replace("1330", "1331"), policy, 1))
        assertNull(first.recoveryTarget(key(1).replace("abcdef", "abcdee"), policy, 1))
    }

    @Test fun acceptedChampionAndMeasuredPendingTrialRemainEligible() {
        val accepted = plan.copy(id = "promoted")
        val promoted = LearnerState(accepted, generation = 1, populationContext = key(4),
            evaluations = listOf(Evaluation(plan, 10.0), Evaluation(accepted, 15.0)))
        fun target(s: LearnerState) = brain(s).recoveryTarget(key(1), policy, 1)
        assertEquals(key(4), target(promoted))
        assertNull(target(promoted.copy(evaluations = listOf(Evaluation(plan, 10.0)))))
        assertNull(target(promoted.copy(populationContext = key(3))))
        assertNull(target(promoted.copy(evaluations = emptyList(), championScores = listOf(Double.NaN))))
        val forecast = Forecast(3, 100.0, 90.0, 105.0, 120.0, 0.01)
        val pending = LearnerState(plan, challenger = accepted, forecast = forecast, populationContext = key(4))
        assertEquals(key(4), target(pending))
        assertNull(target(pending.copy(forecast = forecast.copy(samples = 2))))
        assertNull(target(pending.copy(challenger = null)))
        assertNull(target(pending.copy(populationContext = key(3))))
    }
}
