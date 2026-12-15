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
        } else if (Alerts.ACT_START.equals(i.getAction())) {
            if (Alerts.prefs(c).getBoolean("on", false) && Alerts.hasHome(c) && Alerts.inWindowNow(c)) {
                try {
                    c.startForegroundService(new Intent(c, WatchService.class));
                    return;
                } catch (Exception ignored) {
                }
            }
            Alerts.schedule(c);
        } else {
            c.stopService(new Intent(c, WatchService.class));
            Alerts.schedule(c);
        }
    }
}
