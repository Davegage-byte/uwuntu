package net.edvhabeth.ambilight;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.util.Log;

public final class AmbilightApplication extends Application implements Application.ActivityLifecycleCallbacks {
    @Override public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }
    private boolean isMain(Activity a) {
        return a.getClass().getName().equals("net.edvhabeth.ambilight.MainActivity");
    }
    @Override public void onActivityResumed(Activity a) {
        if (!isMain(a)) return;
        try {
            Intent i=new Intent(this, AmbilightForegroundService.class);
            if (Build.VERSION.SDK_INT>=26) startForegroundService(i);
            else startService(i);
        } catch (RuntimeException e) {
            Log.e("AmbilightKeepAlive","Foreground service start failed",e);
        }
    }
    @Override public void onActivityDestroyed(Activity a) {
        if (isMain(a) && !a.isChangingConfigurations())
            stopService(new Intent(this, AmbilightForegroundService.class));
    }
    @Override public void onActivityCreated(Activity a,Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityPaused(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b) {}
}
