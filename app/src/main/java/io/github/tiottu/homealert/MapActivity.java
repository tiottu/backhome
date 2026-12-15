package io.github.tiottu.homealert;

import android.app.Activity;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.Locale;

/** 지도(OpenStreetMap)에서 눌러서 '내릴 곳'을 정한다. 인터넷은 지도 그림을 받을 때만 쓴다. */
public class MapActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        WebView w = new WebView(this);
        setContentView(w);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setUserAgentString("BackHomeAlert/1.0 (personal Android app)");
        w.addJavascriptInterface(new Bridge(), "Android");
        try (InputStream in = getAssets().open("map.html")) {
            String html = new String(in.readAllBytes(), "UTF-8");
            // 가짜 주소를 기준으로 열어서 지도 서버에 '어느 앱인지' 알려 준다
            w.loadDataWithBaseURL("https://backhome.app/", html, "text/html", "UTF-8", null);
        } catch (Exception e) {
            Toast.makeText(this, "지도를 열 수 없어요: " + e, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private Location lastKnown() {
        try {
            LocationManager lm = getSystemService(LocationManager.class);
            Location best = null;
            for (String pr : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pr);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best;
        } catch (Throwable e) {
            return null;
        }
    }

    private class Bridge {
        /** "위도,경도,확대,저장된집이있나(1/0)" */
        @JavascriptInterface
        public String init() {
            SharedPreferences p = Alerts.prefs(MapActivity.this);
            if (Alerts.hasHome(MapActivity.this)) {
                return String.format(Locale.US, "%f,%f,16,1", Double.longBitsToDouble(p.getLong("lat", 0)),
                        Double.longBitsToDouble(p.getLong("lon", 0)));
            }
            Location l = lastKnown();
            if (l != null) return String.format(Locale.US, "%f,%f,15,0", l.getLatitude(), l.getLongitude());
            return "37.5665,126.9780,12,0"; // 위치를 모르면 서울시청
        }

        @JavascriptInterface
        public int radius() {
            return Alerts.prefs(MapActivity.this).getInt("radius", 1000);
        }

        @JavascriptInterface
        public void setRadius(int r) {
            Alerts.prefs(MapActivity.this).edit().putInt("radius", r).apply();
        }

        @JavascriptInterface
        public String here() {
            Location l = lastKnown();
            return l == null ? "" : String.format(Locale.US, "%f,%f", l.getLatitude(), l.getLongitude());
        }

        @JavascriptInterface
        public void save(double lat, double lon) {
            runOnUiThread(() -> {
                Alerts.prefs(MapActivity.this).edit()
                        .putLong("lat", Double.doubleToLongBits(lat))
                        .putLong("lon", Double.doubleToLongBits(lon))
                        .remove("last").apply();
                Alerts.schedule(MapActivity.this);
                Toast.makeText(MapActivity.this, "내릴 곳을 저장했어요", Toast.LENGTH_SHORT).show();
                finish();
            });
        }
    }
}
