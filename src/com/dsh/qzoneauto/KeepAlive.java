package com.dsh.qzoneauto;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** 无 root 的保活兜底：定时闹钟拉起服务。 */
public final class KeepAlive {

    private static final long PERIOD = 15 * 60 * 1000L;
    private static final int REQ = 1001;
    public static final String ACTION_WATCH = "com.dsh.qzoneauto.WATCH";

    private KeepAlive() {
    }

    public static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, BootReceiver.class);
            i.setAction(ACTION_WATCH);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, REQ, i, flags);
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + PERIOD, PERIOD, pi);
        } catch (Throwable ignore) {
        }
    }

    public static void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, BootReceiver.class);
            i.setAction(ACTION_WATCH);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, REQ, i, flags);
            am.cancel(pi);
        } catch (Throwable ignore) {
        }
    }
}
