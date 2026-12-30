package io.github.richeptz.sixam;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.util.Log;

import org.json.JSONException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.locks.ReentrantLock;

/** ดึงและเก็บข้อมูลล่าสุด ใช้ร่วมกันทั้ง widget และหน้าแอป */
final class Repo {
    private static final String TAG = "6AM";
    private static final ReentrantLock FETCH = new ReentrantLock();
    private static final String OFFLINE = "เชื่อมต่อไม่ได้";
    private static final String DATA_SAVER = "โหมดประหยัดข้อมูลบล็อกอยู่";
    static volatile boolean loading;

    private Repo() {}

    static SharedPreferences store(Context context) {
        return context.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    static Guild load(Context context) {
        String json = store(context).getString("json", null);
        if (json == null) return null;
        try {
            return Guild.parse(json);
        } catch (JSONException e) {
            Log.w(TAG, "bad data", e);
            return null;
        }
    }

    /**
     * ดึงข้อมูลใหม่ ถ้ากำลังดึงอยู่แล้วจะไม่ดึงซ้อน
     * แสดงตัวเลขและรายชื่อทันทีที่ได้ แล้วค่อยโหลดรูปโปรไฟล์ตามหลัง (changed ถูกเรียกทุกครั้งที่มีอะไรใหม่ให้แสดง)
     *
     * @return false ถ้าต่อเน็ตไม่ได้
     */
    static boolean refresh(Context context, Runnable changed) {
        if (!FETCH.tryLock()) return true;
        String error;
        try {
            loading = true;
            Widget.draw(context);
            error = fetch(context);
            store(context).edit().putString("error", error).apply();
        } finally {
            loading = false;
            FETCH.unlock();
            Widget.draw(context);
            changed.run();
        }
        Guild guild = error == null ? load(context) : null;
        if (guild != null && Avatars.download(context, guild.everyone())) {
            Widget.draw(context);
            changed.run();
        }
        return !OFFLINE.equals(error) && !DATA_SAVER.equals(error);
    }

    private static String fetch(Context context) {
        try {
            // Discord แคชคำตอบไว้ 5 นาที จึงต้องใส่ ?t= เพื่อให้ได้ข้อมูลล่าสุด
            byte[] body = Net.get(BuildConfig.API_URL + "?t=" + System.currentTimeMillis());
            String json = new String(body, StandardCharsets.UTF_8);
            Guild.parse(json);
            store(context).edit().putString("json", json).putLong("at", System.currentTimeMillis()).apply();
            return null;
        } catch (Net.HttpError e) {
            return e.code == 429 ? "Discord ขอให้พักก่อน" : e.code == 403 ? "เซิร์ฟเวอร์ปิด Widget อยู่" : "Discord ตอบผิดปกติ " + e.code;
        } catch (IOException | JSONException e) {
            Log.w(TAG, "refresh failed", e);
            return dataSaverBlocks(context) ? DATA_SAVER : OFFLINE;
        }
    }

    /** โหมดประหยัดข้อมูลของเครื่องห้ามแอปที่ไม่ได้เปิดอยู่ใช้เน็ตมือถือ */
    private static boolean dataSaverBlocks(Context context) {
        ConnectivityManager net = context.getSystemService(ConnectivityManager.class);
        return net.isActiveNetworkMetered()
                && net.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
    }

    static String updatedText(Context context) {
        String error = store(context).getString("error", null);
        long at = store(context).getLong("at", 0);
        if (at == 0) return error != null ? error : context.getString(R.string.loading);
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        boolean today = day.format(new Date(at)).equals(day.format(new Date()));
        String time = new SimpleDateFormat(today ? "HH:mm:ss" : "d/M HH:mm", Locale.US).format(new Date(at));
        return error == null ? "อัปเดตเมื่อ " + time : error + " · ข้อมูลเมื่อ " + time;
    }
}
