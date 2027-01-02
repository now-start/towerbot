package io.github.nowstart.towerbot;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import io.github.nowstart.towerbot.data.LocalRecords;
import io.github.nowstart.towerbot.domain.RecordEditor;
import io.github.nowstart.towerbot.ui.UiState;
import io.github.nowstart.towerbot.ui.UiState.Phase;

public final class MainActivity extends Activity {
    private RecordEditor editor;
    private EditText body;
    private Button save;

    @Override protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        if (BuildConfig.DEBUG && android.os.Build.VERSION.SDK_INT >= 28) {
            android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads().detectDiskWrites()
                    .penaltyListener(Runnable::run, violation ->
                            android.util.Log.e("RecordStatus", "UI_DISK")).build());
        }
        setContentView(R.layout.main);
        body = findViewById(R.id.body);
        save = findViewById(R.id.save);
        editor = (RecordEditor) getLastNonConfigurationInstance();
        if (editor == null) {
            editor = new RecordEditor(new LocalRecords(this),
                    new io.github.nowstart.towerbot.domain.Diagnostics(
                            line -> android.util.Log.i("RecordStatus", line)));
            editor.load();
        }
        body.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) { editor.edit(s.toString()); }
        });
        save.setOnClickListener(v -> {
            if (editor.state().phase == Phase.READ_ERROR) editor.load();
            else editor.save();
        });
        findViewById(R.id.discard).setOnClickListener(v -> editor.cancel());
        findViewById(R.id.older).setOnClickListener(v -> editor.browse(true));
        findViewById(R.id.first).setOnClickListener(v -> editor.browse(false));
        editor.observe(this::render);
    }

    private void render(UiState state) {
        if (!state.draft.contentEquals(body.getText())) body.setText(state.draft);
        body.setEnabled(state.editable());
        findViewById(R.id.discard).setEnabled(state.editable() && !state.draft.isEmpty());
        TextView latest = findViewById(R.id.latest);
        if (!editor.page().text.contentEquals(latest.getText())) latest.setText(editor.page().text);
        findViewById(R.id.older).setEnabled(state.editable() && editor.page().next != 0);
        findViewById(R.id.first).setEnabled(state.editable() && editor.browsing());
        save.setEnabled(state.canSave() || state.phase == Phase.READ_ERROR);
        save.setText(state.phase == Phase.SAVE_ERROR || state.phase == Phase.READ_ERROR ? R.string.retry : R.string.save);
        int label;
        switch (state.phase) {
            case LOADING: label = R.string.loading; break;
            case SAVING: label = R.string.saving; break;
            case SAVED: label = R.string.saved; break;
            case SAVE_ERROR: label = R.string.save_error; break;
            case READ_ERROR: label = R.string.read_error; break;
            default: label = R.string.ready;
        }
        ((TextView) findViewById(R.id.status)).setText(label);
    }

    @Override public Object onRetainNonConfigurationInstance() { return editor; }

    @Override protected void onDestroy() {
        editor.observe(null);
        super.onDestroy();
    }
}
