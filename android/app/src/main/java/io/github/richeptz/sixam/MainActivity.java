package io.github.richeptz.sixam;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.widget.Toast;

/** หน้าเดียวของแอป: ปุ่มเพิ่ม widget ลงหน้าจอหลัก */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        findViewById(R.id.add).setOnClickListener(v -> {
            AppWidgetManager manager = AppWidgetManager.getInstance(this);
            boolean asked = manager.isRequestPinAppWidgetSupported()
                    && manager.requestPinAppWidget(new ComponentName(this, WidgetProvider.class), null, null);
            if (!asked) Toast.makeText(this, R.string.pin_unsupported, Toast.LENGTH_LONG).show();
        });
    }
}
