package io.github.richeptz.sixam;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** หน้าแอป: ข้อมูลเดียวกับ widget และปุ่มเพิ่ม widget ลงหน้าจอหลัก */
public class MainActivity extends Activity {
    private boolean expanded;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        expanded = state != null && state.getBoolean("expanded");
        findViewById(R.id.add).setOnClickListener(v -> addWidget());
        findViewById(R.id.refresh).setOnClickListener(v -> refresh());
        findViewById(R.id.title).setOnClickListener(v -> JoinActivity.open(this, null));
        findViewById(R.id.toggle).setOnClickListener(v -> {
            expanded = !expanded;
            show(false);
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("expanded", expanded);
    }

    @Override
    protected void onStart() {
        super.onStart();
        refresh();
    }

    private void refresh() {
        show(true);
        new Thread(() -> {
            Runnable show = () -> runOnUiThread(() -> {
                if (!isDestroyed()) show(false);
            });
            Repo.refresh(getApplicationContext(), show);
            show.run();
        }).start();
    }

    private void addWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        boolean asked = manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(new ComponentName(this, WidgetProvider.class), null, null);
        if (!asked) Toast.makeText(this, R.string.pin_unsupported, Toast.LENGTH_LONG).show();
    }

    private void show(boolean loading) {
        findViewById(R.id.spinner).setVisibility(loading ? View.VISIBLE : View.GONE);
        findViewById(R.id.refresh_icon).setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
        text(R.id.updated, Repo.updatedText(this));
        this.<ImageView>findViewById(R.id.chevron)
                .setImageResource(expanded ? R.drawable.ic_chevron_down : R.drawable.ic_chevron_right);

        Guild guild = Repo.load(this);
        ViewGroup rooms = findViewById(R.id.rooms), members = findViewById(R.id.members);
        rooms.removeAllViews();
        members.removeAllViews();
        if (guild == null) return;
        text(R.id.server, guild.name);
        text(R.id.count, guild.online + " Online");
        text(R.id.online, guild.onlineLabel());
        findViewById(R.id.toggle).setContentDescription(guild.onlineLabel() + (expanded ? " แตะเพื่อย่อ" : " แตะเพื่อขยาย"));

        for (Guild.Room room : guild.rooms) {
            View row = getLayoutInflater().inflate(R.layout.row_room, rooms, false);
            boolean empty = room.people.isEmpty();
            TextView name = row.findViewById(R.id.room);
            name.setText(room.name);
            name.setTextColor(getColor(empty ? R.color.muted : R.color.text));
            row.<TextView>findViewById(R.id.room_count).setText(room.countLabel());
            row.<ImageView>findViewById(R.id.speaker).setImageResource(empty ? R.drawable.ic_voice_empty : R.drawable.ic_voice);
            View join = row.findViewById(R.id.join);
            join.setContentDescription("เข้าห้อง " + room.name);
            join.setOnClickListener(v -> JoinActivity.open(this, room.id));
            ViewGroup people = row.findViewById(R.id.room_people);
            people.setVisibility(empty ? View.GONE : View.VISIBLE);
            for (Guild.Member m : room.people) addMember(people, m);
            rooms.addView(row);
        }
        if (expanded) for (Guild.Member m : guild.everyone()) addMember(members, m);
    }

    private void addMember(ViewGroup parent, Guild.Member m) {
        View row = getLayoutInflater().inflate(R.layout.row_member, parent, false);
        row.<TextView>findViewById(R.id.name).setText(m.name);
        row.<TextView>findViewById(R.id.activity).setText(m.activity());
        int size = (int) (32 * getResources().getDisplayMetrics().density);
        row.<ImageView>findViewById(R.id.avatar).setImageBitmap(Avatars.load(this, m, size));
        parent.addView(row);
    }

    private void text(int id, String value) {
        this.<TextView>findViewById(id).setText(value);
    }
}
