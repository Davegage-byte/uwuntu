package net.edvhabeth.ambilight;
import android.app.*;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

public final class AmbilightForegroundService extends Service {
    private static final String CHANNEL="ambilight_capture";
    private static final int ID=1201;
    @Override public void onCreate() {
        super.onCreate();
        Notification.Builder b;
        if(Build.VERSION.SDK_INT>=26) {
            NotificationManager m=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel c=new NotificationChannel(CHANNEL,"Ambilight Hintergrundbetrieb",NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            m.createNotificationChannel(c);
            b=new Notification.Builder(this,CHANNEL);
        } else b=new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_menu_camera)
         .setContentTitle("Ambilight")
         .setContentText("Hintergrundbetrieb aktiv")
         .setOngoing(true).setOnlyAlertOnce(true)
         .setCategory(Notification.CATEGORY_SERVICE)
         .setShowWhen(false);
        Intent open=getPackageManager().getLeanbackLaunchIntentForPackage(getPackageName());
        if(open==null) open=getPackageManager().getLaunchIntentForPackage(getPackageName());
        if(open!=null) {
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            b.setContentIntent(PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        }
        startForeground(ID,b.build());
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent) {return null;}
    @Override public void onTaskRemoved(Intent rootIntent) {stopSelf();super.onTaskRemoved(rootIntent);}
    @Override public void onDestroy() {stopForeground(true);super.onDestroy();}
}
