package io.github.richeptz.sixam;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** รูปโปรไฟล์วงกลมพร้อมจุดสถานะ เก็บไฟล์ไว้ในแคชเพื่อไม่ต้องโหลดซ้ำ */
final class Avatars {
    private Avatars() {}

    static List<Bitmap> load(Context context, List<Widget.Member> members, int size, boolean download) {
        File dir = new File(context.getCacheDir(), "avatars");
        dir.mkdirs();
        if (download) fetchMissing(dir, members);
        List<Bitmap> out = new ArrayList<>();
        for (Widget.Member m : members) {
            File f = file(dir, m);
            out.add(paint(f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null, m, size));
        }
        return out;
    }

    private static File file(File dir, Widget.Member m) {
        return new File(dir, UUID.nameUUIDFromBytes(m.avatarUrl.getBytes()).toString());
    }

    private static void fetchMissing(File dir, List<Widget.Member> members) {
        Set<String> wanted = new HashSet<>();
        ExecutorService pool = Executors.newFixedThreadPool(6);
        for (Widget.Member m : members) {
            File f = file(dir, m);
            if (!wanted.add(f.getName()) || f.exists() || m.avatarUrl.isEmpty()) continue;
            pool.execute(() -> {
                File part = new File(dir, f.getName() + ".part");
                try {
                    Files.write(part.toPath(), Net.get(m.avatarUrl));
                    part.renameTo(f);
                } catch (IOException e) {
                    part.delete(); // ใช้ตัวอักษรแรกของชื่อแทน แล้วลองใหม่รอบหน้า
                }
            });
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(8, TimeUnit.SECONDS)) pool.shutdownNow();
        } catch (InterruptedException e) {
            pool.shutdownNow();
        }
        File[] old = dir.listFiles((d, name) -> !name.endsWith(".part") && !wanted.contains(name));
        long weekAgo = System.currentTimeMillis() - 7 * 24 * 3600 * 1000L;
        if (old != null) for (File f : old) if (f.lastModified() < weekAgo) f.delete();
    }

    private static Bitmap paint(Bitmap source, Widget.Member m, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float r = size / 2f;

        paint.setColor(0xFF2B2E36);
        canvas.drawCircle(r, r, r, paint);
        if (source != null) {
            BitmapShader shader = new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix scale = new Matrix();
            scale.setScale((float) size / source.getWidth(), (float) size / source.getHeight());
            shader.setLocalMatrix(scale);
            paint.setShader(shader);
            canvas.drawCircle(r, r, r, paint);
            paint.setShader(null);
        } else if (!m.name.isEmpty()) {
            paint.setColor(0xFFF4F5F7);
            paint.setTextSize(size * .42f);
            paint.setTextAlign(Paint.Align.CENTER);
            String initial = new String(Character.toChars(m.name.codePointAt(0))).toUpperCase();
            canvas.drawText(initial, r, r - (paint.ascent() + paint.descent()) / 2, paint);
        }

        float dot = size * .145f, at = size - dot * 1.1f;
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        canvas.drawCircle(at, at, dot * 1.45f, paint);
        paint.setXfermode(null);
        paint.setColor(switch (m.status) {
            case "online" -> 0xFF3DD68C;
            case "idle" -> 0xFFF7C948;
            case "dnd" -> 0xFFF2555A;
            default -> 0xFF80848E;
        });
        canvas.drawCircle(at, at, dot, paint);
        return out;
    }
}
