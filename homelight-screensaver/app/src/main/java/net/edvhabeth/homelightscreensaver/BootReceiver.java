package net.edvhabeth.homelightscreensaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences prefs = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(MainActivity.KEY_ENABLED, false);
        boolean boot = prefs.getBoolean(MainActivity.KEY_BOOT, false);
        if (enabled && boot && Settings.canDrawOverlays(context)) {
            context.startForegroundService(new Intent(context, OverlayService.class));
        }
    }
}
