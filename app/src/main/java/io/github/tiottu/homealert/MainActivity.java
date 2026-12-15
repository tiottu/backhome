package io.github.tiottu.homealert;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 설정 화면 하나. 집 저장 / 시간대 / 반경 / 켜기·끄기 / 시험 알림. */
public class MainActivity extends Activity {
    private static final int REQ = 7;
    private static final int[] RADII = {300, 500, 1000, 2000};

    private TextView status;
    private Button btnStart, btnEnd, btnRadius, btnToggle;
    private SharedPreferences p;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Alerts.prefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 48, 48, 48);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        status = new TextView(this);
        status.setTextSize(18);
        root.addView(status);

        root.addView(button("① 지도에서 내릴 곳 고르기", v -> startActivity(new Intent(this, MapActivity.class))));
        root.addView(button("지금 있는 곳을 내릴 곳으로 저장", v -> saveHome()));
        btnStart = button("", v -> pickTime("start"));
        btnEnd = button("", v -> pickTime("end"));
        btnRadius = button("", v -> {
            int cur = p.getInt("radius", 1000), next = RADII[0];
            for (int i = 0; i < RADII.length - 1; i++) if (RADII[i] == cur) next = RADII[i + 1];
            p.edit().putInt("radius", next).apply();
            refresh();
        });
        root.addView(btnStart);
        root.addView(btnEnd);
        root.addView(btnRadius);
        btnToggle = button("", v -> toggle());
        root.addView(btnToggle);
        root.addView(button("소리·진동 시험 알림 보내기", v -> {
            askPermissions();
            Alerts.alert(this, "시험 알림이에요. 소리와 진동이 오나요? 시계에도 오나요?");
        }));
        refresh();
        if (p.getBoolean("on", false) && Alerts.hasHome(this) && hasLocation()) startWatch();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh(); // 지도에서 돌아오면 저장된 위치를 다시 보여준다
    }

    private Button button(String text, android.view.View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(text);
        x.setTextSize(16);
        x.setGravity(Gravity.CENTER);
        x.setOnClickListener(l);
        return x;
    }

    private void refresh() {
        boolean on = p.getBoolean("on", false);
        status.setText((Alerts.hasHome(this)
                ? String.format(Locale.US, "내릴 곳 저장됨 (%.4f, %.4f)", Double.longBitsToDouble(p.getLong("lat", 0)), Double.longBitsToDouble(p.getLong("lon", 0)))
                : "아직 내릴 곳을 정하지 않았어요") + "\n알림: " + (on ? "켜짐" : "꺼짐")
                + (p.contains("err") ? "\n[오류 기록] " + p.getString("err", "") : ""));
        btnStart.setText("시작 시간: " + hm(p.getInt("start", 18 * 60)));
        btnEnd.setText("끝 시간: " + hm(p.getInt("end", 19 * 60)));
        btnRadius.setText("집 반경: " + p.getInt("radius", 1000) + "m (누르면 바뀜)");
        btnToggle.setText(on ? "알림 끄기" : "② 알림 켜기");
    }

    private static String hm(int m) {
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    private void pickTime(String key) {
        int cur = p.getInt(key, 18 * 60);
        new TimePickerDialog(this, (view, h, m) -> {
            p.edit().putInt(key, h * 60 + m).apply();
            Alerts.schedule(this);
            refresh();
        }, cur / 60, cur % 60, true).show();
    }

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        if (!hasLocation()) need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        // 안드로이드 11 이상은 '항상 허용'을 따로 한 번 더 물어야 한다
        if (hasLocation() && Build.VERSION.SDK_INT >= 29
                && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "위치 허용을 '항상 허용'으로 바꿔 주세요", Toast.LENGTH_LONG).show();
            if (Build.VERSION.SDK_INT >= 30) {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + getPackageName())));
            } else {
                requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ + 1);
            }
        }
    }

    private void saveHome() {
        if (!hasLocation()) {
            askPermissions();
            Toast.makeText(this, "위치 허용 후 다시 눌러 주세요", Toast.LENGTH_SHORT).show();
            return;
        }
        LocationManager lm = getSystemService(LocationManager.class);
        Location best = null;
        try {
            for (String pr : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pr);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException ignored) {
        }
        if (best == null) {
            Toast.makeText(this, "위치를 못 찾았어요. 위치(GPS)를 켜고 지도 앱을 한 번 열어 보세요", Toast.LENGTH_LONG).show();
            return;
        }
        p.edit().putLong("lat", Double.doubleToLongBits(best.getLatitude()))
                .putLong("lon", Double.doubleToLongBits(best.getLongitude())).apply();
        Toast.makeText(this, "집을 저장했어요", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void toggle() {
        if (p.getBoolean("on", false)) {
            p.edit().putBoolean("on", false).apply();
            Alerts.cancel(this);
            stopService(new Intent(this, WatchService.class));
        } else {
            if (!Alerts.hasHome(this)) {
                Toast.makeText(this, "먼저 집을 저장해 주세요", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!hasLocation()) {
                askPermissions();
                return;
            }
            p.edit().putBoolean("on", true).apply();
            startWatch();
        }
        refresh();
    }

    private void startWatch() {
        Alerts.schedule(this); // 시간대가 되면 알아서 시작한다 (지금이 시간대면 몇 초 뒤)
    }
}
