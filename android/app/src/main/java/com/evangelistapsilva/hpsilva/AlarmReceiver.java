package com.evangelistapsilva.hpsilva;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Disparado pelo sistema na hora exata em que a contagem termina, mesmo com o app fechado. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(Timer.NOTIF_RUN);
        Timer.state = "done";
        Timer.remaining = 0;
        if (!MainActivity.visible) {
            Timer.alarmFired = true;
            Timer.alarmNotif(c);
            Mini.flash();
        }
    }
}
