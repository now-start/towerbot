package io.github.nowstart.towerbot.ui;

public final class UiState {
    public enum Phase { LOADING, READY, SAVING, SAVED, READ_ERROR, SAVE_ERROR }

    public final Phase phase;
    public final String draft;

    public UiState(Phase phase, String draft) {
        this.phase = phase;
        this.draft = draft;
    }

    public boolean editable() {
        return phase == Phase.READY || phase == Phase.SAVED || phase == Phase.SAVE_ERROR;
    }

    public boolean canSave() {
        return editable() && !draft.trim().isEmpty() && draft.length() <= 500;
    }
}
