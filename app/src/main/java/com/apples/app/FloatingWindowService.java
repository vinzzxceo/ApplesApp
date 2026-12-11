package com.apples.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.graphics.Color;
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

public class FloatingWindowService extends Service {

    private WindowManager windowManager;
    private View bubbleView, sidebarView, windowView, crosshairView;
    private WindowManager.LayoutParams bubbleParams, sidebarParams, windowParams, crosshairParams;
    private DatabaseHelper dbHelper;
    private boolean isWindowOpen = false, isMaximized = false;
    
    // Untuk fitur Stopwatch
    private Handler stopwatchHandler = new Handler();
    private long startTime = 0L;
    private boolean isStopwatchRunning = false;

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        dbHelper = new DatabaseHelper(this);
        startForegroundNotification();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        setupBubble();
    }

    private void setupBubble() {
        bubbleView = LayoutInflater.from(this).inflate(R.layout.floating_bubble, null);
        int layoutFlag = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ?
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;

        bubbleParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = 100; bubbleParams.y = 200;
        windowManager.addView(bubbleView, bubbleParams);

        bubbleView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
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
                        windowManager.updateViewLayout(bubbleView, bubbleParams); return true;
                    case MotionEvent.ACTION_UP:
                        if (!isDragging) toggleSidebar();
                        else snapToEdge();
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
        windowManager.updateViewLayout(bubbleView, bubbleParams);
    }

    private void toggleSidebar() {
        if (sidebarView != null) { windowManager.removeView(sidebarView); sidebarView = null; return; }

        sidebarView = LayoutInflater.from(this).inflate(R.layout.sidebar_menu, null);
        sidebarParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        sidebarParams.gravity = Gravity.TOP | Gravity.START;
        sidebarParams.x = Math.min(bubbleParams.x + 100, getResources().getDisplayMetrics().widthPixels - 200);
        sidebarParams.y = bubbleParams.y;
        windowManager.addView(sidebarView, sidebarParams);

        sidebarView.findViewById(R.id.btn_sidebar_close).setOnClickListener(v -> toggleSidebar());
        sidebarView.findViewById(R.id.btn_app_calc).setOnClickListener(v -> { toggleSidebar(); openAppWindow("calc"); });
        sidebarView.findViewById(R.id.btn_app_browser).setOnClickListener(v -> { toggleSidebar(); openAppWindow("browser"); });
        sidebarView.findViewById(R.id.btn_app_note).setOnClickListener(v -> { toggleSidebar(); openAppWindow("note"); });
        sidebarView.findViewById(R.id.btn_app_stopwatch).setOnClickListener(v -> { toggleSidebar(); openAppWindow("stopwatch"); });
        
        // Fitur Crosshair
        sidebarView.findViewById(R.id.btn_app_crosshair).setOnClickListener(v -> { 
            toggleSidebar(); 
            if (crosshairView == null) showCrosshair(); else hideCrosshair();
        });
    }

    // --- FITUR CROSSHAIR ---
    private void showCrosshair() {
        crosshairView = LayoutInflater.from(this).inflate(R.layout.crosshair_overlay, null);
        crosshairParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                // NOT_TOUCHABLE agar tidak mengganggu game, NOT_FOCUSABLE agar tidak mengambil keyboard
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);

        crosshairParams.gravity = Gravity.CENTER; // Muncul di tengah layar
        windowManager.addView(crosshairView, crosshairParams);
    }

    private void hideCrosshair() {
        if (crosshairView != null) { windowManager.removeView(crosshairView); crosshairView = null; }
    }

    // --- BUKA JENDELA APLIKASI ---
    private void openAppWindow(String appType) {
        if (isWindowOpen) return;

        windowView = LayoutInflater.from(this).inflate(R.layout.window_container, null);
        
        // Ambil ukuran dari Database (jika ada)
        int[] savedState = dbHelper.getWindowState(appType); 
        int w = savedState[0] > 0 ? savedState[0] : 700;
        int h = savedState[1] > 0 ? savedState[1] : 900;
        
        windowParams = new WindowManager.LayoutParams(
                w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        windowParams.gravity = Gravity.TOP | Gravity.START;
        windowParams.x = 50; windowParams.y = 200;

        windowManager.addView(windowView, windowParams);
        isWindowOpen = true;
        setupWindowControls(appType);

        android.widget.FrameLayout contentArea = windowView.findViewById(R.id.window_content);
        TextView title = windowView.findViewById(R.id.window_title);

        if (appType.equals("calc")) {
            title.setText("Kalkulator");
            View v = LayoutInflater.from(this).inflate(R.layout.app_calculator, contentArea, false);
            contentArea.addView(v); setupCalculatorLogic(v);
        } else if (appType.equals("browser")) {
            title.setText("Mini Browser");
            View v = LayoutInflater.from(this).inflate(R.layout.app_browser, contentArea, false);
            contentArea.addView(v); setupBrowserLogic(v);
        } else if (appType.equals("note")) {
            title.setText("Catatan");
            View v = LayoutInflater.from(this).inflate(R.layout.floating_note, contentArea, false);
            contentArea.addView(v);
        } else if (appType.equals("stopwatch")) {
            title.setText("Stopwatch");
            View v = LayoutInflater.from(this).inflate(R.layout.app_stopwatch, contentArea, false);
            contentArea.addView(v); setupStopwatchLogic(v);
        }
    }

    private void setupWindowControls(final String appType) {
        View header = windowView.findViewById(R.id.window_header);
        TextView btnMinimize = windowView.findViewById(R.id.btn_minimize);
        TextView btnMaximize = windowView.findViewById(R.id.btn_maximize);
        TextView btnClose = windowView.findViewById(R.id.btn_window_close);
        ImageView resizeHandle = windowView.findViewById(R.id.resize_handle);

        btnClose.setOnClickListener(v -> closeWindow(appType));
        btnMaximize.setOnClickListener(v -> { /* Logika Maximize sama seperti sebelumnya */ });
        btnMinimize.setOnClickListener(v -> { /* Logika Minimize sama seperti sebelumnya */ });

        // Drag Logic
        header.setOnTouchListener(new View.OnTouchListener() {
            private int initX, initY; private float touchX, touchY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initX = windowParams.x; initY = windowParams.y;
                        touchX = event.getRawX(); touchY = event.getRawY(); return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.x = initX + (int) (event.getRawX() - touchX);
                        windowParams.y = initY + (int) (event.getRawY() - touchY);
                        windowManager.updateViewLayout(windowView, windowParams); return true;
                }
                return false;
            }
        });

        // Resize Logic
        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            private int initW, initH; private float touchX, touchY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initW = windowParams.width; initH = windowParams.height;
                        touchX = event.getRawX(); touchY = event.getRawY(); return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.width = initW + (int) (event.getRawX() - touchX);
                        windowParams.height = initH + (int) (event.getRawY() - touchY);
                        if (windowParams.width < 500) windowParams.width = 500;
                        if (windowParams.height < 400) windowParams.height = 400;
                        windowManager.updateViewLayout(windowView, windowParams); return true;
                }
                return false;
            }
        });
    }

    // --- LOGIKA STOPWATCH ---
    private void setupStopwatchLogic(View view) {
        TextView tvTime = view.findViewById(R.id.tv_stopwatch_time);
        Button btnStart = view.findViewById(R.id.btn_stopwatch_start);
        Button btnReset = view.findViewById(R.id.btn_stopwatch_reset);

        btnStart.setOnClickListener(v -> {
            if (!isStopwatchRunning) {
                startTime = SystemClock.elapsedRealtime();
                stopwatchHandler.postDelayed(stopwatchRunnable, 0);
                btnStart.setText("Jeda"); btnStart.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#FF9800")));
                isStopwatchRunning = true;
            } else {
                stopwatchHandler.removeCallbacks(stopwatchRunnable);
                btnStart.setText("Lanjut"); btnStart.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#4CAF50")));
                isStopwatchRunning = false;
            }
        });

        btnReset.setOnClickListener(v -> {
            stopwatchHandler.removeCallbacks(stopwatchRunnable);
            isStopwatchRunning = false;
            tvTime.setText("00:00.00");
            btnStart.setText("Mulai");
        });
    }

    private Runnable stopwatchRunnable = new Runnable() {
        @Override
        public void run() {
            long millis = SystemClock.elapsedRealtime() - startTime;
            int seconds = (int) (millis / 1000);
            int minutes = seconds / 60;
            seconds = seconds % 60;
            int ms = (int) (millis % 1000) / 10;

            String time = String.format("%02d:%02d.%02d", minutes, seconds, ms);
            if (windowView != null) {
                TextView tv = windowView.findViewById(R.id.tv_stopwatch_time);
                if (tv != null) tv.setText(time);
            }
            stopwatchHandler.postDelayed(this, 10);
        }
    };

    // --- FUNGSI PENDUKUNG ---
    private void closeWindow(String appType) {
        if (windowView != null) {
            dbHelper.saveWindowState(appType, windowParams.x, windowParams.y, windowParams.width, windowParams.height, isMaximized);
            windowManager.removeView(windowView);
            windowView = null; isWindowOpen = false; isMaximized = false;
            stopwatchHandler.removeCallbacksAndMessages(null); // Hentikan stopwatch jika jendela ditutup
        }
    }

    private void setupCalculatorLogic(View view) { /* Logika Kalkulator (sama seperti sebelumnya) */ }
    private void setupBrowserLogic(View view) { /* Logika Browser (sama seperti sebelumnya) */ }
    
    private void startForegroundNotification() { /* Notifikasi Foreground (sama seperti sebelumnya) */ }
    @Override public void onDestroy() { super.onDestroy(); /* Hapus semua view */ }
    @Override public IBinder onBind(Intent intent) { return null; }
}
