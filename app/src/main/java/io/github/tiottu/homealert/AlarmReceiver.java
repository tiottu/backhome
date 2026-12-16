package io.github.tiottu.homealert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 시간대 시작/끝 알람을 받는다. 시작이면 위치 확인 서비스를 켜고, 끝이면 끈다. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Alerts.ACT_DISMISS.equals(i.getAction())) {
            AlarmPlayer.stop(c);
        } else if (Alerts.ACT_CHECK.equals(i.getAction())) {
            // 안전장치 점검: 시간대 중이고 아직 안 울렸으면 서비스에 점검을 시킨다 (꺼져 있었으면 다시 켜진다)
            android.content.SharedPreferences p = Alerts.prefs(c);
            boolean done = Alerts.todayKey().equals(p.getString("last", ""));
            if (p.getBoolean("on", false) && Alerts.hasHome(c) && Alerts.inWindowNow(c) && !done) {
                try {
                    c.startForegroundService(new Intent(c, WatchService.class).setAction(Alerts.ACT_CHECK));
                } catch (Exception e) {
                    Alerts.log(c, "점검: 서비스를 켤 수 없음 (" + e.getClass().getSimpleName() + ")");
                }
            }
        } else if (Alerts.ACT_START.equals(i.getAction())) {
            if (Alerts.prefs(c).getBoolean("on", false) && Alerts.hasHome(c) && Alerts.inWindowNow(c)) {
                try {
                    c.startForegroundService(new Intent(c, WatchService.class));
                    return;
                } catch (Exception e) {
                    Alerts.log(c, "시작 알람: 서비스를 켤 수 없음 (" + e.getClass().getSimpleName() + ")");
                }
            }
            Alerts.schedule(c);
        } else {
            c.stopService(new Intent(c, WatchService.class));
            Alerts.schedule(c);
        }
    }
}
