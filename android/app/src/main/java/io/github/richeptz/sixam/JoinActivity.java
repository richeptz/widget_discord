package io.github.richeptz.sixam;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

/** เปิดห้องเสียง (หรือหน้าเซิร์ฟเวอร์ ถ้าไม่ระบุห้อง) ในแอป Discord */
public class JoinActivity extends Activity {
    static final String EXTRA_CHANNEL = "channel";
    private static final String SERVER = "https://discord.com/channels/1488832473503891488";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        open(this, getIntent().getStringExtra(EXTRA_CHANNEL));
        finish();
    }

    static void open(Context context, String channel) {
        boolean valid = channel != null && channel.matches("\\d+");
        Uri uri = Uri.parse(valid ? SERVER + "/" + channel : SERVER);
        Log.i("6AM", "open " + uri);
        Intent view = new Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(new Intent(view).setPackage("com.discord"));
        } catch (ActivityNotFoundException noDiscord) {
            try {
                context.startActivity(view);
            } catch (ActivityNotFoundException noBrowser) {
                Toast.makeText(context, R.string.open_failed, Toast.LENGTH_LONG).show();
            }
        }
    }
}
