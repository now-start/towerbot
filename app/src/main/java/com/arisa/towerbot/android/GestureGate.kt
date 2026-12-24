package com.arisa.towerbot.android

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Serialize submission with UI stop requests. Each stroke owns a separate, one-shot callback. */
internal class GestureGate(private val ui: CoroutineDispatcher, private val now: () -> Long) {
    private class Submission(val until: Long) {
        // Independent of the cancelled engine. Late Android callbacks still release the stop UI.
        val finished = CompletableDeferred<Unit>()
    }

    private var last: Submission? = null // Accessed only on ui.

    suspend fun dispatch(durationMs: Long, send: ((Boolean) -> Unit) -> Boolean): Boolean = withContext(ui) {
        suspendCancellableCoroutine { continuation ->
            val submission = Submission(now() + durationMs.coerceIn(0L, 1_500L) + 500L)
            val pending = Pending(continuation, submission)
            continuation.invokeOnCancellation { pending.discard() }
            if (pending.submit(send)) last = submission
        }
    }

    /** Await the callback, bounding the wait if Android never responds. No artificial release touch. */
    suspend fun awaitGestureEnd() = withContext(ui) {
        val submission = last ?: return@withContext
        val remaining = (submission.until - now()).coerceIn(0L, 2_000L)
        if (remaining > 0L) withTimeoutOrNull(remaining) { submission.finished.await() }
        if (last === submission) last = null
    }

    // The callback retained by Android points only at this object. Cancellation drops
    // the engine continuation without issuing another gesture to interrupt the user.
    private class Pending(
        private var receiver: CancellableContinuation<Boolean>?,
        private val submission: Submission,
    ) {
        @Synchronized
        fun discard() {
            receiver = null
        }

        fun submit(send: ((Boolean) -> Unit) -> Boolean): Boolean {
            val accepted = synchronized(this) {
                val current = receiver ?: return false
                if (!current.isActive || current.context[Job]?.isActive == false) return false
                send(::complete)
            }
            if (!accepted) complete(false)
            return accepted
        }

        private fun complete(success: Boolean) {
            val current = synchronized(this) { receiver.also { receiver = null } }
            submission.finished.complete(Unit)
            current?.resume(success)
        }
    }
}
