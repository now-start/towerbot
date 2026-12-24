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

// Only retention priority uses a partial key. Restoration always requires full equality.
// Farming.context encodes ten fixed fields, a sorted upgrade list and an optional revision.
private data class DiscoveryKey(val settings: List<String>, val upgrades: Set<String>, val revision: String?)

private fun String.discoveryKey(): DiscoveryKey? {
    val fields = split(':', limit = 12)
    if (fields.size < 11 || fields.first() != "cycle2") return null
    return DiscoveryKey(fields.take(10), fields[10].split(',').filter { it.isNotEmpty() }.toSet(), fields.getOrNull(11))
}

/** Keep a more complete calibration dormant during partial rediscovery.
 * A foreign setting, revision, or legacy key still requires migration. */
internal fun BrainState.joinContext(context: String, policy: String, layout: CardLayout?): BrainState {
    val previous = learningContext.discoveryKey()
    val visible = context.discoveryKey()
    if (adPolicy == policy && previous != null && visible != null &&
        previous.settings == visible.settings && previous.revision == visible.revision &&
        previous.upgrades.containsAll(visible.upgrades)) return this
    return switchContext(context, policy, layout)
}

private fun List<ContextSnapshot>.boundedFor(context: String, policy: String): List<ContextSnapshot> {
    if (size <= 2) return this
    val target = context.discoveryKey() ?: return takeLast(2)
    // Reserve one slot for the most complete measured plan, one for the latest other context.
    // A pending trial alone is not evidence: every temporary scan can nominate one.
    val protected = asReversed().mapNotNull { snapshot ->
        if (snapshot.policy != policy) return@mapNotNull null
        val key = snapshot.key.discoveryKey() ?: return@mapNotNull null
        if (key.settings != target.settings || key.revision != target.revision ||
            !key.upgrades.containsAll(target.upgrades)) return@mapNotNull null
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
