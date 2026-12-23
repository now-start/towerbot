package com.arisa.towerbot.core.updates

import kotlinx.serialization.Serializable

@Serializable
enum class RevisionKind { GAME, KNOWLEDGE, UNRECOGNIZED }

@Serializable
data class RevisionEvent(
    val kind: RevisionKind,
    val at: Long,
    val previous: String,
    val current: String,
)

@Serializable
data class RevisionLedger(
    val game: String = "",
    val knowledge: String = "",
    val events: List<RevisionEvent> = emptyList(),
) {
    /** First observation is a baseline. Unavailable package data never erases previous evidence. */
    fun observe(gameVersion: String?, digest: String?, time: Long): RevisionLedger {
        val newGame = gameVersion?.takeIf(String::isNotBlank) ?: game
        val newKnowledge = digest?.takeIf(String::isNotBlank) ?: knowledge
        val changes = buildList {
            if (game.isNotEmpty() && newGame != game) add(RevisionEvent(RevisionKind.GAME, time, game, newGame))
            if (knowledge.isNotEmpty() && newKnowledge != knowledge) {
                add(RevisionEvent(RevisionKind.KNOWLEDGE, time, knowledge, newKnowledge))
            }
        }
        return copy(game = newGame, knowledge = newKnowledge, events = (events + changes).takeLast(64))
    }

    /** Only sanitized Korean text originating from upgrade list cells can enter the ledger. */
    fun unknown(tab: String, token: String, known: Set<String>, time: Long): RevisionLedger {
        if (tab !in setOf("ATTACK", "DEFENSE", "UTILITY") || token.length !in 2..24 ||
            token.any { it !in '가'..'힣' } || token in known) return this
        val label = "$tab/$token"
        if (events.asReversed().takeWhile { it.kind == RevisionKind.UNRECOGNIZED }.any { it.current == label }) return this
        return copy(events = (events + RevisionEvent(RevisionKind.UNRECOGNIZED, time, "", label)).takeLast(64))
    }
}
