package com.arisa.towerbot.core.updates

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RevisionLedgerTest {
    @Test fun baselineAndUnavailableReadAreNotUpdates() {
        val first = RevisionLedger().observe("29 (10)", "abc", 1)
        assertTrue(first.events.isEmpty())
        assertEquals(first, first.observe(null, null, 2))
        assertEquals(first, first.observe("29 (10)", "abc", 3))
        val changed = first.observe("29 (11)", "def", 4)
        assertEquals(listOf(RevisionKind.GAME, RevisionKind.KNOWLEDGE), changed.events.map { it.kind })
        assertEquals("29 (10)", changed.events.first().previous)
        val codec = RevisionLedger.serializer()
        assertEquals(changed, Json.decodeFromString(codec, Json.encodeToString(codec, changed)))
    }

    @Test fun sanitizeDeduplicateAndBoundHistory() {
        val known = setOf("체력")
        val base = RevisionLedger().observe("one", "a", 1)
        for (v in listOf("체력", "지뢰123", "https://", "가".repeat(25))) {
            assertEquals(base, base.unknown("ATTACK", v, known, 2))
        }
        assertEquals(base, base.unknown("SHOP", "아이템", known, 2))
        var state = base.unknown("DEFENSE", "신규항목", known, 3)
        assertEquals(state, state.unknown("DEFENSE", "신규항목", known, 4))
        state = state.observe("two", null, 5).unknown("DEFENSE", "신규항목", known, 6)
        assertEquals(3, state.events.size)
        repeat(90) { state = state.observe("v$it", null, it.toLong()) }
        assertEquals(64, state.events.size)
        assertEquals("v89", state.events.last().current)
    }
}
