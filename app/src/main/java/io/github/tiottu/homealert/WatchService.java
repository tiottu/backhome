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
import android.location.LocationRequest;
import android.os.Build;
import android.os.IBinder;

/**
 * 정한 시간대에만 켜진다. 집까지 남은 거리에 맞춰 확인 간격을 정한다:
 * 멀면 드물게(최대 5분, GPS 없이 와이파이·기지국), 가까우면 촘촘히(15초, GPS). 알림을 한 번 보내면 꺼진다.
 */
public class WatchService extends Service implements LocationListener {
    private long curInterval = -1;   // 지금 등록된 확인 간격
    private boolean curHigh;         // 지금 GPS 까지 쓰는 중인지
    private int roughCount;          // 시작 직후 부정확한 위치가 몇 번 왔는지
    private long lastFix;            // 마지막으로 위치를 받은 시각
    private boolean lowPowerDead;    // 저전력 위치(와이파이·기지국)가 안 와서 GPS 로 바꿨는지
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    /**
     * 안전장치: 저전력 위치가 한동안 안 오면(위치 정확도 꺼짐, 지하 등) 이번 시간대에는 GPS 를 쓴다.
     * 배터리를 아끼다가 알람을 놓치는 일이 없게.
     */
    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (!curHigh && System.currentTimeMillis() - lastFix > Math.max(2 * curInterval, 90_000)) {
                lowPowerDead = true;
                request(curInterval, true);
            }
            handler.postDelayed(this, 60_000);
        }
    };
    private boolean started;
    private boolean firstFix = true; // 시간대가 시작되고 처음 받은 위치인지

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Alerts.makeChannels(this);
        PendingIntent pi = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, Alerts.WATCH_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("집 도착 확인 중")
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
            request(60_000, false); // 첫 위치는 1분 간격·저전력으로 받아 본다
            lastFix = System.currentTimeMillis();
            handler.postDelayed(watchdog, 60_000);
        }
        return START_NOT_STICKY;
    }

    /** 집까지 남은 거리로 다음 확인 간격을 정한다. 시속 108km(초속 30m)로 와도 반경을 건너뛰지 않게 한다. */
    static long intervalFor(float gapMeters) {
        long s = (long) (gapMeters / 30f);
        if (s <= 15) return 15_000;
        if (s <= 30) return 30_000;
        if (s <= 60) return 60_000;
        if (s <= 120) return 120_000;
        return 300_000;
    }

    /**
     * 확인 간격과 정확도를 바꿔 다시 등록한다 (같으면 그대로 둔다).
     * 안드로이드 12 이상: 폰의 '통합 위치'를 써서, 멀 때는 GPS 없이 와이파이·기지국으로(배터리 적게),
     * 가까울 때만 GPS 까지 쓴다. 다른 앱이 받은 위치도 덤으로 받아 따로 GPS 를 켜지 않는다.
     */
    private void request(long interval, boolean high) {
        if (lowPowerDead) high = true;
        if (interval == curInterval && high == curHigh) return;
        curInterval = interval;
        curHigh = high;
        LocationManager lm = getSystemService(LocationManager.class);
        lm.removeUpdates(this);
        try {
            if (Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER)) {
                LocationRequest req = new LocationRequest.Builder(interval)
                        .setQuality(high ? LocationRequest.QUALITY_HIGH_ACCURACY
                                : LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                        .setMinUpdateIntervalMillis(Math.min(interval, 10_000))
                        .build();
                lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, req, getMainExecutor(), this);
            } else {
                boolean net = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
                boolean gps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
                if (net) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, interval, 0, this);
                // GPS 는 가까울 때, 또는 기지국 위치가 꺼진 폰에서만 쓴다
                if (gps && (high || !net)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0, this);
            }
        } catch (SecurityException e) {
            finish(); // 위치 허용이 빠졌다
        }
    }

    @Override
    public void onLocationChanged(Location loc) {
        lastFix = System.currentTimeMillis();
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
            // 시작할 때 집에 있는지는 정확한 위치로 판단한다. 부정확한 위치가 3번 이어지면(지하 등) 그냥 그걸로 판단한다.
            // (예전에는 여기서 계속 기다리기만 해서, 지하에서 도착 확인을 건너뛸 수 있었다)
            boolean rough = loc.hasAccuracy() && loc.getAccuracy() > 500;
            if (rough && ++roughCount < 3) {
                request(intervalFor(Math.max(0, r[0] - radius)), r[0] - radius < 3000);
                return;
            }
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
            Alerts.alert(this, "집 근처(약 " + Math.round(r[0]) + "m)예요. 지나치지 마세요!");
            // 위치 확인은 멈추되, 알람이 울리는 동안(최대 3분) 앱이 살아 있도록 서비스는 잠시 둔다
            getSystemService(LocationManager.class).removeUpdates(this);
            handler.removeCallbacks(watchdog);
            Alerts.schedule(this); // 내일 알람 걸기
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::finish, 185_000);
            return;
        }
        // 남은 거리에 맞춰 간격을 바꾼다: 멀면 5분마다(GPS 없이), 3km 안이면 GPS 까지 써서 촘촘히
        float gap = r[0] - radius;
        request(intervalFor(gap), gap < 3000);
    }

    private void finish() {
        Alerts.schedule(this);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        getSystemService(LocationManager.class).removeUpdates(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
