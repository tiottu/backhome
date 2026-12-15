package io.github.tiottu.homealert;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.IBinder;

/**
 * 정한 시간대에만 켜진다. 멀리 있을 때는 드물게(1분, 기지국·와이파이 위치),
 * 내릴 곳이 가까워지면 촘촘하게(15초, GPS) 확인한다. 알림을 한 번 보내면 바로 꺼진다.
 */
public class WatchService extends Service implements LocationListener {
    private boolean near;      // 지금 촘촘히 확인하는 중인지
    private boolean started;
    private boolean firstFix = true; // 시간대가 시작되고 처음 받은 위치인지

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Alerts.makeChannels(this);
        PendingIntent pi = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, Alerts.WATCH_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("내릴 곳 확인 중")
                .setContentText("정한 시간 동안만 위치를 확인해요")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(1, n);
            }
        } catch (Throwable e) {
            // 위치 허용이 '항상 허용'이 아니면 백그라운드에서 켤 수 없다 → 꺼지지 말고 이유를 남긴다
            Alerts.prefs(this).edit().putString("err", "위치 확인 시작 실패: 위치 허용을 '항상 허용'으로 바꿔 주세요 (" + e.getClass().getSimpleName() + ")").apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        SharedPreferences p = Alerts.prefs(this);
        boolean done = Alerts.todayKey().equals(p.getString("last", ""));
        if (!p.getBoolean("on", false) || !Alerts.inWindowNow(this) || done) {
            finish();
            return START_NOT_STICKY;
        }
        if (!started) {
            started = true;
            Alerts.scheduleEnd(this);
            register(false);
        }
        return START_NOT_STICKY;
    }

    /** 확인 간격을 바꿔 다시 등록한다. 가까울 때만 GPS 를 쓴다. */
    private void register(boolean nearMode) {
        near = nearMode;
        LocationManager lm = getSystemService(LocationManager.class);
        lm.removeUpdates(this);
        try {
            boolean net = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
            boolean gps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            if (nearMode) {
                if (gps) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 15_000, 0, this);
                if (net) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 15_000, 0, this);
            } else {
                // 멀 때: 기지국·와이파이 위치는 1분마다, GPS 는 아주 드물게(3분) 같이 쓴다
                // (기지국 위치가 안 오는 폰에서도 놓치지 않게)
                if (net) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60_000, 100, this);
                if (gps) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 120_000, 200, this);
            }
        } catch (SecurityException e) {
            finish(); // 위치 허용이 빠졌다
        }
    }

    @Override
    public void onLocationChanged(Location loc) {
        SharedPreferences p = Alerts.prefs(this);
        if (!p.contains("lat") || !Alerts.inWindowNow(this)) {
            finish();
            return;
        }
        float[] r = new float[1];
        Location.distanceBetween(loc.getLatitude(), loc.getLongitude(),
                Double.longBitsToDouble(p.getLong("lat", 0)), Double.longBitsToDouble(p.getLong("lon", 0)), r);
        int radius = p.getInt("radius", 1000);

        if (firstFix) {
            if (loc.hasAccuracy() && loc.getAccuracy() > 500) return; // 부정확한 첫 위치는 기다린다
            firstFix = false;
            if (r[0] <= Math.min(300, radius)) {
                // 시간대가 시작될 때 이미 집에 있다 → 알리지 않고 오늘은 멈춘다
                p.edit().putString("last", Alerts.todayKey()).apply();
                finish();
                return;
            }
        }

        if (r[0] <= radius) {
            p.edit().putString("last", Alerts.todayKey()).apply();
            Alerts.alert(this, "내릴 곳 근처(약 " + Math.round(r[0]) + "m)예요. 지나치지 마세요!");
            // 위치 확인은 멈추되, 알람이 울리는 동안(최대 3분) 앱이 살아 있도록 서비스는 잠시 둔다
            getSystemService(LocationManager.class).removeUpdates(this);
            Alerts.schedule(this); // 내일 알람 걸기
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::finish, 185_000);
            return;
        }
        // 지하철은 1분에 1km 쯤 가므로 5배 안으로 오면 촘촘히, 6배 밖이면 다시 드물게 (간격을 둬서 왔다 갔다 하지 않게)
        if (!near && r[0] <= radius * 5f) register(true);
        else if (near && r[0] > radius * 6f) register(false);
    }

    private void finish() {
        Alerts.schedule(this);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        getSystemService(LocationManager.class).removeUpdates(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
