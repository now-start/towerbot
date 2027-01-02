package io.github.nowstart.towerbot;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public final class MainActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView welcome = new TextView(this);
        welcome.setGravity(Gravity.CENTER);
        welcome.setTextSize(18);
        welcome.setText(getString(R.string.welcome, BuildConfig.VERSION_NAME, getPackageName()));
        setContentView(welcome);
    }
}
