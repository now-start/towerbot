package io.github.nowstart.towerbot.domain;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.function.Consumer;
import io.github.nowstart.towerbot.data.RecordRepository;
import io.github.nowstart.towerbot.ui.UiState.Phase;

public class RecordEditorTest implements RecordRepository {
    int writes;
    String key;
    Consumer<Boolean> reply;
    final RecordEditor editor = new RecordEditor(this);

    public void load(Consumer<String> done) {}

    public void save(String id, String text, Consumer<Boolean> done) {
        writes++;
        key = id;
        reply = done;
    }

    @Test public void gatesInputAndRejectsBlankOrCancelledDraft() {
        editor.edit("early");
        editor.save();
        editor.loaded(false);
        editor.save();
        assertEquals(Phase.READ_ERROR, editor.state().phase);
        editor.loaded(true);
        editor.edit("  ");
        editor.save();
        editor.edit("draft");
        editor.cancel();
        editor.save();
        assertEquals("", editor.state().draft);
        assertEquals(0, writes);
    }

    @Test public void doubleTapFailureRetryAndStaleCallback() {
        editor.loaded(true);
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

    @Test public void changedDraftGetsFreshId() {
        editor.loaded(true);
        editor.edit("a");
        editor.save();
        reply.accept(false);
        String first = key;
        editor.edit("b");
        editor.save();
        assertNotEquals(first, key);
    }
}
