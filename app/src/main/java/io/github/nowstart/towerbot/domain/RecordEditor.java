package io.github.nowstart.towerbot.domain;

import java.util.UUID;
import io.github.nowstart.towerbot.data.Page;
import java.util.function.Consumer;
import io.github.nowstart.towerbot.data.RecordRepository;
import io.github.nowstart.towerbot.ui.UiState;
import io.github.nowstart.towerbot.ui.UiState.Phase;

// All events, including repository replies, run on the UI thread.
public final class RecordEditor {
    private final Diagnostics diagnostics;
    private final RecordRepository repository;
    private UiState state = new UiState(Phase.LOADING, "");
    private Consumer<UiState> view;
    private String requestId;

    public RecordEditor(RecordRepository repository, Diagnostics diagnostics) {
        this.diagnostics = diagnostics;
        this.repository = repository;
    }

    public void observe(Consumer<UiState> view) {
        this.view = view;
        if (view != null) view.accept(state);
    }

    public UiState state() { return state; }

    private void show(UiState next) {
        state = next;
        diagnostics.transition(next.phase);
        if (view != null) view.accept(next);
    }

    private Page page = Page.EMPTY;
    private long cursor;
    private Phase afterRead = Phase.READY;

    public Page page() { return page; }
    public boolean browsing() { return cursor != 0; }

    public void load() {
        if (state.phase == Phase.LOADING || state.phase == Phase.READ_ERROR) read();
    }

    public void browse(boolean older) {
        if (!state.editable() || (older && page.next == 0)) return;
        cursor = older ? page.next : 0;
        afterRead = state.phase == Phase.SAVE_ERROR ? Phase.SAVE_ERROR : Phase.READY;
        read();
    }

    private void read() {
        UiState attempt = new UiState(Phase.LOADING, state.draft);
        show(attempt);
        repository.load(cursor, value -> {
            if (state != attempt) return;
            if (value != null) page = value;
            show(new UiState(value == null ? Phase.READ_ERROR : afterRead, attempt.draft));
        });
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
                requestId = null;
                cursor = 0;
                afterRead = Phase.SAVED;
                show(new UiState(Phase.SAVED, ""));
                read();
            } else {
                show(new UiState(Phase.SAVE_ERROR, attempt.draft));
            }
        });
    }
}
