package io.github.tiottu.homealert;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 도착하면 화면 가득 크게 뜬다. 소리와 진동은 AlarmPlayer 가 내고, '확인'을 누르면 멈춘다. */
public class AlarmActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#B71C1C"));
        root.setPadding((int) (28 * d), (int) (28 * d), (int) (28 * d), (int) (28 * d));

        TextView icon = new TextView(this);
        icon.setText("🔔");
        icon.setTextSize(72);
        icon.setGravity(Gravity.CENTER);
        root.addView(icon);

        TextView t = new TextView(this);
        t.setText("집에 도착했어요!");
        t.setTextColor(Color.WHITE);
        t.setTextSize(38);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        root.addView(t);

        TextView s = new TextView(this);
        s.setText("지나치지 마세요");
        s.setTextColor(Color.parseColor("#FFCDD2"));
        s.setTextSize(22);
        s.setGravity(Gravity.CENTER);
        root.addView(s);

        Button ok = new Button(this);
        ok.setText("확인 (알람 끄기)");
        ok.setTextSize(22);
        ok.setAllCaps(false);
        ok.setTypeface(Typeface.DEFAULT_BOLD);
        ok.setTextColor(Color.parseColor("#B71C1C"));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(28 * d);
        ok.setBackground(g);
        ok.setOnClickListener(v -> {
            AlarmPlayer.stop(this);
            finish();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) (96 * d));
        lp.topMargin = (int) (48 * d);
        root.addView(ok, lp);
        setContentView(root);

        // 알림 없이 이 화면만 열린 경우에도 울리게 한다
        AlarmPlayer.start(this);
    }
}
