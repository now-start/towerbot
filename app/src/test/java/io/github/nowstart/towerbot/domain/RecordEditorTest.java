package io.github.nowstart.towerbot.domain;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.function.Consumer;
import io.github.nowstart.towerbot.data.Page;
import io.github.nowstart.towerbot.data.RecordRepository;
import io.github.nowstart.towerbot.ui.UiState.Phase;

public class RecordEditorTest implements RecordRepository {
    int writes;
    String key;
    Consumer<Boolean> reply;
    boolean failRead;
    boolean failDiagnostics;
    final StringBuilder log = new StringBuilder();
    final RecordEditor editor = new RecordEditor(this, new Diagnostics(line -> {
        if (failDiagnostics) throw new IllegalStateException();
        log.append(line);
    }));

    public void load(long before, Consumer<Page> done) {
        done.accept(failRead ? null : Page.EMPTY);
    }

    public void save(String id, String text, Consumer<Boolean> done) {
        writes++;
        key = id;
        reply = done;
    }

    @Test public void gatesInputAndRejectsBlankOrCancelledDraft() {
        editor.edit("early");
        editor.save();
        failRead = true;
        editor.load();
        editor.save();
        assertEquals(Phase.READ_ERROR, editor.state().phase);
        failRead = false;
        editor.load();
        editor.edit("  ");
        editor.save();
        editor.edit("draft");
        editor.cancel();
        editor.save();
        assertEquals("", editor.state().draft);
        assertEquals(0, writes);
    }

    @Test public void doubleTapFailureRetryAndStaleCallback() {
        failRead = false;
        editor.load();
        editor.edit("draft");
        editor.save();
        editor.save();
        editor.cancel();
        assertEquals(1, writes);
        String first = key;
        Consumer<Boolean> stale = reply;
        stale.accept(false);
        assertEquals(Phase.SAVE_ERROR, editor.state().phase);
        assertEquals("draft", editor.state().draft);
        assertEquals(1, writes);
        editor.save();
        assertEquals(first, key);
        stale.accept(true);
        assertEquals(Phase.SAVING, editor.state().phase);
        reply.accept(true);
        assertEquals(Phase.SAVED, editor.state().phase);
        assertEquals("", editor.state().draft);
        assertEquals(2, writes);
    }

    @Test public void diagnosticsNeverExposePayloadAndCannotBreakRetry() {
        editor.load();
        editor.edit("synthetic-secret");
        editor.save();
        reply.accept(false);
        assertTrue(log.toString().contains("SAVE_ERROR"));
        assertFalse(log.toString().contains(key));
        assertFalse(log.toString().contains("synthetic-secret"));
        failDiagnostics = true;
        editor.save();
        reply.accept(true);
        assertEquals(Phase.SAVED, editor.state().phase);
    }

    @Test public void detachedViewAndFailedRefreshDoNotRepeatSave() {
        editor.load();
        editor.edit("draft");
        editor.save();
        editor.observe(null);
        failRead = true;
        reply.accept(true);
        assertEquals(Phase.READ_ERROR, editor.state().phase);
        assertEquals("", editor.state().draft);
        failRead = false;
        editor.load();
        editor.observe(state -> assertEquals(Phase.SAVED, state.phase));
        assertEquals(1, writes);
    }

    @Test public void changedDraftGetsFreshId() {
        failRead = false;
        editor.load();
        editor.edit("a");
        editor.save();
        reply.accept(false);
        String first = key;
        editor.edit("b");
        editor.save();
        assertNotEquals(first, key);
    }
}
