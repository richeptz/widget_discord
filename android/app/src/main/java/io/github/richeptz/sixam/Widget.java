package io.github.richeptz.sixam;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

/** วาด widget จากข้อมูลที่เก็บไว้ (ไม่ต่อเน็ต จึงย่อ/ขยายได้ทันที) */
final class Widget {
    // ภาพทั้งหมดต้องส่งข้ามโปรเซสได้ในครั้งเดียว (เพดานของระบบราว 1 MB)
    private static final int AVATAR_BUDGET_BYTES = 600_000;

    private Widget() {}

    static boolean isExpanded(Context context) {
        return Repo.store(context).getBoolean("expanded", false);
    }

    static void setExpanded(Context context, boolean expanded) {
        Repo.store(context).edit().putBoolean("expanded", expanded).apply();
    }

    static synchronized void draw(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context, WidgetProvider.class);
        if (manager.getAppWidgetIds(provider).length == 0) return;
        try {
            manager.updateAppWidget(provider, build(context, true));
        } catch (RuntimeException e) {
            Log.w("6AM", "drawing again without avatars", e);
            manager.updateAppWidget(provider, build(context, false));
        }
    }

    private static RemoteViews build(Context context, boolean avatars) {
        String pkg = context.getPackageName();
        boolean expanded = isExpanded(context);
        RemoteViews root = new RemoteViews(pkg, R.layout.widget);

        root.setTextViewText(R.id.updated, Repo.updatedText(context));
        root.setViewVisibility(R.id.spinner, Repo.loading ? View.VISIBLE : View.GONE);
        root.setViewVisibility(R.id.refresh_icon, Repo.loading ? View.INVISIBLE : View.VISIBLE);
        root.setOnClickPendingIntent(R.id.refresh, PendingIntent.getActivity(context, 2,
                new Intent(context, RefreshActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        root.setOnClickPendingIntent(R.id.toggle, broadcast(context, WidgetProvider.ACTION_TOGGLE));
        root.setOnClickPendingIntent(R.id.title, PendingIntent.getActivity(context, 0,
                new Intent(context, JoinActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        // ปุ่ม Join แต่ละห้องเติมรหัสห้องของตัวเองลงใน intent นี้
        root.setPendingIntentTemplate(R.id.rooms, PendingIntent.getActivity(context, 1,
                new Intent(context, JoinActivity.class), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        root.setImageViewResource(R.id.chevron, expanded ? R.drawable.ic_chevron_down : R.drawable.ic_chevron_right);
        root.setViewVisibility(R.id.members, expanded ? View.VISIBLE : View.GONE);

        RemoteViews.RemoteCollectionItems.Builder rooms = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1);
        RemoteViews.RemoteCollectionItems.Builder members = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1);
        Guild guild = Repo.load(context);
        if (guild != null) {
            root.setTextViewText(R.id.server, guild.name);
            root.setTextViewText(R.id.count, guild.online + " Online");
            root.setTextViewText(R.id.online, guild.onlineLabel());
            root.setContentDescription(R.id.toggle, guild.onlineLabel() + (expanded ? " แตะเพื่อย่อ" : " แตะเพื่อขยาย"));

            int shown = expanded ? guild.everyone().size() : 0;
            for (Guild.Room room : guild.rooms) shown += room.people.size();
            float density = context.getResources().getDisplayMetrics().density;
            int size = (int) Math.min(32 * density, Math.sqrt(AVATAR_BUDGET_BYTES / 4.0 / Math.max(1, shown)));

            for (Guild.Room room : guild.rooms) rooms.addItem(room.id.hashCode(), room(context, room, avatars ? size : 0));
            if (expanded) {
                long id = 0;
                for (Guild.Member m : guild.everyone()) members.addItem(id++, member(context, m, avatars ? size : 0));
            }
        }
        root.setRemoteAdapter(R.id.rooms, rooms.build());
        root.setRemoteAdapter(R.id.members, members.build());
        return root;
    }

    private static PendingIntent broadcast(Context context, String action) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, WidgetProvider.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static RemoteViews room(Context context, Guild.Room room, int avatarSize) {
        RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.row_room);
        boolean empty = room.people.isEmpty();
        row.setTextViewText(R.id.room, room.name);
        row.setTextColor(R.id.room, context.getColor(empty ? R.color.muted : R.color.text));
        row.setTextViewText(R.id.room_count, room.countLabel());
        row.setImageViewResource(R.id.speaker, empty ? R.drawable.ic_voice_empty : R.drawable.ic_voice);
        row.setContentDescription(R.id.join, "เข้าห้อง " + room.name);
        row.setOnClickFillInIntent(R.id.join, new Intent().putExtra(JoinActivity.EXTRA_CHANNEL, room.id));
        row.setViewVisibility(R.id.room_people, empty ? View.GONE : View.VISIBLE);
        row.removeAllViews(R.id.room_people);
        for (Guild.Member m : room.people) row.addView(R.id.room_people, member(context, m, avatarSize));
        return row;
    }

    private static RemoteViews member(Context context, Guild.Member m, int avatarSize) {
        RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.row_member);
        row.setTextViewText(R.id.name, m.name);
        row.setTextViewText(R.id.activity, m.activity());
        row.setViewVisibility(R.id.avatar, avatarSize == 0 ? View.GONE : View.VISIBLE);
        if (avatarSize > 0) {
            Bitmap picture = Avatars.load(context, m, avatarSize);
            row.setImageViewBitmap(R.id.avatar, picture);
        }
        return row;
    }
}
