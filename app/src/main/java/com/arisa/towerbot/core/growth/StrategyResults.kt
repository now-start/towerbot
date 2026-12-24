package com.arisa.towerbot.core.growth

import com.arisa.towerbot.core.*

object StrategyResults {
    data class Result(val tier: Int, val strategy: String, val runs: Int, val rate: Double?, val best: Int?)
    fun summarize(runs: List<RunRecord>) = runs.filter { it.tier != null && it.completedByBot }
        .groupBy { it.tier!! to it.strategyId }.map { (key, group) ->
            val measured = group.filter {
                if (it.learningMetric == "CPH") it.hasCoinMeasurement
                else it.minutes != null && it.minutes > 0 && it.gained != null
            }
            val time = measured.sumOf { it.minutes!! }
            Result(key.first, key.second, group.size, if (time > 0) measured.sumOf { it.gained!! } / time else null,
                group.mapNotNull { it.wave }.maxOrNull())
        }.sortedWith(compareBy<Result> { it.tier }.thenByDescending { it.rate })
}
