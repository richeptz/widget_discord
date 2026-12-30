package io.github.richeptz.sixam;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

public class WidgetProvider extends AppWidgetProvider {
    static final String ACTION_REFRESH = "io.github.richeptz.sixam.REFRESH";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_REFRESH.equals(intent.getAction())) runRefresh(context);
        else super.onReceive(context, intent);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        RefreshJob.schedule(context);
        runRefresh(context);
    }

    @Override
    public void onDisabled(Context context) {
        RefreshJob.cancel(context);
    }

    private void runRefresh(Context context) {
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                Widget.refresh(app);
            } finally {
                pending.finish();
            }
        }).start();
    }
}
