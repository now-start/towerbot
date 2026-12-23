package com.arisa.towerbot.core

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Small Gaussian process on strategy features. No device access or persistent predictions. */
internal object BayesianRanker {
    data class Estimate(val mean: Double, val uncertainty: Double) {
        val priority get() = mean + 0.08 * uncertainty
    }

    // Hellinger embedding preserves relative weights, including very small allocations.
    private fun encode(plan: Strategy): DoubleArray? {
        if (plan.phases.size !in 1..16) return null
        val stride = Upgrade.entries.size + 1
        val x = DoubleArray(plan.phases.size * stride)
        for ((i, phase) in plan.phases.withIndex()) {
            val total = phase.weights.values.sum()
            if (!total.isFinite() || total <= 0 || phase.weights.values.any { it < 0 }) return null
            for ((key, weight) in phase.weights) x[i * stride + key.ordinal] = sqrt(weight / total)
            x[(i + 1) * stride - 1] = ln(1.0 + phase.untilWave.coerceIn(0, 10000)) * 0.3
        }
        return x
    }

    private data class Point(val weights: DoubleArray, val cards: Set<String>) {
        fun kernel(other: Point): Double {
            if (weights.size != other.weights.size) return 0.0
            var d = if (cards == other.cards) 0.0 else 0.45
            for (i in weights.indices) {
                val delta = weights[i] - other.weights[i]
                d += delta * delta
            }
            return exp(-3.0 * d)
        }
    }

    private fun point(s: Strategy) = encode(s)?.let { Point(it, s.cards.orEmpty().toSet()) }

    fun estimate(history: List<Evaluation>, candidates: List<Strategy>): Map<Strategy, Estimate> {
        val rows = history.takeLast(Population.HISTORY).mapNotNull { (strategy, score) ->
            if (!score.isFinite() || score <= 0) null else point(strategy)?.let { it to ln(score) }
        }
        if (rows.size < 2 || rows.all { it.first.kernel(rows.first().first) > 0.999999 }) return emptyMap()
        val n = rows.size
        val logs = rows.map { it.second }.sorted()
        val center = (logs[(n - 1) / 2] + logs[n / 2]) / 2
        val lower = Array(n) { DoubleArray(n) }
        // K + observation noise = L Lᵀ. Repeated observations remain well conditioned.
        for (i in rows.indices) for (j in 0..i) {
            var v = rows[i].first.kernel(rows[j].first)
            for (k in 0 until j) v -= lower[i][k] * lower[j][k]
            lower[i][j] = if (i == j) sqrt(v + 0.08) else v / lower[j][j]
        }
        fun solve(v: DoubleArray): DoubleArray {
            for (i in rows.indices) {
                for (j in 0 until i) v[i] -= lower[i][j] * v[j]
                v[i] /= lower[i][i]
            }
            return v
        }
        val y = solve(DoubleArray(n) { (rows[it].second - center).coerceIn(-0.7, 0.7) })
        return buildMap {
            for (plan in candidates) {
                val query = point(plan) ?: continue
                val k = solve(DoubleArray(n) { rows[it].first.kernel(query) })
                val mean = k.indices.sumOf { k[it] * y[it] }
                val uncertainty = sqrt((1.0 - k.sumOf { it * it }).coerceIn(0.0, 1.0))
                if (mean.isFinite() && uncertainty.isFinite()) put(plan, Estimate(mean, uncertainty))
            }
        }
    }
}
