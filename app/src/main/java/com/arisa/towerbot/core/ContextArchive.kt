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

internal fun BrainState.switchContext(context: String, policy: String, layout: CardLayout?): BrainState {
    if (learningContext == context && adPolicy == policy) return this
    val match = archive.lastOrNull { it.key == context && it.policy == policy }
    val keep = archive.filterNot { it === match || it.key == learningContext && it.policy == adPolicy }
    val updated = if (learningContext.startsWith("cycle") && tiers.isNotEmpty()) {
        (keep + ContextSnapshot(learningContext, adPolicy, tiers, stages, savedPlans)).takeLast(2)
    } else keep.takeLast(2)
    val common = copy(learningContext = context, adPolicy = policy, archive = updated)
    if (match != null) return common.copy(tiers = match.tiers, stages = match.stages, savedPlans = match.plans)
    fun cleared(s: LearnerState) = s.copy(
        champion = s.champion.copy(cards = layout?.fit(s.champion.cards)),
        challenger = if (learningContext.startsWith("cycle")) null else s.challenger,
        championScores = emptyList(), challengerScores = emptyList(), evaluations = emptyList(),
        populationContext = context, populationSize = 0, selectionMethod = "evolution", forecast = null,
    ).withLog(Journal.PAIRS.line())
    return common.copy(tiers = tiers.mapValues { cleared(it.value) }, savedPlans = savedPlans.mapValues { cleared(it.value) })
}
