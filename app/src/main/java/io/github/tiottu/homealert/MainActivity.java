package io.github.tiottu.homealert;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 설정 화면 하나: 켜기/끄기, 내릴 곳(지도), 시간대, 반경, 점검. */
public class MainActivity extends Activity {
    private static final int REQ = 7;
    private static final int[] RADII = {300, 500, 1000, 2000};
    private static final int INDIGO = Color.parseColor("#3949AB");
    private static final int GREEN = Color.parseColor("#2E7D32");
    private static final int GRAY = Color.parseColor("#78849E");
    private static final int INK = Color.parseColor("#1F2A44");

    private SharedPreferences p;
    private float d;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Alerts.prefs(this);
        d = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(INDIGO);
        build();
        if (p.getBoolean("on", false) && Alerts.hasHome(this) && hasLocation()) Alerts.schedule(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build(); // 지도·설정 화면에서 돌아오면 상태를 다시 그린다
    }

    // ---------- 화면 만들기 ----------

    private void build() {
        boolean on = p.getBoolean("on", false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F1F4FA"));

        // 위쪽 띠
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(INDIGO);
        head.setPadding(dp(20), dp(14), dp(20), dp(18));
        head.addView(text("집 도착 알림", 24, Color.WHITE, true));
        head.addView(text("집을 지나치지 않게 알림을 알려드려요", 13, Color.parseColor("#C5CAE9"), false));
        root.addView(head);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(24));

        // 상태 + 켜기/끄기
        LinearLayout st = card();
        TextView state = text(on ? "● 알림 켜짐" : "● 알림 꺼짐", 22, on ? GREEN : GRAY, true);
        st.addView(state);
        st.addView(text(on
                ? "정한 시간 동안만 위치를 확인하고, 집에 가까워지면 크게 알려드려요."
                : "집과 시간을 정한 뒤 켜 주세요.", 14, GRAY, false), topMargin(4));
        if (on && !Alerts.hasBgLocation(this)) {
            TextView warn = text("⚠ 위치가 '항상 허용'이 아니에요. 화면이 꺼지면 위치를 못 받아 알람이 안 울려요. 눌러서 고쳐 주세요.",
                    14, Color.parseColor("#C62828"), true);
            warn.setOnClickListener(v -> openAppSettings());
            st.addView(warn, topMargin(8));
        }
        Button toggle = big(on ? "알림 끄기" : "알림 켜기", on ? GRAY : GREEN, v -> toggle());
        st.addView(toggle, boxLp(-1, 56, 14));
        content.addView(st);

        // 내릴 곳
        LinearLayout home = card();
        home.addView(text("우리 집", 16, INK, true));
        home.addView(text(Alerts.hasHome(this)
                ? String.format(Locale.US, "저장됨  (%.4f, %.4f)", Double.longBitsToDouble(p.getLong("lat", 0)), Double.longBitsToDouble(p.getLong("lon", 0)))
                : "아직 정하지 않았어요", 14, Alerts.hasHome(this) ? INK : Color.parseColor("#C62828"), false), topMargin(4));
        home.addView(big("지도에서 고르기", INDIGO, v -> startActivity(new Intent(this, MapActivity.class))), boxLp(-1, 52, 12));
        home.addView(link("지금 있는 곳을 집으로 저장", v -> saveHome()), boxLp(-1, 44, 4));
        content.addView(home);

        // 시간대
        LinearLayout time = card();
        time.addView(text("알릴 시간대", 16, INK, true));
        time.addView(text("이 시간 동안만 위치를 확인해서 배터리를 아껴요.", 13, GRAY, false), topMargin(2));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(timeBox("시작", p.getInt("start", 18 * 60), "start"), weight());
        row.addView(timeBox("끝", p.getInt("end", 19 * 60), "end"), weight());
        time.addView(row, boxLp(-1, -2, 10));
        content.addView(time);

        // 반경
        LinearLayout rad = card();
        rad.addView(text("얼마나 가까워지면 알릴까요", 16, INK, true));
        rad.addView(text("지하철은 빨라서 넉넉하게(1km 이상) 잡는 게 좋아요.", 13, GRAY, false), topMargin(2));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        int cur = p.getInt("radius", 1000);
        for (int r : RADII) {
            boolean sel = r == cur;
            Button c = chip(r >= 1000 ? (r / 1000) + "km" : r + "m", sel);
            c.setOnClickListener(v -> {
                p.edit().putInt("radius", r).apply();
                build();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
            lp.rightMargin = dp(6);
            chips.addView(c, lp);
        }
        rad.addView(chips, boxLp(-1, -2, 10));
        content.addView(rad);

        // 점검
        LinearLayout chk = card();
        chk.addView(text("알림이 잘 오는지 점검", 16, INK, true));
        addChecks(chk);
        content.addView(chk);

        content.addView(link("소리·진동 시험 알림 보내기", v -> {
            askPermissions();
            Alerts.alert(this, "시험 알림이에요. 소리와 진동이 오나요? 시계에도 오나요?");
            startActivity(new Intent(this, AlarmActivity.class));
        }), boxLp(-1, 48, 4));

        if (p.contains("err")) {
            TextView e = text("[오류 기록] " + p.getString("err", ""), 12, Color.parseColor("#C62828"), false);
            e.setOnClickListener(v -> {
                p.edit().remove("err").apply();
                build();
            });
            content.addView(e, topMargin(8));
            content.addView(text("(누르면 지워져요)", 11, GRAY, false));
        }

        // 최근 동작 기록 (폰 안에만 저장. 좌표는 없고 집까지 거리만)
        LinearLayout lg = card();
        lg.addView(text("최근 동작 기록", 16, INK, true));
        lg.addView(text("알람이 늦거나 안 울렸을 때 원인을 볼 수 있어요. 이 폰 안에만 저장돼요.", 12, GRAY, false), topMargin(2));
        String log = p.getString("log", "");
        TextView lt = text(log.isEmpty() ? "아직 기록이 없어요" : log.trim(), 11, INK, false);
        lt.setTypeface(Typeface.MONOSPACE);
        lt.setTextIsSelectable(true);
        lg.addView(lt, topMargin(8));
        if (!log.isEmpty()) {
            lg.addView(link("기록 지우기", v -> {
                p.edit().remove("log").apply();
                build();
            }), boxLp(-1, 44, 4));
        }
        LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(-1, -2);
        lgp.topMargin = dp(8);
        content.addView(lg, lgp);

        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private void addChecks(LinearLayout box) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean bg = Build.VERSION.SDK_INT < 29
                || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
        check(box, "위치 '항상 허용'", hasLocation() && bg, () -> {
            if (!hasLocation()) askPermissions();
            else openAppSettings();
        });
        check(box, "알림 허용", nm.areNotificationsEnabled(), () -> {
            if (Build.VERSION.SDK_INT >= 33) askPermissions();
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        });
        if (Build.VERSION.SDK_INT >= 34) {
            check(box, "화면 가득 알림 허용", nm.canUseFullScreenIntent(), () ->
                    startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName()))));
        }
        PowerManager pm = getSystemService(PowerManager.class);
        check(box, "배터리 '제한 없음'", pm.isIgnoringBatteryOptimizations(getPackageName()), () -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
            } catch (Throwable e) {
                openAppSettings();
            }
        });
        box.addView(text("스마트워치는 폰의 'Galaxy Wearable' 앱 → 워치 설정 → 알림에서 이 앱을 켜 주세요.", 12, GRAY, false), topMargin(10));
    }

    private void check(LinearLayout box, String label, boolean ok, Runnable fix) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text((ok ? "✓  " : "!  ") + label, 15, ok ? GREEN : Color.parseColor("#C62828"), !ok);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (!ok) {
            Button b = chip("설정", false);
            b.setOnClickListener(v -> fix.run());
            r.addView(b, new LinearLayout.LayoutParams(dp(72), dp(38)));
        }
        box.addView(r, boxLp(-1, ok ? 34 : 46, 4));
    }

    // ---------- 작은 부품들 ----------

    private int dp(int v) {
        return (int) (v * d + 0.5f);
    }

    private LinearLayout.LayoutParams boxLp(int w, int h, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h < 0 ? h : dp(h));
        lp.topMargin = dp(topDp);
        return lp;
    }

    private LinearLayout.LayoutParams topMargin(int topDp) {
        return boxLp(-2, -2, topDp);
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = dp(8);
        return lp;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(16));
        l.setBackground(g);
        l.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    private Drawable rounded(int fill, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null);
    }

    private Button big(String s, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackground(rounded(color, 14, 0));
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        return b;
    }

    private Button link(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(INDIGO);
        b.setBackground(null);
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        return b;
    }

    private Button chip(String s, boolean selected) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setTextColor(selected ? Color.WHITE : INDIGO);
        b.setBackground(rounded(selected ? INDIGO : Color.WHITE, 12, INDIGO));
        b.setStateListAnimator(null);
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private View timeBox(String label, int minutes, String key) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(12), dp(8), dp(12));
        b.setBackground(rounded(Color.parseColor("#EEF1FB"), 14, 0));
        b.addView(text(label, 13, GRAY, false));
        TextView t = text(String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60), 30, INDIGO, true);
        b.addView(t);
        b.setOnClickListener(v -> new TimePickerDialog(this, (view, h, m) -> {
            p.edit().putInt(key, h * 60 + m).apply();
            Alerts.schedule(this);
            build();
        }, minutes / 60, minutes % 60, true).show());
        return b;
    }

    // ---------- 동작 ----------

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void openAppSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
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
        // 안드로이드 11 이상은 '항상 허용'을 설정 화면에서 따로 해야 한다
        if (hasLocation() && Build.VERSION.SDK_INT >= 29
                && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "위치 허용을 '항상 허용'으로 바꿔 주세요", Toast.LENGTH_LONG).show();
            if (Build.VERSION.SDK_INT >= 30) openAppSettings();
            else requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ + 1);
        }
        build();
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
            Toast.makeText(this, "위치를 못 찾았어요. 지도에서 직접 골라 주세요", Toast.LENGTH_LONG).show();
            return;
        }
        p.edit().putLong("lat", Double.doubleToLongBits(best.getLatitude()))
                .putLong("lon", Double.doubleToLongBits(best.getLongitude())).remove("last").apply();
        Alerts.schedule(this);
        Toast.makeText(this, "집을 저장했어요", Toast.LENGTH_SHORT).show();
        build();
    }

    private void toggle() {
        if (p.getBoolean("on", false)) {
            p.edit().putBoolean("on", false).apply();
            Alerts.log(this, "알림 끔");
            Alerts.cancel(this);
            stopService(new Intent(this, WatchService.class));
            AlarmPlayer.stop(this);
        } else {
            if (!Alerts.hasHome(this)) {
                Toast.makeText(this, "먼저 집을 정해 주세요", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!hasLocation()) {
                askPermissions();
                return;
            }
            if (!Alerts.hasBgLocation(this)) {
                // '앱 사용 중에만 허용'이면 화면이 꺼진 동안 위치가 안 와서 알람이 안 울린다 → 켜기 전에 고치게 한다
                new android.app.AlertDialog.Builder(this)
                        .setTitle("위치를 '항상 허용'으로 바꿔 주세요")
                        .setMessage("지금은 '앱 사용 중에만 허용'이라서, 화면이 꺼져 있으면 위치를 받지 못해 집에 도착해도 알람이 울리지 않아요.\n\n"
                                + "설정 화면에서 권한 → 위치 → '항상 허용'을 골라 주세요.")
                        .setPositiveButton("설정 열기", (d, w) -> openAppSettings())
                        .setNegativeButton("닫기", null)
                        .show();
                return;
            }
            p.edit().putBoolean("on", true).remove("err").apply();
            Alerts.log(this, "알림 켬");
            Alerts.schedule(this); // 시간대가 되면 알아서 시작한다 (지금이 시간대면 몇 초 뒤)
        }
        build();
    }
}
