package io.github.tiottu.homealert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 핸드폰을 다시 켜면 알람만 다시 걸어 둔다 (위치 확인은 시간대가 될 때 시작한다). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        // 보안: 다른 앱이 보낸 가짜 신호는 무시하고, 진짜 재부팅 신호에만 반응한다
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        Alerts.schedule(c);
    }
}
