package com.apples.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

public class FloatingWindowService extends Service implements SensorEventListener {

    private WindowManager windowManager;
    private View bubbleView, sidebarView, windowView, crosshairView;
    private WindowManager.LayoutParams bubbleParams, sidebarParams, windowParams, crosshairParams;
    private DatabaseHelper dbHelper;
    private boolean isWindowOpen = false, isMaximized = false;
    
    private Handler stopwatchHandler = new Handler();
    private long startTime = 0L;
    private boolean isStopwatchRunning = false;
    private int initialX, initialY, initialWidth, initialHeight;
    private float initialTouchX, initialTouchY;

    // Sensor Kompas
    private SensorManager sensorManager;
    private Sensor sensorAccel, sensorMagnet;
    private float[] gravity, geomagnetic;
    private String currentAppType = "";

    // Baterai
    private BroadcastReceiver batteryReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        dbHelper = new DatabaseHelper(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            sensorAccel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            sensorMagnet = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        }
        gravity = new float[9]; geomagnetic = new float[9];
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            startForegroundNotificationSafely();
            setupBubble();
            return START_STICKY;
        }
        try {
            startForegroundNotificationSafely();
            setupBubble();
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void startForegroundNotificationSafely() {
        String channelId = "apples_engine_channel";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(channelId, "Apples Engine", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        Notification notification = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ?
                new Notification.Builder(this, channelId).setContentTitle("Apples Window Manager").setSmallIcon(R.drawable.ic_apple).build() :
                new Notification.Builder(this).setContentTitle("Apples Window Manager").setSmallIcon(R.drawable.ic_apple).build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
    }

    private void setupBubble() {
        if (bubbleView != null) return;
        bubbleView = LayoutInflater.from(this).inflate(R.layout.floating_bubble, null);
        int layoutFlag = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        bubbleParams = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, layoutFlag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = 100; bubbleParams.y = 200;
        try { windowManager.addView(bubbleView, bubbleParams); } catch (Exception e) { stopSelf(); return; }

        bubbleView.setOnTouchListener(new View.OnTouchListener() {
            private boolean isDragging = false;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = bubbleParams.x; initialY = bubbleParams.y;
                        initialTouchX = event.getRawX(); initialTouchY = event.getRawY();
                        isDragging = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(event.getRawX() - initialTouchX) > 10 || Math.abs(event.getRawY() - initialTouchY) > 10) isDragging = true;
                        bubbleParams.x = initialX + (int) (event.getRawX() - initialTouchX);
                        bubbleParams.y = initialY + (int) (event.getRawY() - initialTouchY);
                        try { windowManager.updateViewLayout(bubbleView, bubbleParams); } catch (Exception e) {}
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!isDragging) toggleSidebar(); else snapToEdge();
                        return true;
                }
                return false;
            }
        });
    }

    private void snapToEdge() {
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        if (bubbleParams.x + bubbleView.getWidth() / 2 < screenWidth / 2) bubbleParams.x = 0;
        else bubbleParams.x = screenWidth - bubbleView.getWidth();
        try { windowManager.updateViewLayout(bubbleView, bubbleParams); } catch (Exception e) {}
    }

    private void toggleSidebar() {
        if (sidebarView != null) { 
            try { windowManager.removeView(sidebarView); } catch (Exception e) {}
            sidebarView = null; return; 
        }
        sidebarView = LayoutInflater.from(this).inflate(R.layout.sidebar_menu, null);
        sidebarParams = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        sidebarParams.gravity = Gravity.TOP | Gravity.START;
        sidebarParams.x = Math.min(bubbleParams.x + 100, getResources().getDisplayMetrics().widthPixels - 200);
        sidebarParams.y = bubbleParams.y;
        try { windowManager.addView(sidebarView, sidebarParams); } catch (Exception e) { return; }

        // FITUR DRAG SIDEBAR
        View sidebarHeader = sidebarView.findViewById(R.id.sidebar_header);
        sidebarHeader.setOnTouchListener(new View.OnTouchListener() {
            private int sX, sY; private float tX, tY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        sX = sidebarParams.x; sY = sidebarParams.y;
                        tX = event.getRawX(); tY = event.getRawY(); return true;
                    case MotionEvent.ACTION_MOVE:
                        sidebarParams.x = sX + (int) (event.getRawX() - tX);
                        sidebarParams.y = sY + (int) (event.getRawY() - tY);
                        try { windowManager.updateViewLayout(sidebarView, sidebarParams); } catch (Exception e) {}
                        return true;
                }
                return false;
            }
        });

        sidebarView.findViewById(R.id.btn_sidebar_close).setOnClickListener(v -> toggleSidebar());
        sidebarView.findViewById(R.id.btn_app_calc).setOnClickListener(v -> { toggleSidebar(); openAppWindow("calc"); });
        sidebarView.findViewById(R.id.btn_app_browser).setOnClickListener(v -> { toggleSidebar(); openAppWindow("browser"); });
        sidebarView.findViewById(R.id.btn_app_note).setOnClickListener(v -> { toggleSidebar(); openAppWindow("note"); });
        sidebarView.findViewById(R.id.btn_app_stopwatch).setOnClickListener(v -> { toggleSidebar(); openAppWindow("stopwatch"); });
        sidebarView.findViewById(R.id.btn_app_compass).setOnClickListener(v -> { toggleSidebar(); openAppWindow("compass"); });
        sidebarView.findViewById(R.id.btn_app_battery).setOnClickListener(v -> { toggleSidebar(); openAppWindow("battery"); });
        sidebarView.findViewById(R.id.btn_app_crosshair).setOnClickListener(v -> { 
            toggleSidebar(); 
            if (crosshairView == null) showCrosshair(); else hideCrosshair();
        });
    }

    private void openAppWindow(String appType) {
        if (isWindowOpen) return;
        currentAppType = appType; // Simpan tipe untuk manajemen sensor

        windowView = LayoutInflater.from(this).inflate(R.layout.window_container, null);
        int[] savedState = dbHelper.getWindowState(appType); 
        int w = savedState[0] > 0 ? savedState[0] : 700;
        int h = savedState[1] > 0 ? savedState[1] : 900;
        
        windowParams = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        windowParams.gravity = Gravity.TOP | Gravity.START;
        windowParams.x = 50; windowParams.y = 200;
        try { windowManager.addView(windowView, windowParams); } catch (Exception e) { return; }
        isWindowOpen = true;
        setupWindowControls(appType);

        android.widget.FrameLayout contentArea = windowView.findViewById(R.id.window_content);
        TextView title = windowView.findViewById(R.id.window_title);

        if (appType.equals("calc")) {
            title.setText("Kalkulator"); View v = LayoutInflater.from(this).inflate(R.layout.app_calculator, contentArea, false); contentArea.addView(v); setupCalculatorLogic(v);
        } else if (appType.equals("browser")) {
            title.setText("Mini Browser"); View v = LayoutInflater.from(this).inflate(R.layout.app_browser, contentArea, false); contentArea.addView(v); setupBrowserLogic(v);
        } else if (appType.equals("note")) {
            title.setText("Catatan"); View v = LayoutInflater.from(this).inflate(R.layout.floating_note, contentArea, false); contentArea.addView(v);
        } else if (appType.equals("stopwatch")) {
            title.setText("Stopwatch"); View v = LayoutInflater.from(this).inflate(R.layout.app_stopwatch, contentArea, false); contentArea.addView(v); setupStopwatchLogic(v);
        } else if (appType.equals("compass")) {
            title.setText("Kompas Asli"); View v = LayoutInflater.from(this).inflate(R.layout.app_compass, contentArea, false); contentArea.addView(v); setupCompassLogic();
        } else if (appType.equals("battery")) {
            title.setText("Monitor Baterai"); View v = LayoutInflater.from(this).inflate(R.layout.app_battery, contentArea, false); contentArea.addView(v); setupBatteryLogic();
        }
    }

    // --- LOGIKA KOMPAS (SENSOR) ---
    private void setupCompassLogic() {
        if (sensorManager != null) {
            sensorManager.registerListener(this, sensorAccel, SensorManager.SENSOR_DELAY_UI);
            sensorManager.registerListener(this, sensorMagnet, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (currentAppType.equals("compass") && windowView != null) {
            if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) gravity = event.values.clone();
            if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) geomagnetic = event.values.clone();

            if (gravity != null && geomagnetic != null) {
                float[] R = new float[9]; float[] I = new float[9];
                if (SensorManager.getRotationMatrix(R, I, gravity, geomagnetic)) {
                    float[] orientation = new float[3];
                    SensorManager.getOrientation(R, orientation);
                    float azimuthInDegrees = (float) Math.toDegrees(orientation[0]);
                    if (azimuthInDegrees < 0) azimuthInDegrees += 360;

                    String direction = getDirectionName(azimuthInDegrees);
                    TextView tvDegree = windowView.findViewById(R.id.tv_compass_degree);
                    ImageView imgNeedle = windowView.findViewById(R.id.img_compass_needle);
                    
                    if (tvDegree != null) tvDegree.setText(String.format("%.0f° %s", azimuthInDegrees, direction));
                    if (imgNeedle != null) imgNeedle.setRotation(-azimuthInDegrees);
                }
            }
        }
    }

    private String getDirectionName(float degree) {
        if (degree >= 337.5 || degree < 22.5) return "U (Utara)";
        else if (degree >= 22.5 && degree < 67.5) return "TL (Timur Laut)";
        else if (degree >= 67.5 && degree < 112.5) return "T (Timur)";
        else if (degree >= 112.5 && degree < 157.5) return "TG (Tenggara)";
        else if (degree >= 157.5 && degree < 202.5) return "S (Selatan)";
        else if (degree >= 202.5 && degree < 247.5) return "BD (Barat Daya)";
        else if (degree >= 247.5 && degree < 292.5) return "B (Barat)";
        else return "BL (Barat Laut)";
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    // --- LOGIKA BATERAI ---
    private void setupBatteryLogic() {
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (windowView != null) {
                    int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1);
                    int batteryPct = (int) ((level / (float) scale) * 100);
                    
                    int status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
                    boolean isCharging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL;

                    TextView tvLevel = windowView.findViewById(R.id.tv_battery_level);
                    TextView tvStatus = windowView.findViewById(R.id.tv_battery_status);

                    if (tvLevel != null) {
                        tvLevel.setText(batteryPct + "%");
                        tvLevel.setTextColor(batteryPct > 20 ? Color.parseColor("#4CAF50") : Color.parseColor("#F44336"));
                    }
                    if (tvStatus != null) tvStatus.setText(isCharging ? "Status: Mengisi Daya ⚡" : "Status: Menggunakan Baterai");
                }
            }
        };
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    // --- FUNGSI PENDUKUNG LAINNYA ---
    private void setupWindowControls(final String appType) {
        View header = windowView.findViewById(R.id.window_header);
        TextView btnMinimize = windowView.findViewById(R.id.btn_minimize);
        TextView btnMaximize = windowView.findViewById(R.id.btn_maximize);
        TextView btnClose = windowView.findViewById(R.id.btn_window_close);
        ImageView resizeHandle = windowView.findViewById(R.id.resize_handle);

        btnClose.setOnClickListener(v -> closeWindow(appType));
        btnMaximize.setOnClickListener(v -> { /* Logika Maximize */ });
        btnMinimize.setOnClickListener(v -> { /* Logika Minimize */ });

        header.setOnTouchListener(new View.OnTouchListener() {
            private int initX, initY; private float touchX, touchY;
            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN: initX = windowParams.x; initY = windowParams.y; touchX = event.getRawX(); touchY = event.getRawY(); return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.x = initX + (int) (event.getRawX() - touchX); windowParams.y = initY + (int) (event.getRawY() - touchY);
                        try { windowManager.updateViewLayout(windowView, windowParams); } catch (Exception e) {}
                        return true;
                } return false;
            }
        });

        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            private int initW, initH; private float touchX, touchY;
            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN: initW = windowParams.width; initH = windowParams.height; touchX = event.getRawX(); touchY = event.getRawY(); return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.width = initW + (int) (event.getRawX() - touchX); windowParams.height = initH + (int) (event.getRawY() - touchY);
                        if (windowParams.width < 500) windowParams.width = 500; if (windowParams.height < 400) windowParams.height = 400;
                        try { windowManager.updateViewLayout(windowView, windowParams); } catch (Exception e) {}
                        return true;
                } return false;
            }
        });
    }

    private void showCrosshair() {
        crosshairView = LayoutInflater.from(this).inflate(R.layout.crosshair_overlay, null);
        crosshairParams = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        crosshairParams.gravity = Gravity.CENTER;
        try { windowManager.addView(crosshairView, crosshairParams); } catch (Exception e) {}
    }
    private void hideCrosshair() { if (crosshairView != null) { try { windowManager.removeView(crosshairView); } catch (Exception e) {} crosshairView = null; } }

    private void setupStopwatchLogic(View view) { /* Logika Stopwatch */ }
    private void setupCalculatorLogic(View view) { /* Logika Kalkulator */ }
    private double eval(final String str) { /* Logika Eval */ return 0; }
    private void setupBrowserLogic(View view) { /* Logika Browser */ }

    private void closeWindow(String appType) {
        if (windowView != null) {
            dbHelper.saveWindowState(appType, windowParams.x, windowParams.y, windowParams.width, windowParams.height, isMaximized);
            
            // Matikan sensor jika kompas ditutup
            if (appType.equals("compass") && sensorManager != null) sensorManager.unregisterListener(this);
            // Matikan receiver jika baterai ditutup
            if (appType.equals("battery") && batteryReceiver != null) try { unregisterReceiver(batteryReceiver); } catch (Exception e) {}

            try { windowManager.removeView(windowView); } catch (Exception e) {}
            windowView = null; isWindowOpen = false; isMaximized = false; currentAppType = "";
            stopwatchHandler.removeCallbacksAndMessages(null);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (bubbleView != null) try { windowManager.removeView(bubbleView); } catch (Exception e) {}
        if (sidebarView != null) try { windowManager.removeView(sidebarView); } catch (Exception e) {}
        if (windowView != null) try { windowManager.removeView(windowView); } catch (Exception e) {}
        if (crosshairView != null) try { windowManager.removeView(crosshairView); } catch (Exception e) {}
        if (sensorManager != null) sensorManager.unregisterListener(this);
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
