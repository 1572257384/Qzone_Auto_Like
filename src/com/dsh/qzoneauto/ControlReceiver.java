package com.dsh.qzoneauto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** 接收 KSU WebUI 发来的控制命令。 */
public class ControlReceiver extends BroadcastReceiver {

    public static final String ACTION = "com.dsh.qzoneauto.CMD";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String cmd = intent.getStringExtra("cmd");
        if (cmd == null) return;

        Prefs p = new Prefs(context);
        try {
            switch (cmd) {
                case "start":
                    p.setEnabled(true);
                    p.setNeedLogin(false);
                    startService(context, null);
                    break;
                case "stop":
                    p.setEnabled(false);
                    context.stopService(new Intent(context, LikeService.class));
                    break;
                case "like":
                    p.setEnabled(true);
                    startService(context, LikeService.ACT_ONCE);
                    break;
                case "interval":
                    p.setInterval(intent.getIntExtra("value", p.interval()));
                    break;
                case "max":
                    p.setMaxPerRound(intent.getIntExtra("value", p.maxPerRound()));
                    break;
                case "jitter":
                    p.setJitter(intent.getBooleanExtra("value", p.jitter()));
                    break;
                case "wifi":
                    p.setWifiOnly(intent.getBooleanExtra("value", p.wifiOnly()));
                    break;
                case "showname":
                    p.setShowName(intent.getBooleanExtra("value", p.showName()));
                    break;
                case "clearliked":
                    p.clearLiked();
                    break;
                case "clearrecords":
                    p.clearRecords();
                    break;
                default:
                    break;
            }
        } catch (Throwable ignore) {
        }
        State.write(context, p);
    }

    private void startService(Context c, String action) {
        Intent i = new Intent(c, LikeService.class);
        if (action != null) i.setAction(action);
        if (Build.VERSION.SDK_INT >= 26) {
            c.startForegroundService(i);
        } else {
            c.startService(i);
        }
    }
}
