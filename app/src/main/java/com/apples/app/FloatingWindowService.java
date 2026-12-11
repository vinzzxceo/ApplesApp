package com.apples.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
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

public class FloatingWindowService extends Service {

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

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        dbHelper = new DatabaseHelper(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Tangani Intent Null agar tidak crash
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
            NotificationChannel channel = new NotificationChannel(
                    channelId, "Apples Engine", NotificationManager.IMPORTANCE_LOW);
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
        int layoutFlag = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ?
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;

        bubbleParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = 100; bubbleParams.y = 200;
        
        try {
            windowManager.addView(bubbleView, bubbleParams);
        } catch (Exception e) {
            stopSelf();
            return;
        }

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
        try { windowManager.updateViewLayout(bubbleView, bubbleParams); } catch (Exception e) {}
    }

    private void toggleSidebar() {
        if (sidebarView != null) { 
            try { windowManager.removeView(sidebarView); } catch (Exception e) {}
            sidebarView = null; 
            return; 
        }

        sidebarView = LayoutInflater.from(this).inflate(R.layout.sidebar_menu, null);
        sidebarParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        sidebarParams.gravity = Gravity.TOP | Gravity.START;
        sidebarParams.x = Math.min(bubbleParams.x + 100, getResources().getDisplayMetrics().widthPixels - 200);
        sidebarParams.y = bubbleParams.y;
        
        try { windowManager.addView(sidebarView, sidebarParams); } catch (Exception e) { return; }

        sidebarView.findViewById(R.id.btn_sidebar_close).setOnClickListener(v -> toggleSidebar());
        sidebarView.findViewById(R.id.btn_app_calc).setOnClickListener(v -> { toggleSidebar(); openAppWindow("calc"); });
        sidebarView.findViewById(R.id.btn_app_browser).setOnClickListener(v -> { toggleSidebar(); openAppWindow("browser"); });
        sidebarView.findViewById(R.id.btn_app_note).setOnClickListener(v -> { toggleSidebar(); openAppWindow("note"); });
        sidebarView.findViewById(R.id.btn_app_stopwatch).setOnClickListener(v -> { toggleSidebar(); openAppWindow("stopwatch"); });
        sidebarView.findViewById(R.id.btn_app_crosshair).setOnClickListener(v -> { 
            toggleSidebar(); 
            if (crosshairView == null) showCrosshair(); else hideCrosshair();
        });
    }

    private void showCrosshair() {
        crosshairView = LayoutInflater.from(this).inflate(R.layout.crosshair_overlay, null);
        crosshairParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        crosshairParams.gravity = Gravity.CENTER;
        try { windowManager.addView(crosshairView, crosshairParams); } catch (Exception e) {}
    }

    private void hideCrosshair() {
        if (crosshairView != null) { 
            try { windowManager.removeView(crosshairView); } catch (Exception e) {}
            crosshairView = null; 
        }
    }

    private void openAppWindow(String appType) {
        if (isWindowOpen) return;

        windowView = LayoutInflater.from(this).inflate(R.layout.window_container, null);
        
        int[] savedState = dbHelper.getWindowState(appType); 
        int w = savedState[0] > 0 ? savedState[0] : 700;
        int h = savedState[1] > 0 ? savedState[1] : 900;
        
        windowParams = new WindowManager.LayoutParams(
                w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        windowParams.gravity = Gravity.TOP | Gravity.START;
        windowParams.x = 50; windowParams.y = 200;

        try { windowManager.addView(windowView, windowParams); } catch (Exception e) { return; }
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
        
        btnMaximize.setOnClickListener(v -> {
            if (!isMaximized) {
                initialWidth = windowParams.width; initialHeight = windowParams.height;
                windowParams.width = WindowManager.LayoutParams.MATCH_PARENT;
                windowParams.height = WindowManager.LayoutParams.MATCH_PARENT;
                windowParams.x = 0; windowParams.y = 0;
                isMaximized = true;
            } else {
                windowParams.width = initialWidth; windowParams.height = initialHeight;
                windowParams.x = 100; windowParams.y = 300;
                isMaximized = false;
            }
            try { windowManager.updateViewLayout(windowView, windowParams); } catch (Exception e) {}
        });

        btnMinimize.setOnClickListener(v -> {
            windowParams.height = 150;
            try { windowManager.updateViewLayout(windowView, windowParams); } catch (Exception e) {}
        });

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
                        try { windowManager.updateViewLayout(windowView, windowParams); } catch (Exception e) {}
                        return true;
                }
                return false;
            }
        });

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
                        try { windowManager.updateViewLayout(windowView, windowParams); } catch (Exception e) {}
                        return true;
                }
                return false;
            }
        });
    }

    private void setupStopwatchLogic(View view) {
        TextView tvTime = view.findViewById(R.id.tv_stopwatch_time);
        Button btnStart = view.findViewById(R.id.btn_stopwatch_start);
        Button btnReset = view.findViewById(R.id.btn_stopwatch_reset);

        btnStart.setOnClickListener(v -> {
            if (!isStopwatchRunning) {
                startTime = SystemClock.elapsedRealtime();
                stopwatchHandler.postDelayed(stopwatchRunnable, 0);
                btnStart.setText("Jeda"); 
                btnStart.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#FF9800")));
                isStopwatchRunning = true;
            } else {
                stopwatchHandler.removeCallbacks(stopwatchRunnable);
                btnStart.setText("Lanjut"); 
                btnStart.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#4CAF50")));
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

    private void setupCalculatorLogic(View view) {
        TextView tvResult = view.findViewById(R.id.tv_calc_result);
        final String[] currentInput = {"0"};
        android.widget.GridLayout grid = (android.widget.GridLayout) view;
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            if (child instanceof Button) {
                Button btn = (Button) child;
                btn.setOnClickListener(v -> {
                    String text = btn.getText().toString();
                    if (text.equals("C")) {
                        currentInput[0] = "0";
                    } else if (text.equals("=")) {
                        try { currentInput[0] = String.valueOf(eval(currentInput[0])); } 
                        catch (Exception e) { currentInput[0] = "Error"; }
                    } else {
                        if (currentInput[0].equals("0") || currentInput[0].equals("Error")) currentInput[0] = text;
                        else currentInput[0] += text;
                    }
                    tvResult.setText(currentInput[0]);
                });
            }
        }
    }

    private double eval(final String str) {
        return new Object() {
            int pos = -1, ch;
            void nextChar() { ch = (++pos < str.length()) ? str.charAt(pos) : -1; }
            boolean eat(int charToEat) {
                while (ch == ' ') nextChar();
                if (ch == charToEat) { nextChar(); return true; }
                return false;
            }
            double parse() {
                nextChar(); double x = parseExpression();
                if (pos < str.length()) throw new RuntimeException("Unexpected: " + (char)ch);
                return x;
            }
            double parseExpression() {
                double x = parseTerm();
                for (;;) { if (eat('+')) x += parseTerm(); else if (eat('-')) x -= parseTerm(); else return x; }
            }
            double parseTerm() {
                double x = parseFactor();
                for (;;) { if (eat('*')) x *= parseFactor(); else if (eat('/')) x /= parseFactor(); else return x; }
            }
            double parseFactor() {
                if (eat('+')) return parseFactor(); if (eat('-')) return -parseFactor();
                double x; int startPos = this.pos;
                if (eat('(')) { x = parseExpression(); eat(')'); } 
                else if ((ch >= '0' && ch <= '9') || ch == '.') {
                    while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                    x = Double.parseDouble(str.substring(startPos, this.pos));
                } else throw new RuntimeException("Unexpected: " + (char)ch);
                return x;
            }
        }.parse();
    }

    private void setupBrowserLogic(View view) {
        WebView webView = view.findViewById(R.id.webview);
        EditText etUrl = view.findViewById(R.id.et_browser_url);
        Button btnGo = view.findViewById(R.id.btn_browser_go);

        webView.getSettings().setJavaScriptEnabled(true);
        webView.setWebViewClient(new WebViewClient());
        webView.loadUrl("https://www.google.com");

        btnGo.setOnClickListener(v -> {
            String url = etUrl.getText().toString();
            if (!url.startsWith("http")) url = "https://" + url;
            webView.loadUrl(url);
        });
    }

    private void closeWindow(String appType) {
        if (windowView != null) {
            dbHelper.saveWindowState(appType, windowParams.x, windowParams.y, windowParams.width, windowParams.height, isMaximized);
            try { windowManager.removeView(windowView); } catch (Exception e) {}
            windowView = null; isWindowOpen = false; isMaximized = false;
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
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
