package com.privacydisplay.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

public class PrivacyService extends Service implements
        SharedPreferences.OnSharedPreferenceChangeListener,
        SensorEventListener {

    public static final String ACTION_START = "com.privacydisplay.app.START";
    public static final String ACTION_STOP = "com.privacydisplay.app.STOP";
    public static final String ACTION_CYCLE_MODE = "com.privacydisplay.app.CYCLE_MODE";
    public static final String ACTION_REFRESH = "com.privacydisplay.app.REFRESH";
    public static final String ACTION_STATE_CHANGED = "com.privacydisplay.app.STATE_CHANGED";

    private static final String CHANNEL_ID = "privacy_overlay_channel";
    private static final int NOTIF_ID = 1001;

    private static volatile boolean running = false;

    private Prefs prefs;
    private WindowManager windowManager;
    private PrivacyOverlayView overlayView;
    private WindowManager.LayoutParams overlayParams;

    private ImageView bubbleView;
    private WindowManager.LayoutParams bubbleParams;
    private boolean overlayPaused = false;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private boolean screenInteractive = true;
    private float smoothedTilt = 0f;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                screenInteractive = false;
                updateSensorRegistration();
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                screenInteractive = true;
                updateSensorRegistration();
            }
        }
    };

    public static boolean isRunning() {
        return running;
    }

    public static void startOverlay(Context ctx) {
        Intent i = new Intent(ctx, PrivacyService.class);
        i.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(i);
        } else {
            ctx.startService(i);
        }
    }

    public static void stopOverlay(Context ctx) {
        Intent i = new Intent(ctx, PrivacyService.class);
        i.setAction(ACTION_STOP);
        ctx.startService(i);
    }

    public static void notifyRefresh(Context ctx) {
        if (!running) return;
        Intent i = new Intent(ctx, PrivacyService.class);
        i.setAction(ACTION_REFRESH);
        ctx.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }

        createNotificationChannel();
        prefs.raw().registerOnSharedPreferenceChangeListener(this);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, filter);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;

        if (ACTION_STOP.equals(action)) {
            prefs.setEnabled(false);
            removeOverlay();
            removeBubble();
            running = false;
            broadcastState();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_CYCLE_MODE.equals(action)) {
            int next = (prefs.getMode() + 1) % 5;
            prefs.setMode(next);
            if (!running) {
                return START_NOT_STICKY;
            }
            updateNotification();
            applyOverlaySettings();
            broadcastState();
            return START_STICKY;
        }

        if (!Settings.canDrawOverlays(this)) {
            prefs.setEnabled(false);
            running = false;
            broadcastState();
            stopSelf();
            return START_NOT_STICKY;
        }

        promoteForeground();
        running = true;
        overlayPaused = false;
        prefs.setEnabled(true);
        ensureOverlay();
        if (overlayView != null) {
            overlayView.setVisibility(View.VISIBLE);
        }
        applyOverlaySettings();
        syncBubble();
        if (bubbleView != null) {
            bubbleView.setColorFilter(Color.parseColor("#60A5FA"));
            bubbleView.setAlpha(0.86f);
        }
        updateSensorRegistration();
        updateNotification();
        broadcastState();

        return START_STICKY;
    }

    private void promoteForeground() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }
    }

    private float getSafeTouchMaxAlpha() {
        // Android 12+ (API 31+) blocks untrusted touches if TYPE_APPLICATION_OVERLAY window alpha > maxObscuringOpacity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                InputManager im = (InputManager) getSystemService(INPUT_SERVICE);
                if (im != null) {
                    float max = im.getMaximumObscuringOpacityForTouch();
                    return Math.max(0.50f, Math.min(0.79f, max - 0.01f));
                }
            } catch (Throwable ignored) {
            }
        }
        return 0.79f;
    }

    private void ensureOverlay() {
        if (overlayView != null) return;

        overlayView = new PrivacyOverlayView(this);
        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
        );
        overlayParams.gravity = Gravity.TOP | Gravity.START;
        overlayParams.alpha = prefs.isKeepTouchSafe() ? getSafeTouchMaxAlpha() : 1.0f;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            overlayParams.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            overlayParams.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        try {
            windowManager.addView(overlayView, overlayParams);
        } catch (Throwable e) {
            overlayView = null;
        }
    }

    private void applyOverlaySettings() {
        if (overlayView == null || overlayParams == null) return;
        overlayView.applyPrefs(prefs);
        float targetAlpha = prefs.isKeepTouchSafe() ? getSafeTouchMaxAlpha() : 1.0f;
        if (Math.abs(overlayParams.alpha - targetAlpha) > 0.005f) {
            overlayParams.alpha = targetAlpha;
            try {
                windowManager.updateViewLayout(overlayView, overlayParams);
            } catch (Throwable ignored) {
            }
        }
        if (!prefs.isTiltEnabled()) {
            overlayView.setTiltBoost(0f);
        }
    }

    private void removeOverlay() {
        if (overlayView != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Throwable ignored) {
            }
            overlayView = null;
            overlayParams = null;
        }
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private void syncBubble() {
        if (running && prefs.isBubbleEnabled() && Settings.canDrawOverlays(this)) {
            ensureBubble();
        } else {
            removeBubble();
        }
    }

    private void ensureBubble() {
        if (bubbleView != null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = dp(44);
        int defaultX = dm.widthPixels - size - dp(12);
        int defaultY = Math.round(dm.heightPixels * 0.42f);

        bubbleView = new ImageView(this);
        bubbleView.setBackgroundResource(R.drawable.bg_bubble);
        bubbleView.setImageResource(R.drawable.ic_tile_privacy);
        bubbleView.setColorFilter(Color.parseColor("#60A5FA"));
        int pad = dp(10);
        bubbleView.setPadding(pad, pad, pad, pad);
        bubbleView.setAlpha(0.82f);

        bubbleParams = new WindowManager.LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = prefs.getBubbleX(defaultX);
        bubbleParams.y = prefs.getBubbleY(defaultY);

        bubbleView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private long downTime;
            private boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        downTime = System.currentTimeMillis();
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            dragged = true;
                        }
                        if (dragged) {
                            bubbleParams.x = startX + dx;
                            bubbleParams.y = startY + dy;
                            try {
                                windowManager.updateViewLayout(bubbleView, bubbleParams);
                            } catch (Throwable ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!dragged && System.currentTimeMillis() - downTime < 300) {
                            overlayPaused = !overlayPaused;
                            if (overlayView != null) {
                                overlayView.setVisibility(overlayPaused ? View.GONE : View.VISIBLE);
                            }
                            bubbleView.setColorFilter(Color.parseColor(overlayPaused ? "#94A3B8" : "#60A5FA"));
                            bubbleView.setAlpha(overlayPaused ? 0.58f : 0.86f);
                            updateSensorRegistration();
                        } else if (dragged) {
                            prefs.setBubblePos(bubbleParams.x, bubbleParams.y);
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(bubbleView, bubbleParams);
        } catch (Throwable ignored) {
            bubbleView = null;
        }
    }

    private void removeBubble() {
        if (bubbleView != null) {
            try {
                windowManager.removeView(bubbleView);
            } catch (Throwable ignored) {
            }
            bubbleView = null;
            bubbleParams = null;
        }
    }

    private void updateSensorRegistration() {
        if (sensorManager == null || accelerometer == null) return;
        sensorManager.unregisterListener(this);
        if (running && screenInteractive && !overlayPaused && prefs.isTiltEnabled()) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        } else if (overlayView != null) {
            smoothedTilt = 0f;
            overlayView.setTiltBoost(0f);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER || overlayView == null) return;
        // Side tilt magnitude (x-axis acceleration when held upright)
        float ax = Math.abs(event.values[0]);
        // Start darkening smoothly past ~2.2 m/s^2 (~13 degrees), peak at ~6.5 m/s^2 (~40 degrees)
        float target = (ax - 2.2f) / 4.3f;
        target = Math.max(0f, Math.min(1f, target));
        smoothedTilt = smoothedTilt * 0.8f + target * 0.2f;
        overlayView.setTiltBoost(smoothedTilt);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (!running) return;
        if (Prefs.KEY_TILT_ENABLED.equals(key)) {
            updateSensorRegistration();
        } else if (Prefs.KEY_BUBBLE_ENABLED.equals(key)) {
            syncBubble();
        }
        applyOverlaySettings();
        updateNotification();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription(getString(R.string.notif_channel_desc));
            ch.setShowBadge(false);
            ch.setSound(null, null);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, PrivacyService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent modeIntent = new Intent(this, PrivacyService.class);
        modeIntent.setAction(ACTION_CYCLE_MODE);
        PendingIntent modePi = PendingIntent.getService(
                this, 2, modeIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String content = Prefs.getModeLabel(this, prefs.getMode()) + " • " + prefs.getDarkness() + "%";

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tile_privacy)
                .setContentTitle(getString(R.string.notif_title_on))
                .setContentText(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setColor(getColor(R.color.accent_blue))
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(
                        null, getString(R.string.notif_action_mode), modePi).build())
                .addAction(new Notification.Action.Builder(
                        null, getString(R.string.notif_action_stop), stopPi).build())
                .build();
    }

    private void updateNotification() {
        if (!running) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification());
        }
    }

    private void broadcastState() {
        Intent state = new Intent(ACTION_STATE_CHANGED);
        state.setPackage(getPackageName());
        sendBroadcast(state);
        try {
            TileService.requestListeningState(this, new ComponentName(this, PrivacyTileService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        prefs.raw().unregisterOnSharedPreferenceChangeListener(this);
        try {
            unregisterReceiver(screenReceiver);
        } catch (Throwable ignored) {
        }
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        removeOverlay();
        removeBubble();
        broadcastState();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
