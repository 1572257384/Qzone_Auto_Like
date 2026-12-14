package com.dsh.qzoneauto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(action);
        boolean tick = KeepAlive.ACTION_TICK.equals(action);
        boolean watch = KeepAlive.ACTION_WATCH.equals(action);
        if (!boot && !tick && !watch) return;

        Prefs p = new Prefs(context);
        if (!p.enabled()) return;

        if (tick || watch || p.bootStart()) {
            Intent i = new Intent(context, LikeService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
        }
    }
}
