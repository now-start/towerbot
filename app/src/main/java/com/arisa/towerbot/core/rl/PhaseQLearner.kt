package com.arisa.towerbot.core.rl

import com.arisa.towerbot.core.Phase
import com.arisa.towerbot.core.RunRecord
import com.arisa.towerbot.core.Strategy
import com.arisa.towerbot.core.Upgrade
import com.arisa.towerbot.core.Upgrade.*
import com.arisa.towerbot.core.simulation.Episode
import com.arisa.towerbot.core.simulation.FarmSimulator
import kotlin.random.Random

/** Each phase has its own action set. Index zero always means keep the champion's weights. */
internal class PhaseQTable(actionCounts: List<Int>) {
    private val values = Array(actionCounts.size * 9) { DoubleArray(actionCounts[it / 9]) }

    fun greedy(state: Int): Int {
        val row = values[state]
        return row.indices.maxBy { row[it] }
    }

    fun update(state: Int, action: Int, reward: Double, next: Int?) {
        val row = values[state]
        val future = if (next == null) 0.0 else values[next].max()
        row[action] += 0.3 * (reward + 0.95 * future - row[action])
    }
}

/** A simulated policy proposes a challenger. Only actual runs may promote it. */
internal object PhaseQLearner {
    private val groups = listOf(
        setOf(BONUS_DINERO, DINERO_OLEADA, INTERES_OLEADA),
        setOf(MONEDAS_MUERTE, MONEDAS_OLEADA),
        setOf(SALUD, DEF_PCT, DEF_ABS, ESPINAS, ROBO_VIDA, REGEN),
        setOf(VEL_ATAQUE, KNOCKBACK_PROB, KNOCKBACK_FUERZA, ESFERAS, ESFERA_VEL, MULTI_PROB),
    )

    fun propose(
        champion: Strategy, available: Set<Upgrade>, history: List<RunRecord>,
        tier: Int, context: String, id: String,
    ): Strategy? {
        val sim = FarmSimulator.fit(history, tier, context, champion, available) ?: return null
        return propose(champion, available, sim, id)
    }

    private fun actions(phase: Phase, available: Set<Upgrade>): List<Phase> = buildList {
        add(phase)
        val active = phase.weights.filter { (key, weight) -> key in available && weight > 0 }.keys
        for (group in groups) {
            val boost = active.intersect(group)
            if (boost.isEmpty() || boost.size == active.size) continue
            val weights = phase.weights.mapValues { (k, w) -> if (k in boost) w * 1.2 else w }
            if (weights.values.all { it.isFinite() }) add(phase.copy(weights = weights))
        }
    }

    private fun bucket(value: Double) = when {
        value < 0.99 -> 0
        value > 1.01 -> 2
        else -> 1
    }

    private fun Episode.state() = index * 9 + bucket(safety) * 3 + bucket(economy)

    /** The simulator must be fitted to this same champion and set of eligible upgrades. */
    fun propose(champion: Strategy, available: Set<Upgrade>, sim: FarmSimulator, id: String): Strategy? {
        if (id.isBlank() || id == champion.id || champion.phases.size !in 1..8) return null
        if (champion.phases.any { p -> p.weights.values.any { !it.isFinite() || it < 0.0 } }) return null
        // A stale simulator with a different layout must never index this phase list.
        if (sim.evaluate(champion)?.conservativeGain != 0.0) return null
        val options = champion.phases.map { actions(it, available) }
        if (options.all { it.size == 1 }) return null
        val q = PhaseQTable(options.map { it.size })
        val random = Random(160)
        repeat(96) { episode ->
            val env = sim.episode(episode % 3)
            val epsilon = if (episode < 48) 0.65 else 0.2
            while (!env.done) {
                val state = env.state()
                val choices = options[env.index]
                val action = if (random.nextDouble() < epsilon) random.nextInt(choices.size) else q.greedy(state)
                val reward = env.step(choices[action])
                if (!reward.isFinite()) return null
                q.update(state, action, reward, if (env.done) null else env.state())
            }
        }
        // Freeze the central trajectory into ordinary phases. No online exploratory taps.
        val phases = champion.phases.toMutableList()
        val replay = sim.episode(1)
        while (!replay.done) {
            val i = replay.index
            phases[i] = options[i][q.greedy(replay.state())]
            if (!replay.step(phases[i]).isFinite()) return null
        }
        if (phases == champion.phases) return null
        val candidate = champion.copy(id = id, parentId = champion.id, phases = phases, note = "Q-learning")
        val gain = sim.evaluate(candidate)?.conservativeGain ?: return null
        return candidate.takeIf { gain.isFinite() && gain > 0.0 }
    }
}
