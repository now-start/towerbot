package com.arisa.towerbot.android

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Commands arrive on the main thread. Keep ownership until both the engine's finally
 * and any already-submitted touch have finished. A second tap must never queue a restart.
 */
internal class BotSession(
    private val scope: CoroutineScope,
    private val main: CoroutineDispatcher,
    private val overlay: (Boolean) -> Unit,
    private val settleInput: suspend () -> Unit,
) {
    private var current: Job? = null
    private val active = MutableStateFlow(false)
    private val stopping = MutableStateFlow(false)
    val activeFlow: StateFlow<Boolean> = active
    val stoppingFlow: StateFlow<Boolean> = stopping

    fun start(block: suspend CoroutineScope.() -> Unit) {
        if (current != null || !scope.isActive) return
        val job = scope.launch(start = CoroutineStart.LAZY, block = block)
        current = job
        active.value = true
        overlay(true)
        job.invokeOnCompletion {
            scope.launch(main) {
                if (current !== job) return@launch
                stopping.value = true
                try {
                    settleInput()
                } finally {
                    current = null
                    active.value = false
                    stopping.value = false
                    overlay(false)
                }
            }
        }
        job.start()
    }

    fun stop() {
        val job = current ?: return
        if (stopping.value) return
        stopping.value = true
        job.cancel()
    }
}
