package com.arisa.towerbot.android

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BotSessionTest {
    @Test fun rapidStartWhileSavingOrWaitingForAnOldTouchIsIgnored() = runTest {
        val events = mutableListOf<String>()
        val save = CompletableDeferred<Unit>()
        val touch = CompletableDeferred<Unit>()
        val session = BotSession(this, StandardTestDispatcher(testScheduler),
            { events += if (it) "busy" else "ready" }) { touch.await() }
        session.start {
            try {
                events += "run"
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { save.await(); events += "saved" }
            }
        }
        runCurrent()
        session.stop()
        session.start { fail("restarted during stop") }
        runCurrent()
        assertTrue(session.activeFlow.value && session.stoppingFlow.value)
        save.complete(Unit)
        runCurrent()
        session.stop()
        session.start { fail("restarted during gesture drain") }
        assertEquals(listOf("busy", "run", "saved"), events)
        touch.complete(Unit)
        runCurrent()
        assertFalse(session.activeFlow.value || session.stoppingFlow.value)
        assertEquals(listOf("busy", "run", "saved", "ready"), events)
        session.start { events += "explicit restart" }
        runCurrent()
        assertEquals(listOf("busy", "explicit restart", "ready"), events.takeLast(3))
    }

    @Test fun stopBeforeStartupCannotRunTheEngineOrQueueARestart() = runTest {
        val overlay = mutableListOf<Boolean>()
        val session = BotSession(this, StandardTestDispatcher(testScheduler), { overlay += it }) {}
        session.start { fail("initialization continued") }
        session.stop()
        session.stop()
        session.start { fail("restarted on double tap") }
        runCurrent()
        assertEquals(listOf(true, false), overlay)
        assertFalse(session.activeFlow.value)
        assertFalse(session.stoppingFlow.value)
    }
}
