package io.github.nowstart.towerbot.domain;

import java.util.UUID;
import java.util.function.Consumer;
import io.github.nowstart.towerbot.data.RecordRepository;
import io.github.nowstart.towerbot.ui.UiState;
import io.github.nowstart.towerbot.ui.UiState.Phase;

// All events, including repository replies, run on the UI thread.
public final class RecordEditor {
    private final RecordRepository repository;
    private UiState state = new UiState(Phase.LOADING, "");
    private Consumer<UiState> view;
    private String requestId;

    public RecordEditor(RecordRepository repository) {
        this.repository = repository;
    }

    public void observe(Consumer<UiState> view) {
        this.view = view;
        if (view != null) view.accept(state);
    }

    public UiState state() { return state; }

    private void show(UiState next) {
        state = next;
        if (view != null) view.accept(next);
    }

    private String latest = "";

    public String latest() { return latest; }

    public void load() {
        if (state.phase != Phase.LOADING && state.phase != Phase.READ_ERROR) return;
        UiState attempt = new UiState(Phase.LOADING, "");
        show(attempt);
        repository.load(value -> {
            if (state != attempt) return;
            if (value != null) latest = value;
            loaded(value != null);
        });
    }

    void loaded(boolean ok) {
        if (state.phase == Phase.LOADING || state.phase == Phase.READ_ERROR) {
            show(new UiState(ok ? Phase.READY : Phase.READ_ERROR, ""));
        }
    }

    public void edit(String draft) {
        if (!state.editable() || draft.equals(state.draft)) return;
        requestId = null;
        show(new UiState(Phase.READY, draft));
    }

    public void cancel() { edit(""); }

    public void save() {
        if (!state.canSave()) return;
        if (requestId == null) requestId = UUID.randomUUID().toString();
        UiState attempt = new UiState(Phase.SAVING, state.draft);
        show(attempt);
        repository.save(requestId, attempt.draft, ok -> {
            // A retry shares the key but has a distinct attempt.
            if (state != attempt) return;
            if (ok) {
                latest = attempt.draft;
                requestId = null;
            }
            show(new UiState(ok ? Phase.SAVED : Phase.SAVE_ERROR, ok ? "" : attempt.draft));
        });
    }
}
