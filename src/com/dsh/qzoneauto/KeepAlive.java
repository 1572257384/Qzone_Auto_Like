package com.dsh.qzoneauto;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

/** 定时调度：用 AlarmManager 唤醒，Doze 下也能按时跑。 */
public final class KeepAlive {

    private static final int REQ_WATCH = 1001;
    private static final int REQ_TICK = 1002;
    public static final String ACTION_WATCH = "com.dsh.qzoneauto.WATCH";
    public static final String ACTION_TICK = "com.dsh.qzoneauto.TICK";

    private static PowerManager.WakeLock wake;

    private KeepAlive() {
    }

    private static PendingIntent pi(Context c, String action, int req) {
        Intent i = new Intent(c, BootReceiver.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    /** 按间隔安排下一次检查。 */
    public static void scheduleTick(Context c, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent p = pi(c, ACTION_TICK, REQ_TICK);
            long at = System.currentTimeMillis() + Math.max(1000L, delayMs);
            if (Build.VERSION.SDK_INT >= 31) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                }
            } else if (Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, at, p);
            }
        } catch (Throwable ignore) {
        }
    }

    public static void cancelTick(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            am.cancel(pi(c, ACTION_TICK, REQ_TICK));
        } catch (Throwable ignore) {
        }
    }

    /** 旧的 15 分钟兜底闹钟。 */
    public static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent p = pi(c, ACTION_WATCH, REQ_WATCH);
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + 15 * 60 * 1000L, 15 * 60 * 1000L, p);
        } catch (Throwable ignore) {
        }
    }

    public static void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            am.cancel(pi(c, ACTION_WATCH, REQ_WATCH));
        } catch (Throwable ignore) {
        }
    }

    /** 严格定时：持一把 PARTIAL_WAKE_LOCK，挡掉 Doze 的挂起。会明显耗电。 */
    public static void holdWake(Context c) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            if (wake == null) {
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "qzoneauto:strict");
                wake.setReferenceCounted(false);
            }
            if (!wake.isHeld()) wake.acquire();
        } catch (Throwable ignore) {
        }
    }

    public static void releaseWake() {
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Throwable ignore) {
        }
    }
}
