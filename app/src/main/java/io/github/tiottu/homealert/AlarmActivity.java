package io.github.tiottu.homealert;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 도착하면 화면 가득 크게 뜨고, '확인'을 누를 때까지 소리와 진동이 계속된다. */
public class AlarmActivity extends Activity {
    private Ringtone ring;
    private Vibrator vib;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#C62828"));
        root.setPadding(48, 48, 48, 48);

        TextView t = new TextView(this);
        t.setText("내릴 곳이에요!\n지나치지 마세요");
        t.setTextColor(Color.WHITE);
        t.setTextSize(40);
        t.setGravity(Gravity.CENTER);
        root.addView(t);

        Button ok = new Button(this);
        ok.setText("확인 (알람 끄기)");
        ok.setTextSize(24);
        ok.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 300);
        lp.topMargin = 96;
        root.addView(ok, lp);
        setContentView(root);

        // 소리나 진동이 막혀도 화면은 떠야 하므로 각각 따로 감싼다. 오류는 메인 화면에 보이게 남긴다.
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            ring = RingtoneManager.getRingtone(this, u);
            if (ring != null) {
                ring.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                ring.setLooping(true);
                ring.play();
            }
        } catch (Throwable e) {
            Alerts.prefs(this).edit().putString("err", "소리: " + e).apply();
        }
        try {
            vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400}, 0));
        } catch (Throwable e) {
            Alerts.prefs(this).edit().putString("err", "진동: " + e).apply();
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (ring != null) ring.stop();
            if (vib != null) vib.cancel();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
