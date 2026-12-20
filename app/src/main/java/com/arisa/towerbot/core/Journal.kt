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
        private val oldWait = Regex("""(\d\d:\d\d) Aún no hay datos para comparar: sigo en el Nivel (\d+) hasta tenerlos""")
        fun decode(raw: String): Triple<String, Journal, List<String>>? {
            oldWait.matchEntire(raw)?.destructured?.let { (time, tier) -> return Triple(time, WAIT, listOf(tier)) }
            val parts = raw.split('|')
            val key = entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
            if (parts.size != key.count + 2) return null
            return Triple(parts.first(), key, parts.drop(2))
        }
    }
}
