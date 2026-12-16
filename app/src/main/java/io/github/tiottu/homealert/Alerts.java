package io.github.tiottu.homealert;

import android.app.AlarmManager;
import java.util.Calendar;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;

/** 저장된 설정과 알림 보내기. 설정은 이 핸드폰 안에만 저장된다. */
final class Alerts {
    static final String ALERT_CHANNEL = "alert_v2";
    static final String WATCH_CHANNEL = "watch_v1";
    static final int ALERT_ID = 2;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("homealert", Context.MODE_PRIVATE);
    }

    static boolean hasHome(Context c) {
        return prefs(c).contains("lat");
    }

    static final String ACT_START = "io.github.tiottu.homealert.START";
    static final String ACT_STOP = "io.github.tiottu.homealert.STOP";
    static final String ACT_DISMISS = "io.github.tiottu.homealert.DISMISS";
    static final String ACT_CHECK = "io.github.tiottu.homealert.CHECK";
    static final String INFO_CHANNEL = "info_v1";

    /** 위치를 '항상 허용' 했는지. 아니면 화면이 꺼진 동안 위치를 받을 수 없다. */
    static boolean hasBgLocation(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 29) return true;
        return c.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** 동작 기록 (폰 안에만 저장, 최근 60줄). 좌표는 남기지 않고 집까지 거리만 남긴다. */
    static void log(Context c, String msg) {
        SharedPreferences p = prefs(c);
        String t = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        String all = t + "  " + msg + "\n" + p.getString("log", "");
        int idx = 0;
        for (int lines = 0; lines < 60; lines++) {
            int nl = all.indexOf('\n', idx);
            if (nl < 0) { idx = -1; break; }
            idx = nl + 1;
        }
        if (idx > 0 && idx < all.length()) all = all.substring(0, idx);
        p.edit().putString("log", all).apply();
    }

    /**
     * 안전장치 점검 알람 (2분 뒤). 폰이 잠들어도 깨워서 확인한다.
     * - 위치가 한동안 안 오면 GPS 로 바꾼다
     * - 위치 확인 서비스가 꺼져 있으면(절전 기능이 끈 경우 등) 다시 켠다
     */
    static void scheduleCheck(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        long at = android.os.SystemClock.elapsedRealtime() + 120_000;
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, bcast(c, ACT_CHECK));
        } catch (Throwable e) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, bcast(c, ACT_CHECK));
            } catch (Throwable ignored) {
            }
        }
    }

    static void cancelCheck(Context c) {
        c.getSystemService(AlarmManager.class).cancel(bcast(c, ACT_CHECK));
    }

    static String todayKey() {
        Calendar n = Calendar.getInstance();
        return n.get(Calendar.YEAR) + "-" + n.get(Calendar.DAY_OF_YEAR);
    }

    static boolean inWindowNow(Context c) {
        Calendar n = Calendar.getInstance();
        return inWindow(c, n.get(Calendar.HOUR_OF_DAY) * 60 + n.get(Calendar.MINUTE));
    }

    private static PendingIntent bcast(Context c, String act) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(act);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** 오늘(이미 지났으면 내일) 그 시각의 밀리초 */
    static long nextAt(int min) {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, min / 60);
        t.set(Calendar.MINUTE, min % 60);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1);
        return t.getTimeInMillis();
    }

    /**
     * 위치 확인은 정한 시간대에만 한다. 그 밖의 시간에는 서비스도 알림도 없이 알람 하나만 걸어 둔다.
     * 시작 알람은 '알람 시계' 방식이라 절전 모드에서도 정확히 깨어나고, 백그라운드에서 서비스를 켤 수 있다.
     */
    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.cancel(bcast(c, ACT_START));
        am.cancel(bcast(c, ACT_STOP));
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("on", false) || !hasHome(c)) return;

        boolean done = todayKey().equals(p.getString("last", ""));
        long at = (inWindowNow(c) && !done) ? System.currentTimeMillis() + 3000 : nextAt(p.getInt("start", 18 * 60));
        PendingIntent show = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), bcast(c, ACT_START));
        } catch (Throwable e) {
            // 정확한 알람이 막혀도 앱이 꺼지지 않게, 덜 정확한 알람으로 대신하고 오류를 남긴다
            p.edit().putString("err", "알람: " + e).apply();
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, bcast(c, ACT_START));
            } catch (Throwable ignored) {
            }
        }
    }

    /** 시간대가 끝나면 서비스를 멈추게 하는 알람 (서비스가 켜질 때 건다) */
    static void scheduleEnd(Context c) {
        try {
            c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    nextAt(prefs(c).getInt("end", 19 * 60)) + 60_000, bcast(c, ACT_STOP));
        } catch (Throwable ignored) {
        }
    }

    static void cancel(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.cancel(bcast(c, ACT_START));
        am.cancel(bcast(c, ACT_STOP));
        am.cancel(bcast(c, ACT_CHECK));
    }

    /** '항상 허용'이 아니라서 화면이 꺼지면 위치를 못 받는다고 알린다. */
    static void warnNoBg(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(INFO_CHANNEL, "설정 안내", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        String text = "위치를 '항상 허용'으로 바꿔야 화면이 꺼져 있어도 집 도착 알람이 울려요.";
        nm.notify(3, new Notification.Builder(c, INFO_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("집 도착 알림: 위치 설정이 필요해요")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build());
    }

    /** 지금이 알릴 시간대인지 (자정을 넘기는 시간대도 된다). 시간은 분 단위(0~1439). */
    static boolean inWindow(Context c, int nowMin) {
        SharedPreferences p = prefs(c);
        int s = p.getInt("start", 18 * 60);
        int e = p.getInt("end", 19 * 60);
        return s <= e ? (nowMin >= s && nowMin <= e) : (nowMin >= s || nowMin <= e);
    }

    static void makeChannels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel w = new NotificationChannel(WATCH_CHANNEL, "위치 확인 중", NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(w);

        NotificationChannel a = new NotificationChannel(ALERT_CHANNEL, "집 도착 알림", NotificationManager.IMPORTANCE_HIGH);
        Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        a.setSound(sound, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        a.enableVibration(true);
        a.setVibrationPattern(new long[]{0, 600, 300, 600, 300, 900});
        // 개인정보: 잠금 화면에는 "집 근처 몇 m" 같은 내용을 보이지 않는다
        a.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(a);
        // 예전 채널(잠금 화면에 내용을 보이던 것)은 지운다
        nm.deleteNotificationChannel("alert_v1");
    }

    /** 소리 + 진동 알림. 같은 알림이 연결된 스마트워치에도 전달된다. */
    static void alert(Context c, String text) {
        makeChannels(c);
        AlarmPlayer.start(c); // 화면이 안 열려도 소리와 진동이 끌 때까지 계속된다
        Intent open = new Intent(c, AlarmActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, ALERT_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("집에 도착했어요! 지나치지 마세요")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_ALARM)
                .setPriority(Notification.PRIORITY_MAX)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(c, android.R.drawable.ic_menu_close_clear_cancel),
                        "알람 끄기", bcast(c, ACT_DISMISS)).build())
                .setDeleteIntent(bcast(c, ACT_DISMISS))
                .setAutoCancel(false)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                // 잠금 화면에는 이 짧은 문구만 보인다 (거리 같은 내용은 숨긴다)
                .setPublicVersion(new Notification.Builder(c, ALERT_CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle("집 도착 알림")
                        .setContentText("알람을 확인해 주세요")
                        .build())
                .build();
        c.getSystemService(NotificationManager.class).notify(ALERT_ID, n);
    }

    private Alerts() {}
}
