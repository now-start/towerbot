package io.github.nowstart.towerbot;

import android.widget.EditText;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityTest {
    private void awaitEnabled(EditText body) throws Exception {
        for (int i = 0; i < 500 && !body.isEnabled(); i++) {
            Thread.sleep(10);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        }
        assertTrue(body.isEnabled());
    }

    @Test public void manualInputCancelAndSave() throws Exception {
        try (org.robolectric.android.controller.ActivityController<MainActivity> screen =
                Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = screen.get();
            EditText body = activity.findViewById(R.id.body);
            awaitEnabled(body);
            assertFalse(activity.findViewById(R.id.save).isEnabled());
            body.setText("discard");
            activity.findViewById(R.id.discard).performClick();
            assertEquals("", body.getText().toString());
            body.setText("example");
            activity.findViewById(R.id.save).performClick();
            awaitEnabled(body);
            TextView status = activity.findViewById(R.id.status);
            assertEquals(activity.getString(R.string.saved), status.getText().toString());
            body.setText("unsaved");
            for (int i = 0; i < 10; i++) {
                screen.recreate();
                EditText rotated = screen.get().findViewById(R.id.body);
                assertEquals("unsaved", rotated.getText().toString());
            }
            body = screen.get().findViewById(R.id.body);
            screen.get().findViewById(R.id.discard).performClick();
            assertEquals("", body.getText().toString());
        }
        try (org.robolectric.android.controller.ActivityController<MainActivity> again =
                Robolectric.buildActivity(MainActivity.class).setup()) {
            awaitEnabled(again.get().findViewById(R.id.body));
            TextView latest = again.get().findViewById(R.id.latest);
            assertEquals("example", latest.getText().toString());
        }
    }
}
