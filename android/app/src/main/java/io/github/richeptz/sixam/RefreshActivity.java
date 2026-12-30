package io.github.richeptz.sixam;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;

/**
 * รับการแตะปุ่มรีเฟรชบน widget เป็นหน้าโปร่งใสที่แตะทะลุได้และปิดเองเมื่อดึงข้อมูลเสร็จ
 * ต้องเป็น Activity เพราะ Android ตัดเน็ตของงานเบื้องหลังเมื่อเปิดโหมดประหยัดแบตหรือประหยัดข้อมูล
 */
public class RefreshActivity extends Activity {
    private static final long MAX_MS = 10_000;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        new Handler(Looper.getMainLooper()).postDelayed(this::close, MAX_MS);
        new Thread(() -> {
            Repo.refreshNow(getApplicationContext());
            runOnUiThread(this::close);
        }).start();
    }

    private void close() {
        if (isFinishing() || isDestroyed()) return;
        finishAndRemoveTask();
        overridePendingTransition(0, 0);
    }
}
