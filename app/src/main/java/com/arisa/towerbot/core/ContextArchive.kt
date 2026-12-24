package com.arisa.towerbot.core

import com.arisa.towerbot.core.growth.GrowthStage
import kotlinx.serialization.Serializable

/** The slots discovered during a session vanish at restart. Keep scores, never touch coordinates. */
@Serializable
data class ContextSnapshot(
    val key: String,
    val policy: String,
    val tiers: Map<Int, LearnerState>,
    val stages: Map<Int, GrowthStage>,
    val plans: Map<String, LearnerState>,
)

private fun LearnerState.hasEvidence() =
    championScores.isNotEmpty() || challengerScores.isNotEmpty() || evaluations.isNotEmpty()

private fun LearnerState.measuredChampion(key: String): Boolean {
    if (populationContext != key) return false
    fun measured(score: Double) = score.isFinite() && score > 0.0
    return championScores.any(::measured) || (challenger != null &&
        (challengerScores.any(::measured) || (forecast?.samples ?: 0) >= 3)) ||
        evaluations.any { it.strategy == champion && measured(it.score) }
}

/** Pick a provisional plan, never authorize a purchase or merge scores across keys.
 * Prefer the active plan and then more recent snapshots if equal in size. */
internal fun BrainState.recoveryTarget(context: String, policy: String, tier: Int): String? {
    if (tier <= 0) return null
    val visible = Farming.discoveryKey(context) ?: return null
    val current = ContextSnapshot(learningContext, adPolicy, tiers, stages, savedPlans)
    return (archive + current).asReversed().mapNotNull { snapshot ->
        if (snapshot.policy != policy || snapshot.tiers[tier]?.measuredChampion(snapshot.key) != true)
            return@mapNotNull null
        val candidate = Farming.discoveryKey(snapshot.key) ?: return@mapNotNull null
        if (!candidate.covers(visible) || candidate.upgrades.size <= visible.upgrades.size)
            return@mapNotNull null
        snapshot.key to candidate.upgrades.size
    }.maxByOrNull { it.second }?.first
}

/** Keep a more complete calibration dormant during partial rediscovery.
 * A foreign setting, revision, or legacy key still requires migration. */
internal fun BrainState.joinContext(context: String, policy: String, layout: CardLayout?): BrainState {
    val previous = Farming.discoveryKey(learningContext)
    val visible = Farming.discoveryKey(context)
    if (adPolicy == policy && previous != null && visible != null &&
        previous.covers(visible)) return this
    return switchContext(context, policy, layout)
}

private fun List<ContextSnapshot>.boundedFor(context: String, policy: String): List<ContextSnapshot> {
    if (size <= 2) return this
    val target = Farming.discoveryKey(context) ?: return takeLast(2)
    // Reserve one slot for the most complete measured plan, one for the latest other context.
    // A pending trial alone is not evidence: every temporary scan can nominate one.
    val protected = asReversed().mapNotNull { snapshot ->
        if (snapshot.policy != policy) return@mapNotNull null
        val key = Farming.discoveryKey(snapshot.key) ?: return@mapNotNull null
        if (!key.covers(target)) return@mapNotNull null
        val measured = (snapshot.tiers.values + snapshot.plans.values).any {
            it.populationContext == snapshot.key && (it.hasEvidence() || (it.forecast?.samples ?: 0) >= 3)
        }
        if (measured) snapshot to key.upgrades.size else null
    }.maxByOrNull { it.second }?.first ?: return takeLast(2)
    val recent = last { it !== protected }
    return filter { it === protected || it === recent }.takeLast(2)
}

internal fun BrainState.switchContext(context: String, policy: String, layout: CardLayout?): BrainState {
    if (learningContext == context && adPolicy == policy) return this
    val match = archive.lastOrNull { it.key == context && it.policy == policy }
    val keep = archive.filterNot {
        (it.key == context && it.policy == policy) || (it.key == learningContext && it.policy == adPolicy)
    }
    val history = if (learningContext.startsWith("cycle") && (tiers.isNotEmpty() || savedPlans.isNotEmpty())) {
        keep + ContextSnapshot(learningContext, adPolicy, tiers, stages, savedPlans)
    } else keep
    val common = copy(learningContext = context, adPolicy = policy, archive = history.boundedFor(context, policy))
    if (match != null) return common.copy(tiers = match.tiers, stages = match.stages, savedPlans = match.plans)
    fun cleared(s: LearnerState): LearnerState {
        val next = s.copy(
            champion = s.champion.copy(cards = layout?.fit(s.champion.cards)),
            challenger = if (learningContext.startsWith("cycle")) null else s.challenger,
            championScores = emptyList(), challengerScores = emptyList(), evaluations = emptyList(),
            populationContext = context, populationSize = 0, selectionMethod = "evolution", forecast = null,
        )
        val reset = Journal.PAIRS.line()
        return if (s.hasEvidence() && s.log.lastOrNull() != reset) next.withLog(reset) else next
    }
    return common.copy(tiers = tiers.mapValues { cleared(it.value) }, savedPlans = savedPlans.mapValues { cleared(it.value) })
}
