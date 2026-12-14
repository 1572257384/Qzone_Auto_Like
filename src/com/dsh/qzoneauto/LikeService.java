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
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

public class LikeService extends Service {

    public static final String ACT_ONCE = "once";
    public static final String ACT_STOP = "stop";
    private static final String CH = "qzone";
    private static final int NID = 1001;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Prefs p;
    private boolean looping;

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    tick();
                }
            }).start();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        p = new Prefs(this);
        createChannel();
        startForeground(NID, notif("准备中", 0));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (ACT_STOP.equals(action)) {
            p.setEnabled(false);
            KeepAlive.cancel(this);
            looping = false;
            h.removeCallbacks(loop);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACT_ONCE.equals(action)) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    tick();
                }
            }).start();
            return START_STICKY;
        }

        if (!looping) {
            looping = true;
            KeepAlive.schedule(this);
            loop.run();
        }
        return START_STICKY;
    }

    /** 这里在后台线程执行。 */
    private void tick() {
        if (!p.enabled()) {
            stopSelf();
            return;
        }
        if (p.wifiOnly() && !isWifi()) {
            p.setLog(time() + "\n仅 Wi-Fi：当前不是 Wi-Fi，跳过本轮");
            updateNotif("等待 Wi-Fi", p.today());
            scheduleNext();
            return;
        }

        QzoneClient client = new QzoneClient();
        String log = client.checkOnce(p, p.maxPerRound());
        p.setLastRun(System.currentTimeMillis());
        p.setLog(time() + "\n" + log);
        updateNotif("今日已赞 " + p.today(), p.today());
        State.write(this, p);
        scheduleNext();
    }

    private void scheduleNext() {
        if (!p.enabled()) {
            stopSelf();
            return;
        }
        int base = p.interval();
        int jitter = p.jitter() ? (new Random().nextInt(Math.max(2, base / 2)) - base / 4) : 0;
        long delay = Math.max(1, base + jitter) * 1000L;
        h.postDelayed(loop, delay);
    }

    private boolean isWifi() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        if (Build.VERSION.SDK_INT >= 23) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        }
        NetworkInfo ni = cm.getActiveNetworkInfo();
        return ni != null && ni.getType() == ConnectivityManager.TYPE_WIFI;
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

    private Notification notif(String text, int today) {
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

    private void updateNotif(String text, int today) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        nm.notify(NID, notif(text, today));
    }

    private String time() {
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        looping = false;
        h.removeCallbacks(loop);
        super.onDestroy();
    }
}
