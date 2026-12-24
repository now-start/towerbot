package com.arisa.towerbot.core.growth

import com.arisa.towerbot.core.*

import kotlin.math.sqrt

internal class HealthGuard {
    private var last: Double? = null
    var urgent = false
        private set

    fun update(ratio: Double?): Boolean {
        if (ratio == null || ratio !in 0.0..1.0) return urgent
        val hit = (last ?: ratio) - ratio >= 0.25
        last = ratio
        urgent = ratio <= 0.55 || hit || (urgent && ratio < 0.85)
        return urgent
    }
}

/** Ignore stray currency symbols interpreted as digits, and reject decreasing single-run prices. */
internal class PriceBook {
    private val prices = mutableMapOf<Upgrade, Double>()
    private val amount = Regex("""\d[\d.,]*[KMBTqQsSOND]?$""")

    fun observe(upgrade: Upgrade, raw: String?): Double? {
        val token = amount.find(raw?.trim().orEmpty())?.value ?: return null
        val next = NumberParser.parse(token)?.takeIf { it >= 1 && it.isFinite() } ?: return null
        val previous = prices[upgrade]
        if (previous != null && (next < previous || next > previous * 5)) return null
        prices[upgrade] = next
        return next
    }

    fun adjust(weights: Map<Upgrade, Double>): Map<Upgrade, Double> {
        val known = weights.keys.mapNotNull { prices[it] }.sorted()
        if (known.size < 2) return weights
        val mid = known.size / 2
        val reference = if (known.size % 2 == 0) sqrt(known[mid - 1] * known[mid]) else known[mid]
        return weights.mapValues { (u, weight) ->
            val cost = prices[u] ?: reference
            weight * sqrt(reference / cost).coerceIn(0.5, 2.0)
        }
    }
}

/** State belongs to one battle. This decision layer has no device, clock, OCR or Android dependency. */
internal class PurchasePlanner(private val strategy: Strategy, private val stage: GrowthStage?) {
    private val prices = PriceBook()
    private val health = HealthGuard()
    private val bought = mutableMapOf<Upgrade, Int>()
    val totalBought = mutableMapOf<Upgrade, Int>()
    var emergencyCount = 0
        private set
    var lastHealthRatio: Double? = null
        private set
    private val urgentBuys = mutableMapOf<Upgrade, Int>()
    val urgent get() = health.urgent
    var phaseIndex = -1
        private set

    fun updateHealth(ratio: Double?): Boolean {
        if (stage == null) return false
        if (ratio != null && ratio in 0.0..1.0) lastHealthRatio = ratio
        val previous = urgent
        if (health.update(ratio) == previous) return false
        if (urgent) emergencyCount++
        urgentBuys.clear()
        return true
    }

    var differsFromControl = false
        private set

    fun choose(wave: Int, ready: Set<Upgrade>, control: Strategy? = null): Upgrade? {
        val index = strategy.phaseIndexFor(wave)
        if (phaseIndex != index) {
            phaseIndex = index
            bought.clear()
        }
        fun decision(targets: Map<Upgrade, Double>): Upgrade? {
            val weights = if (stage == null) targets else prices.adjust(
                GrowthProfiles.adapt(targets, ready, wave, stage, urgent, lastHealthRatio)
            )
            return Allocator.choose(weights, if (urgent) urgentBuys else bought, ready)
        }
        val choice = decision(if (urgent && stage != null) GrowthProfiles.emergency(stage) else strategy.phases[index].weights)
        // A one-step counterfactual with identical cash constraints and purchase history.
        // Count only differences in confirmed purchases, never emergency overrides.
        differsFromControl = !urgent && choice != null && control != null &&
            choice != decision(control.phases[control.phaseIndexFor(wave)].weights)
        return choice
    }

    /** Same phase and purchase history, with hypothetical availability; never issues a tap. */
    fun preview(wave: Int, ready: Set<Upgrade>): Upgrade? {
        val before = differsFromControl
        check(phaseIndex == strategy.phaseIndexFor(wave))
        return choose(wave, ready).also { differsFromControl = before }
    }

    fun observePrice(choice: Upgrade, raw: String?) = prices.observe(choice, raw)

    fun purchased(choice: Upgrade) {
        totalBought[choice] = totalBought.getOrDefault(choice, 0) + 1
        bought[choice] = bought.getOrDefault(choice, 0) + 1
        if (urgent) urgentBuys[choice] = urgentBuys.getOrDefault(choice, 0) + 1
    }
}
