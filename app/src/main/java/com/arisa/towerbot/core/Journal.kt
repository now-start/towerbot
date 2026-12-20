package com.arisa.towerbot.core

/** Stable codes keep the existing list-of-strings storage readable across upgrades. */
internal enum class Journal(val count: Int) {
    WAIT(1), BEST(1), TRY(1), FALLBACK(2), UNLOCK(1), SLOTS(1), CARDS(1), RESET(0),
    PAIRS(0), MISSING(1), TRIAL(1), WIN(4), LOSS(4);

    fun line(vararg args: Any, time: String = ""): String {
        require(args.size == count)
        val mark = when (this) { WIN -> "✅"; LOSS -> "❌"; else -> time }
        return (listOf(mark, name) + args.map { it.toString().replace("|", " ") }).joinToString("|")
    }

    companion object {
        // Decode old decision lines at display time. Never rewrite stored history.
        private val timed = Regex("""(\d\d:\d\d) (.+)""")
        private val summary = """N\d+ (?:sin datos|\S+/min)(?: · N\d+ (?:sin datos|\S+/min))*"""
        private val decisions = listOf(
            Regex("""Aún no hay datos para comparar: sigo en el Nivel (\d+) hasta tenerlos""") to WAIT,
            Regex("""Nivel (\d+), el que más paga\. $summary""") to BEST,
            Regex("""Pruebo el Nivel (\d+): (?:aún no tiene datos suficientes|su último dato es de hace \d+ (?:min|h))\. Exploro el \d+ % del tiempo \(tope \d+ %\)\. $summary""") to TRY,
            Regex("""(?:Aún no tienes el Nivel|⚠ No llego al Nivel) (\d+): juego el (\d+)""") to FALLBACK,
            Regex("""🔓 Ya tienes el Nivel (\d+): lo añado a los niveles que elijo""") to UNLOCK,
            Regex("""🃏 Ahora tienes (\d+) espacios de cartas \(antes \d+\)""") to SLOTS,
            Regex("""⚠ No pude preparar las cartas: juego (\d+) min con el mazo puesto, sin aprender con ellas""") to CARDS,
        )

        fun decode(raw: String): Triple<String, Journal, List<String>>? {
            if (raw == "↺ Vuelvo al plan de los PDF en todos los niveles") return Triple("", RESET, emptyList())
            if (raw == "↺ Cambió el objetivo, los espacios de cartas o los anuncios: nuevos pares, conservo las compras aprendidas") {
                return Triple("", PAIRS, emptyList())
            }
            timed.matchEntire(raw)?.destructured?.let { (time, message) ->
                for ((pattern, event) in decisions) {
                    val match = pattern.matchEntire(message) ?: continue
                    return Triple(time, event, match.groupValues.drop(1))
                }
                return null
            }
            val parts = raw.split('|')
            val key = entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
            if (parts.size != key.count + 2) return null
            return Triple(parts.first(), key, parts.drop(2))
        }
    }
}
