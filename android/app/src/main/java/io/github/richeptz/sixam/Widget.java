package io.github.richeptz.sixam;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** ดึงข้อมูลจาก Discord แล้ววาด widget */
final class Widget {
    private static final String TAG = "6AM";
    private static final String SERVER_LINK = "https://discord.com/channels/1488832473503891488";
    // "LunaBot", "Music BOT" = บอท แต่ "Abbott", "Bottle" ไม่ใช่ (กฎเดียวกับ index.html)
    private static final Pattern BOT = Pattern.compile("(Bot|BOT|bot)(?![a-z])");
    // ภาพทั้งหมดต้องส่งข้ามโปรเซสได้ในครั้งเดียว (เพดานของระบบราว 1 MB)
    private static final int AVATAR_BUDGET_BYTES = 600_000;

    private Widget() {}

    static final class Member {
        String name, status, avatarUrl, game, channelId;
    }

    static synchronized void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context, WidgetProvider.class);
        if (manager.getAppWidgetIds(provider).length == 0) return;

        SharedPreferences store = context.getSharedPreferences("widget", Context.MODE_PRIVATE);
        draw(context, store, null, true);

        String error = null;
        try {
            // Discord แคชคำตอบไว้ 5 นาที จึงต้องใส่ ?t= เพื่อให้ได้ข้อมูลล่าสุด
            byte[] body = Net.get(BuildConfig.API_URL + "?t=" + System.currentTimeMillis());
            String json = new String(body, StandardCharsets.UTF_8);
            new JSONObject(json);
            store.edit().putString("json", json).putLong("at", System.currentTimeMillis()).apply();
        } catch (Net.HttpError e) {
            error = e.code == 429 ? "Discord ขอให้พักก่อน" : e.code == 403 ? "เซิร์ฟเวอร์ปิด Widget อยู่" : "Discord ตอบผิดปกติ " + e.code;
        } catch (IOException | JSONException e) {
            Log.w(TAG, "refresh failed", e);
            error = "เชื่อมต่อไม่ได้";
        }
        draw(context, store, error, false);
    }

    private static void draw(Context context, SharedPreferences store, String error, boolean loading) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context, WidgetProvider.class);
        try {
            manager.updateAppWidget(provider, build(context, store, error, loading, true));
        } catch (RuntimeException e) {
            Log.w(TAG, "drawing again without avatars", e);
            manager.updateAppWidget(provider, build(context, store, error, loading, false));
        }
    }

    private static RemoteViews build(Context context, SharedPreferences store, String error, boolean loading, boolean avatars) {
        RemoteViews root = new RemoteViews(context.getPackageName(), R.layout.widget);
        root.setViewVisibility(R.id.spinner, loading ? View.VISIBLE : View.GONE);
        root.setViewVisibility(R.id.refresh_icon, loading ? View.INVISIBLE : View.VISIBLE);
        root.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(context, 0,
                new Intent(context, WidgetProvider.class).setAction(WidgetProvider.ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        root.setOnClickPendingIntent(R.id.title, PendingIntent.getActivity(context, 0,
                new Intent(Intent.ACTION_VIEW, Uri.parse(SERVER_LINK)),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        Rows rows = new Rows(context);
        String json = store.getString("json", null);
        if (json == null) {
            root.setTextViewText(R.id.updated, error != null ? error : context.getString(R.string.loading));
        } else {
            root.setTextViewText(R.id.updated, updatedText(store.getLong("at", 0), error));
            try {
                fill(context, root, rows, new JSONObject(json), avatars, !loading);
            } catch (JSONException e) {
                Log.w(TAG, "bad data", e);
            }
        }
        root.setRemoteAdapter(R.id.list, rows.build());
        return root;
    }

    private static String updatedText(long at, String error) {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        boolean today = day.format(new Date(at)).equals(day.format(new Date()));
        String time = new SimpleDateFormat(today ? "HH:mm:ss" : "d/M HH:mm", Locale.US).format(new Date(at));
        return error == null ? "อัปเดตเมื่อ " + time : error + " · ข้อมูลเมื่อ " + time;
    }

    private static void fill(Context context, RemoteViews root, Rows rows, JSONObject data, boolean avatars, boolean download)
            throws JSONException {
        List<Member> people = new ArrayList<>();
        List<Member> bots = new ArrayList<>();
        JSONArray list = data.getJSONArray("members");
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.getJSONObject(i);
            Member m = new Member();
            m.name = o.optString("username", "?");
            m.status = o.optString("status");
            m.avatarUrl = o.optString("avatar_url");
            m.channelId = o.isNull("channel_id") ? null : o.optString("channel_id");
            JSONObject game = o.optJSONObject("game");
            m.game = game == null ? "" : game.optString("name");
            (BOT.matcher(m.name).find() ? bots : people).add(m);
        }
        Comparator<Member> order = Comparator.<Member>comparingInt(m -> statusOrder(m.status))
                .thenComparing(m -> m.name, String.CASE_INSENSITIVE_ORDER);
        people.sort(order);
        bots.sort(order);

        root.setTextViewText(R.id.server, data.optString("name", "6AM"));
        root.setTextViewText(R.id.count, data.optInt("presence_count", list.length()) + " Online");

        // ห้องเสียง
        Map<String, String> roomNames = new LinkedHashMap<>();
        JSONArray channels = data.optJSONArray("channels");
        List<JSONObject> sorted = new ArrayList<>();
        for (int i = 0; channels != null && i < channels.length(); i++) sorted.add(channels.getJSONObject(i));
        sorted.sort(Comparator.comparingInt(c -> c.optInt("position")));
        for (JSONObject c : sorted) roomNames.put(c.optString("id"), c.optString("name"));

        Map<String, List<String>> rooms = new LinkedHashMap<>();
        for (String id : roomNames.keySet()) rooms.put(id, new ArrayList<>());
        for (Member m : people) {
            if (m.channelId == null) continue;
            String id = roomNames.containsKey(m.channelId) ? m.channelId : "";
            rooms.computeIfAbsent(id, k -> new ArrayList<>()).add(m.name);
        }
        rooms.values().removeIf(List::isEmpty);
        rows.header(rooms.isEmpty() ? "ไม่มีคนในห้องเสียง" : "ห้องเสียง");
        rooms.forEach((id, names) ->
                rows.room(roomNames.getOrDefault(id, "ห้องส่วนตัว") + " · " + names.size() + " คน", String.join(", ", names)));

        // รายชื่อ
        List<Member> all = new ArrayList<>(people);
        all.addAll(bots);
        float density = context.getResources().getDisplayMetrics().density;
        int size = (int) Math.min(36 * density, Math.sqrt(AVATAR_BUDGET_BYTES / 4.0 / Math.max(1, all.size())));
        List<Bitmap> pictures = avatars ? Avatars.load(context, all, size, download) : null;

        rows.header(people.isEmpty() ? "ตอนนี้ยังไม่มีใครออนไลน์" : "คนออนไลน์ · " + people.size() + " คน");
        for (int i = 0; i < all.size(); i++) {
            if (i == people.size()) rows.header("บอท");
            rows.member(all.get(i), pictures == null ? null : pictures.get(i));
        }
    }

    private static int statusOrder(String status) {
        return switch (status) {
            case "online" -> 0;
            case "dnd" -> 1;
            case "idle" -> 2;
            default -> 3;
        };
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "online" -> "ออนไลน์";
            case "dnd" -> "ห้ามรบกวน";
            case "idle" -> "ไม่อยู่";
            default -> status;
        };
    }

    /** แถวต่างๆ ในรายการของ widget */
    private static final class Rows {
        private final RemoteViews.RemoteCollectionItems.Builder items =
                new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(3);
        private final String pkg;
        private long next;

        Rows(Context context) {
            pkg = context.getPackageName();
        }

        void header(String text) {
            RemoteViews row = new RemoteViews(pkg, R.layout.row_header);
            row.setTextViewText(R.id.text, text);
            items.addItem(next++, row);
        }

        void room(String name, String people) {
            RemoteViews row = new RemoteViews(pkg, R.layout.row_room);
            row.setTextViewText(R.id.room, name);
            row.setTextViewText(R.id.people, people);
            items.addItem(next++, row);
        }

        void member(Member m, Bitmap picture) {
            RemoteViews row = new RemoteViews(pkg, R.layout.row_member);
            row.setTextViewText(R.id.name, m.name);
            row.setTextViewText(R.id.state, statusLabel(m.status));
            row.setTextViewText(R.id.game, m.game);
            row.setViewVisibility(R.id.game, m.game.isEmpty() ? View.GONE : View.VISIBLE);
            row.setViewVisibility(R.id.avatar, picture == null ? View.GONE : View.VISIBLE);
            if (picture != null) row.setImageViewBitmap(R.id.avatar, picture);
            items.addItem(next++, row);
        }

        RemoteViews.RemoteCollectionItems build() {
            return items.build();
        }
    }
}
