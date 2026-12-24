package com.arisa.towerbot.core

import kotlin.math.pow

enum class TierMode(val label: String) {
    AUTO("Automático: juega el nivel que más paga según tus datos"),
    FIXED("Fijo: juega el nivel que tengas elegido"),
}

/**
 * Sigue el contador de monedas de arriba durante la partida, para saber cuántas entran
 * aunque el bot no haya visto empezar la partida.
 *
 * El lector a veces se equivoca, así que solo acepta lecturas creíbles: la primera la
 * confirma con la siguiente, y después el contador solo puede subir, y no de golpe. Si
 * pierde el hilo (por ejemplo, gastaste monedas a mano), guarda lo que llevaba y empieza
 * un tramo nuevo.
 */
class CoinTracker {
    private class Sample(val t: Long, val v: Double)

    private var candidate: Sample? = null
    private var first: Sample? = null
    private var last: Sample? = null
    private var rejects = 0
    private var bankedCoins = 0.0
    private var bankedMs = 0L

    fun add(t: Long, v: Double) {
        val l = last
        val f = first
        if (l == null || f == null) {
            val c = candidate
            if (c != null && v >= c.v && v <= c.v * 1.2 + 5_000) {
                first = c
                last = Sample(t, v)
            } else {
                candidate = Sample(t, v)
            }
            return
        }
        if (v >= l.v && v <= l.v * 1.3 + 20_000) {
            last = Sample(t, v)
            rejects = 0
        } else if (++rejects >= MAX_REJECTS) {
            bankedCoins += l.v - f.v
            bankedMs += l.t - f.t
            first = null
            last = null
            rejects = 0
            candidate = Sample(t, v)
        }
    }

    /** Monedas que vio entrar, o null si aún no tiene dos lecturas fiables. */
    fun gained(): Double? {
        val f = first
        val l = last
        return when {
            f != null && l != null -> bankedCoins + (l.v - f.v)
            bankedMs > 0 -> bankedCoins
            else -> null
        }
    }

    // A continuous, reasonably long HUD segment can veto an implausibly small total.
    // Never use the estimate as the result. Allow two display steps and 8% slack.
    internal fun minimumTotal(): Double? {
        val f = first ?: return null
        val l = last ?: return null
        if (bankedMs > 0 || l.t - f.t < 90_000L || f.v <= 0 || !l.v.isFinite()) return null
        return ((l.v - f.v - 2 * NumberParser.displayStep(l.v)) / 1.08).takeIf { it > 0 }
    }

    /** Minutos que abarcan esas monedas. */
    fun minutes(): Double? {
        val f = first
        val l = last
        return when {
            f != null && l != null -> (bankedMs + (l.t - f.t)) / 60_000.0
            bankedMs > 0 -> bankedMs / 60_000.0
            else -> null
        }
    }

    private companion object {
        const val MAX_REJECTS = 4
    }
}

/** Lo que dicen tus partidas de un nivel. [rate] pesa más lo reciente, porque tu cuenta mejora. */
data class TierStats(
    val tier: Int,
    val runs: Int,
    val minutes: Double,
    val coins: Double,
    val rate: Double?,
    val bestWave: Int?,
    val medianDeathWave: Int?,
    val lastPlayedAt: Long?,
) {
    val coinsPerHour: Double? get() = rate?.times(60.0)

    /** Hay datos suficientes para fiarse de [rate]. */
    val known get() = rate != null && (minutes >= TierPlanner.MIN_MINUTES || runs >= 3)
}

/** El nivel de la próxima partida y por qué. [explore]: se juega para aprender, no porque sea el mejor. */
data class TierChoice(val tier: Int, val explore: Boolean, val awaitingData: Boolean = false)

/**
 * Decide en qué nivel jugar con tus datos, sin IA.
 *
 * Juega el nivel que más monedas por minuto te ha dado últimamente. Pero dedica una parte
 * pequeña del tiempo ([exploreShare]) a los demás niveles: tu cuenta mejora cada día con el
 * Taller y el Laboratorio, y el nivel que hoy no compensa puede compensar mañana. Además,
 * así la estrategia de cada nivel también aprende.
 */
object TierPlanner {
    const val MIN_MINUTES = 15.0
    const val HALF_LIFE_HOURS = 48.0
    const val WINDOW_MS = 7 * 24 * 3_600_000L
    const val SHARE_WINDOW_MS = 24 * 3_600_000L

    private fun usable(r: RunRecord, now: Long) =
        r.counted && r.endReason == "muerte" && r.tier != null && r.tier > 0 &&
            r.gained != null && r.gained.isFinite() && r.gained > 0 &&
            r.minutes != null && r.minutes.isFinite() && r.minutes >= 0.5 &&
            r.endedAt in (now - WINDOW_MS)..now && r.startedAt < r.endedAt

    fun stats(runs: List<RunRecord>, tiers: IntRange, now: Long): List<TierStats> = tiers.map { t ->
        val data = runs.filter { it.tier == t && usable(it, now) }
        var wCoins = 0.0
        var wMinutes = 0.0
        data.forEach {
            val w = 0.5.pow((now - it.endedAt) / 3_600_000.0 / HALF_LIFE_HOURS)
            wCoins += w * it.gained!!
            wMinutes += w * it.minutes!!
        }
        val deaths = data.mapNotNull { it.wave }.sorted()
        TierStats(
            tier = t,
            runs = data.size,
            minutes = data.sumOf { it.minutes!! },
            coins = data.sumOf { it.gained!! },
            rate = if (wMinutes > 0) wCoins / wMinutes else null,
            bestWave = data.mapNotNull { it.wave }.maxOrNull(),
            medianDeathWave = deaths.getOrNull((deaths.size - 1) / 2),
            lastPlayedAt = data.maxOfOrNull { it.endedAt },
        )
    }

    /** Qué parte del tiempo de las últimas 24 h se ha ido en explorar. */
    fun exploreShare(runs: List<RunRecord>, now: Long): Double {
        val recent = runs.filter { it.endedAt >= now - SHARE_WINDOW_MS && usable(it, now) }
        val total = recent.sumOf { it.minutes ?: 0.0 }
        return if (total <= 0) 0.0 else recent.filter { it.explore }.sumOf { it.minutes ?: 0.0 } / total
    }

    fun choose(runs: List<RunRecord>, now: Long, maxTier: Int, exploreShare: Double, current: Int?): TierChoice {
        val all = stats(runs, 1..maxTier.coerceAtLeast(1), now)
        val best = all.filter { it.known }.maxByOrNull { it.rate!! }
        if (best == null) {
            val t = (current ?: 1).coerceIn(1, maxTier.coerceAtLeast(1))
            return TierChoice(t, explore = false, awaitingData = true)
        }
        val share = exploreShare(runs, now)
        // Revisit proven lower earners after a day, not repeatedly within the same session.
        val others = all.filter {
            it.tier != best.tier && (!it.known || it.lastPlayedAt?.let { last -> now - last >= SHARE_WINDOW_MS } == true)
        }
        if (others.isNotEmpty() && share < exploreShare) {
            // Primero lo que no se conoce; luego lo que hace más tiempo que no se prueba.
            val pick = others.minWith(compareBy<TierStats>({ it.known }, { it.lastPlayedAt ?: 0L }))
            return TierChoice(pick.tier, explore = true)
        }
        return TierChoice(best.tier, explore = false)
    }
}
