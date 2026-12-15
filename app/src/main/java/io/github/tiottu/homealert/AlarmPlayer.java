package io.github.tiottu.homealert;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

/**
 * 알람음과 진동을 끌 때까지 반복한다. 알람 화면이 안 열리는 상황(폰을 쓰는 중 등)에서도 울리도록
 * 화면과 따로 앱이 직접 재생한다. 3분이 지나면 저절로 멈춘다.
 */
final class AlarmPlayer {
    private static Ringtone ring;
    private static Vibrator vib;
    private static boolean on;
    private static Context app;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable AUTO = () -> stop(app);

    static synchronized boolean isOn() {
        return on;
    }

    static synchronized void start(Context c) {
        if (on) return;
        on = true;
        app = c.getApplicationContext();
        // 알람 볼륨이 너무 낮으면 소리가 안 들리므로 올려 둔다
        try {
            AudioManager am = app.getSystemService(AudioManager.class);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < max * 0.6) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, (int) (max * 0.8), 0);
            }
        } catch (Throwable e) {
            note("볼륨: " + e);
        }
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            ring = RingtoneManager.getRingtone(app, u);
            if (ring != null) {
                ring.setAudioAttributes(attrs);
                ring.setLooping(true);
                ring.play();
            }
        } catch (Throwable e) {
            note("소리: " + e);
        }
        try {
            vib = app.getSystemService(Vibrator.class);
            vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400}, 0), attrs);
        } catch (Throwable e) {
            note("진동: " + e);
        }
        H.postDelayed(AUTO, 3 * 60_000L);
        Log.i("HomeAlert", "alarm start");
    }

    static synchronized void stop(Context c) {
        H.removeCallbacks(AUTO);
        try {
            if (ring != null) ring.stop();
            if (vib != null) vib.cancel();
        } catch (Throwable ignored) {
        }
        ring = null;
        vib = null;
        boolean was = on;
        on = false;
        if (c != null) {
            try {
                c.getSystemService(NotificationManager.class).cancel(Alerts.ALERT_ID);
            } catch (Throwable ignored) {
            }
        }
        if (was) Log.i("HomeAlert", "alarm stop");
    }

    private static void note(String s) {
        Log.w("HomeAlert", s);
        if (app != null) Alerts.prefs(app).edit().putString("err", s).apply();
    }

    private AlarmPlayer() {}
}
