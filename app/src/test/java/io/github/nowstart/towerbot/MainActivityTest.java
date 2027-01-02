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
    @Test public void manualInputCancelAndSave() {
        try (org.robolectric.android.controller.ActivityController<MainActivity> screen =
                Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = screen.get();
            EditText body = activity.findViewById(R.id.body);
            assertFalse(activity.findViewById(R.id.save).isEnabled());
            body.setText("discard");
            activity.findViewById(R.id.discard).performClick();
            assertEquals("", body.getText().toString());
            body.setText("example");
            activity.findViewById(R.id.save).performClick();
            TextView status = activity.findViewById(R.id.status);
            assertEquals(activity.getString(R.string.saved), status.getText().toString());
            assertEquals("", body.getText().toString());
        }
    }
}
