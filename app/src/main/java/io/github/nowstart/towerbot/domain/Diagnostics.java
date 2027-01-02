package io.github.nowstart.towerbot.domain;

import java.util.function.Consumer;
import io.github.nowstart.towerbot.ui.UiState.Phase;

public final class Diagnostics {
    private final Consumer<String> sink;
    private long started;

    public Diagnostics(Consumer<String> sink) { this.sink = sink; }

    void transition(Phase phase) {
        if (phase == Phase.LOADING || phase == Phase.SAVING) {
            started = System.nanoTime();
            return;
        }
        if (phase == Phase.READY && started == 0) return;
        long ms = (System.nanoTime() - started) / 1_000_000;
        started = 0;
        String bucket = ms < 100 ? "fast" : ms < 1000 ? "medium" : "slow";
        try {
            sink.accept("schema_target=1 result=" + phase.name() + " duration=" + bucket);
        } catch (RuntimeException ignored) {
            // Diagnostics must never change storage or UI outcomes.
        }
    }
}
