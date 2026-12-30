package io.github.richeptz.sixam;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

public class WidgetProvider extends AppWidgetProvider {
    static final String ACTION_REFRESH = "io.github.richeptz.sixam.REFRESH";
    static final String ACTION_TOGGLE = "io.github.richeptz.sixam.TOGGLE";

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        if (ACTION_REFRESH.equals(intent.getAction())) {
            inBackground(() -> {
                // แตะ widget นับเป็นงานเบื้องหลัง โหมดประหยัดแบตจึงอาจบล็อกเน็ต ให้ลองอีกครั้งผ่านงานด่วนที่ได้รับยกเว้น
                if (!Repo.refresh(app, () -> {})) RefreshJob.now(app);
            });
        } else if (ACTION_TOGGLE.equals(intent.getAction())) {
            Widget.setExpanded(app, !Widget.isExpanded(app));
            inBackground(() -> Widget.draw(app));
        } else {
            super.onReceive(context, intent);
        }
    }

    /** ระบบเรียกตอนวาง widget, เปิดเครื่อง หรืออัปเดตแอป (ไม่ได้เรียกตามเวลา ดู updatePeriodMillis) */
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        Context app = context.getApplicationContext();
        Widget.setExpanded(app, false);
        RefreshJob.schedule(app);
        inBackground(() -> Repo.refresh(app, () -> {}));
    }

    @Override
    public void onDisabled(Context context) {
        RefreshJob.cancel(context);
    }

    private void inBackground(Runnable work) {
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                work.run();
            } finally {
                pending.finish();
            }
        }).start();
    }
}
