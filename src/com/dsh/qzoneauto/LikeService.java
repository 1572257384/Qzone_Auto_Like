package com.dsh.qzoneauto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.IBinder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

public class LikeService extends Service {

    public static final String ACT_ONCE = "once";
    public static final String ACT_STOP = "stop";
    private static final String CH = "qzone";
    private static final int NID = 1001;
    public static final int NID_LOGIN = 1002;

    private final Object lock = new Object();
    private Prefs p;

    @Override
    public void onCreate() {
        super.onCreate();
        p = new Prefs(this);
        createChannel();
        startForeground(NID, notif("准备中"));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (ACT_STOP.equals(action)) {
            p.setEnabled(false);
            KeepAlive.cancelTick(this);
            KeepAlive.cancel(this);
            KeepAlive.releaseWake();
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!p.enabled() && !ACT_ONCE.equals(action)) {
            KeepAlive.cancelTick(this);
            KeepAlive.releaseWake();
            stopSelf();
            return START_STICKY;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                tick();
            }
        }).start();
        return START_STICKY;
    }

    private void tick() {
        synchronized (lock) {
            if (!p.enabled()) {
                stopSelf();
                return;
            }
            if (p.strict()) {
                KeepAlive.holdWake(this);
            } else {
                KeepAlive.releaseWake();
            }
            if (p.wifiOnly() && !isWifi()) {
                p.addLog(time() + "\n仅 Wi-Fi：当前不是 Wi-Fi，跳过本轮");
                State.write(this, p);
                scheduleNext();
                return;
            }

            QzoneClient client = new QzoneClient();
            String log = client.checkOnce(p, p.maxPerRound());
            p.setLastRun(System.currentTimeMillis());
            p.addLog(time() + "\n" + log);
            if (client.authFailed) {
                State.write(this, p);
                handleAuthFailure(this, p);
                stopSelf();
                return;
            }
            p.setNeedLogin(false);
            updateNotif("今日已赞 " + p.today());
            State.write(this, p);
            scheduleNext();
        }
    }

    /** 登录失效：暂停后台 + 通知栏提醒。 */
    public static void handleAuthFailure(Context c, Prefs p) {
        p.setEnabled(false);
        p.setNeedLogin(true);
        KeepAlive.cancelTick(c);
        KeepAlive.releaseWake();
        State.write(c, p);
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Intent open = new Intent(c, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(c, 1, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                b = new Notification.Builder(c, CH);
            } else {
                b = new Notification.Builder(c);
            }
            nm.notify(NID_LOGIN, b
                    .setContentTitle("空间秒赞：登录已过期")
                    .setContentText("请打开 App 重新登录 QQ 空间")
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build());
        } catch (Throwable ignore) {
        }

        // 有保存的账号密码时，后台静默重新登录（用服务里的隐藏 WebView，不启动界面）
        try {
            if (!p.autoLogin()) {
                p.addLog("自动登录跳过：未开启自动登录");
            } else {
                Accounts acc = new Accounts(c);
                String cur = acc.current();
                if (cur == null || cur.isEmpty()) cur = p.accountUin();
                if (cur != null && !cur.isEmpty() && !acc.password(cur).isEmpty()) {
                    boolean overlay = false;
                    try {
                        overlay = android.provider.Settings.canDrawOverlays(c);
                    } catch (Throwable ignore) {
                    }
                    if (overlay) {
                        Intent li = new Intent(c, SilentLoginActivity.class);
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        li.putExtra(SilentLoginActivity.EXTRA_UIN, cur);
                        c.startActivity(li);
                    } else {
                        p.addLog("自动登录跳过：未授予「显示在其他应用上层」权限");
                    }
                } else {
                    p.addLog("自动登录跳过：没有可用的账号或密码");
                }
            }
        } catch (Throwable ignore) {
        }
    }

    private void scheduleNext() {
        if (!p.enabled()) {
            KeepAlive.cancelTick(this);
            KeepAlive.releaseWake();
            stopSelf();
            return;
        }
        int base = p.interval();
        int jitter = p.jitter() ? (new Random().nextInt(Math.max(2, base / 2)) - base / 4) : 0;
        long delay = Math.max(1, base + jitter) * 1000L;
        KeepAlive.scheduleTick(this, delay);
    }

    private boolean isWifi() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CH, "空间秒赞", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification notif(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setContentTitle("空间秒赞")
                .setContentText(text)
                .setContentIntent(pi)
                .setSmallIcon(android.R.drawable.ic_menu_share)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void updateNotif(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        nm.notify(NID, notif(text));
    }

    private String time() {
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
