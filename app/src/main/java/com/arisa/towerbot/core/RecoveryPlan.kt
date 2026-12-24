package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthPolicy
import com.arisa.towerbot.core.growth.GrowthStage
import com.arisa.towerbot.core.growth.PurchasePlanner

/**
 * During cold discovery only weights are borrowed. The live calibration remains the
 * sole source of coordinates. A score needs an exact match and identical decisions
 * at every step before the missing slots were verified.
 */
internal class RecoveryPlan private constructor(
    val target: String,
    val expected: Set<Upgrade>,
    val learner: LearnerState,
    val stage: GrowthStage?,
    private val tier: Int,
    private val policy: String,
) {
    val champion get() = learner.champion
    var equivalent = true
        private set
    var resolved = false
        private set
    private var confirmed = false
    val eligible get() = confirmed && equivalent

    fun missing(visible: Set<Upgrade>) = expected - visible

    fun checkChoice(
        visible: Set<Upgrade>, planner: PurchasePlanner, wave: Int, ready: Set<Upgrade>, actual: Upgrade?,
    ) {
        if (resolved || !equivalent) return
        val absent = missing(visible)
        if (absent.isNotEmpty() && planner.preview(wave, ready + absent) != actual) equivalent = false
    }

    /** Never revive an old snapshot after reset, a stage change or a settings change. */
    fun observe(context: String, currentPolicy: String, brain: BrainState): BrainState? {
        if (resolved) return null
        val visible = Farming.discoveryKey(context)
        if (currentPolicy != policy || visible == null || Farming.discoveryKey(target)?.covers(visible) != true) {
            resolved = true
            return null
        }
        if (context != target) return null
        resolved = true
        val restored = brain.switchContext(target, policy, null)
        if (restored.tiers[tier] != learner || restored.stages[tier] != stage) return null
        confirmed = true
        return restored
    }

    companion object {
        fun find(brain: BrainState, context: String, policy: String, tier: Int, runs: List<RunRecord>): RecoveryPlan? {
            val target = brain.recoveryTarget(context, policy, tier) ?: return null
            val expected = Farming.upgradesIn(target) ?: return null
            val snapshot = brain.switchContext(target, policy, null)
            val learner = snapshot.tiers[tier] ?: return null
            if (!learner.champion.cards.isNullOrEmpty()) return null
            val stage = GrowthPolicy.default.select(tier, Farming.comparable(runs, target), expected)
            if (stage != snapshot.stages[tier]) return null
            return RecoveryPlan(target, expected, learner, stage, tier, policy)
        }
    }
}
