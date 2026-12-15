package io.github.tiottu.homealert;

import android.app.Activity;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebViewClient;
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
        // 보안: 폰 안의 파일·데이터에 접근하지 않고, 웹의 위치 요청도 받지 않는다
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        // 데이터 절약: 한 번 받은 지도 그림은 폰에 저장된 것을 먼저 쓰고, 없을 때만 받는다
        s.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
        // 보안: 앱에 든 지도 페이지 말고 다른 페이지로는 절대 이동하지 않는다
        // (다른 페이지가 열리면 앱 기능(Android.*)에 손댈 수 있기 때문)
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return true;
            }
        });
        w.addJavascriptInterface(new Bridge(), "Android");
        try (InputStream in = getAssets().open("map.html")) {
            String html = new String(in.readAllBytes(), "UTF-8");
            // 기준 주소는 남의 도메인이 아닌, 이 저장소 주인의 주소로 둔다 (지도 서버에 '어느 앱인지' 알려 주는 용도)
            w.loadDataWithBaseURL("https://tiottu.github.io/backhome/", html, "text/html", "UTF-8", null);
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
            // 화면에 있는 값(300m~2km)만 받는다
            if (r != 300 && r != 500 && r != 1000 && r != 2000) return;
            Alerts.prefs(MapActivity.this).edit().putInt("radius", r).apply();
        }

        @JavascriptInterface
        public String here() {
            Location l = lastKnown();
            return l == null ? "" : String.format(Locale.US, "%f,%f", l.getLatitude(), l.getLongitude());
        }

        @JavascriptInterface
        public void save(double lat, double lon) {
            // 지구 위의 좌표가 아니면 저장하지 않는다
            if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) return;
            runOnUiThread(() -> {
                Alerts.prefs(MapActivity.this).edit()
                        .putLong("lat", Double.doubleToLongBits(lat))
                        .putLong("lon", Double.doubleToLongBits(lon))
                        .remove("last").apply();
                Alerts.schedule(MapActivity.this);
                Toast.makeText(MapActivity.this, "집을 저장했어요", Toast.LENGTH_SHORT).show();
                finish();
            });
        }
    }
}
