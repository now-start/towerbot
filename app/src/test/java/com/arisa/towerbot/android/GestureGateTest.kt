package com.arisa.towerbot.android

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GestureGateTest {
    @Test fun stoppedBeforeUiSubmissionNeverSendsEvenAfterRestart() = runTest {
        val gate = GestureGate(StandardTestDispatcher(testScheduler)) { testScheduler.currentTime }
        val sent = mutableListOf<String>()
        val old = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.dispatch(60) { sent += "old"; false }
        }
        old.cancel()
        launch { gate.dispatch(60) { sent += "new"; false } }
        runCurrent()
        assertEquals(listOf("new"), sent)
    }

    @Test fun stopDuringDragIgnoresLateCompletionAndNeverSendsHold() = runTest {
        val gate = GestureGate(StandardTestDispatcher(testScheduler)) { testScheduler.currentTime }
        var sent = 0
        lateinit var finish: (Boolean) -> Unit
        val drag = launch {
            if (gate.dispatch(60) { sent++; finish = it; true }) gate.dispatch(60) { sent++; false }
        }
        runCurrent()
        drag.cancel()
        finish(true)
        finish(false)
        runCurrent()
        assertTrue(drag.isCancelled)
        assertEquals(1, sent)
    }

    @Test fun completedMoveCannotResumeDragIfStopAlreadyQueued() = runTest {
        val gate = GestureGate(StandardTestDispatcher(testScheduler)) { testScheduler.currentTime }
        lateinit var finish: (Boolean) -> Unit
        var hold = false
        val drag = launch {
            if (gate.dispatch(60) { finish = it; true }) gate.dispatch(60) { hold = true; false }
        }
        runCurrent()
        finish(true)
        drag.cancel()
        runCurrent()
        assertFalse(hold)
    }

    @Test fun rejectionCancellationAndDuplicateCallbacksCannotReportFalseSuccess() = runTest {
        val gate = GestureGate(StandardTestDispatcher(testScheduler)) { testScheduler.currentTime }
        lateinit var late: (Boolean) -> Unit
        assertFalse(gate.dispatch(60) { late = it; false })
        late(true)
        assertFalse(gate.dispatch(60) { it(false); it(true); true })
        assertTrue(gate.dispatch(60) { it(true); it(false); true })
    }

    @Test fun lateCallbackReleasesStopWaitWithoutResumingCancelledMove() = runTest {
        val gate = GestureGate(StandardTestDispatcher(testScheduler)) { testScheduler.currentTime }
        lateinit var finish: (Boolean) -> Unit
        val move = launch { gate.dispatch(600) { finish = it; true } }
        runCurrent()
        move.cancel()
        launch { delay(120); finish(false) }
        gate.awaitGestureEnd()
        assertEquals(120L, testScheduler.currentTime)
        assertTrue(move.isCancelled)
    }

    @Test fun missingCallbackWaitsOnlyRemainingTimeAndRejectedSubmissionDoesNotExtendIt() = runTest {
        val gate = GestureGate(StandardTestDispatcher(testScheduler)) { testScheduler.currentTime }
        val move = launch { gate.dispatch(600) { true } }
        runCurrent()
        delay(400)
        move.cancel()
        assertFalse(gate.dispatch(600) { false })
        gate.awaitGestureEnd()
        assertEquals(1_100L, testScheduler.currentTime)
        gate.awaitGestureEnd()
        assertEquals(1_100L, testScheduler.currentTime)
    }
}
