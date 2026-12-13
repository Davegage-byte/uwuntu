package net.edvhabeth.homelightscreensaver;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class OverlayService extends Service {
    public static final String ACTION_STOP = "net.edvhabeth.homelightscreensaver.STOP";
    public static final String ACTION_REFRESH = "net.edvhabeth.homelightscreensaver.REFRESH";
    public static final String ACTION_TEST = "net.edvhabeth.homelightscreensaver.TEST";

    private static final String CHANNEL_ID = "homelight_screensaver_service";
    private static final int NOTIFICATION_ID = 337;

    private WindowManager windowManager;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private View watcherView;
    private WindowManager.LayoutParams watcherParams;
    private ScreenSaverView saverView;
    private WindowManager.LayoutParams saverParams;
    private PowerManager.WakeLock displayWakeLock;
    private boolean saverVisible;

    private final Runnable showSaverRunnable = this::showScreensaver;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        addTouchWatcher();
        applyKeepAwake();
        resetIdleTimer();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_STOP.equals(action)) {
            prefs.edit().putBoolean(MainActivity.KEY_ENABLED, false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!prefs.getBoolean(MainActivity.KEY_ENABLED, false)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (watcherView == null) addTouchWatcher();
        applyKeepAwake();

        if (ACTION_TEST.equals(action)) {
            showScreensaver();
        } else if (ACTION_REFRESH.equals(action)) {
            if (!saverVisible) resetIdleTimer();
        } else if (!saverVisible) {
            resetIdleTimer();
        }

        return START_STICKY;
    }

    private void addTouchWatcher() {
        if (watcherView != null || !Settings.canDrawOverlays(this)) return;

        watcherView = new View(this);
        watcherView.setBackgroundColor(Color.TRANSPARENT);
        watcherView.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_OUTSIDE || action == MotionEvent.ACTION_DOWN) {
                resetIdleTimer();
            }
            return true;
        });

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (prefs.getBoolean(MainActivity.KEY_KEEP_AWAKE, false)) {
            flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        }

        watcherParams = new WindowManager.LayoutParams(
                2,
                2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT);
        watcherParams.gravity = Gravity.TOP | Gravity.START;
        watcherParams.x = 0;
        watcherParams.y = 0;
        watcherParams.alpha = 0.01f;
        watcherParams.setTitle("HomeLight Touch Watch");

        try {
            windowManager.addView(watcherView, watcherParams);
        } catch (Exception e) {
            watcherView = null;
            watcherParams = null;
            stopSelf();
        }
    }

    private void resetIdleTimer() {
        if (!prefs.getBoolean(MainActivity.KEY_ENABLED, false)) return;
        handler.removeCallbacks(showSaverRunnable);
        if (saverVisible) return;
        long timeoutMs = prefs.getInt(MainActivity.KEY_TIMEOUT_SECONDS, 60) * 1000L;
        handler.postDelayed(showSaverRunnable, timeoutMs);
    }

    private void showScreensaver() {
        handler.removeCallbacks(showSaverRunnable);
        if (saverVisible || !prefs.getBoolean(MainActivity.KEY_ENABLED, false)) return;
        if (!Settings.canDrawOverlays(this)) return;

        saverView = new ScreenSaverView();
        saverView.setClickable(true);
        saverView.setOnTouchListener((v, event) -> {
            // A tap on the visible media clock toggles progress; other touches wake as before.
            return ((ScreenSaverView)v).handleSaverTouch(event);
        });

        // Focusable, damit dieses Overlay-Fenster die Systemleisten in den Immersive-Modus schalten kann.
        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_FULLSCREEN;
        if (prefs.getBoolean(MainActivity.KEY_KEEP_AWAKE, false)) {
            flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        }

        saverParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.OPAQUE);
        saverParams.gravity = Gravity.TOP | Gravity.START;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            saverParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        saverParams.setTitle("HomeLight Screensaver");

        saverView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        try {
            windowManager.addView(saverView, saverParams);
            saverVisible = true;

            // Android 11+: zusätzlich die moderne Insets-API verwenden.
            saverView.post(() -> {
                if (android.os.Build.VERSION.SDK_INT >= 30 && saverView != null) {
                    WindowInsetsController controller = saverView.getWindowInsetsController();
                    if (controller != null) {
                        controller.setSystemBarsBehavior(
                                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                        controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    }
                }
            });
        } catch (Exception e) {
            saverView = null;
            saverParams = null;
            saverVisible = false;
        }
    }

    private void hideScreensaver() {
        if (!saverVisible) return;
        try {
            if (saverView != null) windowManager.removeView(saverView);
        } catch (Exception ignored) { }
        saverView = null;
        saverParams = null;
        saverVisible = false;
        resetIdleTimer();
    }

    @SuppressWarnings("deprecation")
    private void applyKeepAwake() {
        boolean keepAwake = prefs.getBoolean(MainActivity.KEY_KEEP_AWAKE, false);

        if (keepAwake) {
            if (displayWakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                displayWakeLock = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ON_AFTER_RELEASE,
                        "HomeLightScreensaver:Display");
                displayWakeLock.setReferenceCounted(false);
            }
            if (!displayWakeLock.isHeld()) displayWakeLock.acquire();
        } else if (displayWakeLock != null && displayWakeLock.isHeld()) {
            displayWakeLock.release();
        }

        if (watcherView != null && watcherParams != null) {
            if (keepAwake) watcherParams.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            else watcherParams.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            try { windowManager.updateViewLayout(watcherView, watcherParams); } catch (Exception ignored) { }
        }
        if (saverView != null && saverParams != null) {
            if (keepAwake) saverParams.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            else saverParams.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            try { windowManager.updateViewLayout(saverView, saverParams); } catch (Exception ignored) { }
        }
    }

    private void createNotificationChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "HomeLight Screensaver",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Hält die Touch-Erkennung und den Screensaver aktiv");
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 10, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 11, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("HomeLight Screensaver aktiv")
                .setContentText("Touch-Wächter läuft")
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "Ausschalten",
                        stopPi).build())
                .build();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            if (saverView != null) windowManager.removeView(saverView);
        } catch (Exception ignored) { }
        try {
            if (watcherView != null) windowManager.removeView(watcherView);
        } catch (Exception ignored) { }
        saverView = null;
        watcherView = null;
        saverVisible = false;

        if (displayWakeLock != null && displayWakeLock.isHeld()) {
            displayWakeLock.release();
        }
        displayWakeLock = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private class ScreenSaverView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private JellyfinDisplay media;
        private boolean clockGesture, clockTapValid;
        private float touchX,touchY;
        boolean handleSaverTouch(MotionEvent event) {
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN) {
                touchX=event.getX();touchY=event.getY();
                clockGesture=media!=null&&media.isClockHit(touchX,touchY);
                clockTapValid=clockGesture;
            } else if(action==MotionEvent.ACTION_MOVE&&clockGesture) {
                int slop=android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if(Math.hypot(event.getX()-touchX,event.getY()-touchY)>slop)clockTapValid=false;
            } else if(action==MotionEvent.ACTION_POINTER_DOWN&&clockGesture) {
                clockTapValid=false;
            } else if(action==MotionEvent.ACTION_UP) {
                if(clockGesture) {
                    if(clockTapValid&&media!=null&&media.isClockHit(event.getX(),event.getY())) {
                        media.toggleProgress();
                        invalidate();
                    }
                } else handler.post(OverlayService.this::hideScreensaver);
                clockGesture=false;clockTapValid=false;
            } else if(action==MotionEvent.ACTION_CANCEL) {
                if(!clockGesture)handler.post(OverlayService.this::hideScreensaver);
                clockGesture=false;clockTapValid=false;
            }
            return true;
        }
        private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());

        ScreenSaverView() {
            super(OverlayService.this);
            setBackgroundColor(Color.BLACK);
            paint.setColor(Color.rgb(235, 235, 235));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            media = new JellyfinDisplay(prefs);
            media.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (media != null) media.close();
            media = null;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                postInvalidateDelayed(50);
                return;
            }

            String time = timeFormat.format(new Date());
            float density = getResources().getDisplayMetrics().density;
            float textSize = Math.min(w, h) * 0.23f;
            textSize = Math.max(textSize, 72f * density);
            paint.setTextSize(textSize);

            float textWidth = paint.measureText(time);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float margin = 24f * density;

            float minX = margin + textWidth / 2f;
            float maxX = w - margin - textWidth / 2f;
            float minY = margin - fm.ascent;
            float maxY = h - margin - fm.descent;

            if (maxX < minX) { minX = maxX = w / 2f; }
            if (maxY < minY) { minY = maxY = h / 2f; }

            double t = SystemClock.uptimeMillis();
            float sx = (float) ((Math.sin(t / 160000.0) + 1.0) / 2.0);
            float sy = (float) ((Math.sin(t / 211000.0 + 1.37) + 1.0) / 2.0);
            float x = minX + (maxX - minX) * sx;
            float y = minY + (maxY - minY) * sy;

            canvas.drawText(time, x, y, paint);
            long interval=media!=null?media.draw(canvas,w,h):50L;
            postInvalidateDelayed(interval);
        }
    }
}
