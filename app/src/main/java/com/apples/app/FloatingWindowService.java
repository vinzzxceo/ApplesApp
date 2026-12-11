package com.apples.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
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
    private View bubbleView, sidebarView, windowView;
    private WindowManager.LayoutParams bubbleParams, sidebarParams, windowParams;
    private DatabaseHelper dbHelper;
    private boolean isWindowOpen = false;
    private boolean isMaximized = false;
    private int initialX, initialY, initialWidth, initialHeight;
    private float initialTouchX, initialTouchY;

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        dbHelper = new DatabaseHelper(this);
        startForegroundNotification();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        setupBubble();
    }

    // --- 1. SETUP BUBBLE ---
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

    // --- 2. SETUP SMART SIDEBAR ---
    private void toggleSidebar() {
        if (sidebarView != null) {
            windowManager.removeView(sidebarView);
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

        windowManager.addView(sidebarView, sidebarParams);

        // Aksi Tombol Sidebar
        sidebarView.findViewById(R.id.btn_sidebar_close).setOnClickListener(v -> toggleSidebar());
        sidebarView.findViewById(R.id.btn_app_calc).setOnClickListener(v -> { toggleSidebar(); openAppWindow("calc"); });
        sidebarView.findViewById(R.id.btn_app_browser).setOnClickListener(v -> { toggleSidebar(); openAppWindow("browser"); });
        sidebarView.findViewById(R.id.btn_app_note).setOnClickListener(v -> { toggleSidebar(); openAppWindow("note"); });
    }

    // --- 3. SETUP WINDOW & LOAD MINI APPS ---
    private void openAppWindow(String appType) {
        if (isWindowOpen) return;

        windowView = LayoutInflater.from(this).inflate(R.layout.window_container, null);
        windowParams = new WindowManager.LayoutParams(
                700, 900, // Ukuran default
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);

        windowParams.gravity = Gravity.TOP | Gravity.START;
        windowParams.x = 50; windowParams.y = 200;

        windowManager.addView(windowView, windowParams);
        isWindowOpen = true;

        setupWindowControls();
        
        // Muat Mini App ke dalam window_content
        android.widget.FrameLayout contentArea = windowView.findViewById(R.id.window_content);
        TextView title = windowView.findViewById(R.id.window_title);

        if (appType.equals("calc")) {
            title.setText("Mini Kalkulator");
            View calcView = LayoutInflater.from(this).inflate(R.layout.app_calculator, contentArea, false);
            contentArea.addView(calcView);
            setupCalculatorLogic(calcView);
        } else if (appType.equals("browser")) {
            title.setText("Mini Browser");
            View browserView = LayoutInflater.from(this).inflate(R.layout.app_browser, contentArea, false);
            contentArea.addView(browserView);
            setupBrowserLogic(browserView);
        } else if (appType.equals("note")) {
            title.setText("Catatan Cepat");
            // Menggunakan layout catatan yang sudah ada sebelumnya
            View noteView = LayoutInflater.from(this).inflate(R.layout.floating_note, contentArea, false);
            contentArea.addView(noteView);
        }
    }

    private void setupWindowControls() {
        View header = windowView.findViewById(R.id.window_header);
        TextView btnMinimize = windowView.findViewById(R.id.btn_minimize);
        TextView btnMaximize = windowView.findViewById(R.id.btn_maximize);
        TextView btnClose = windowView.findViewById(R.id.btn_window_close);
        ImageView resizeHandle = windowView.findViewById(R.id.resize_handle);

        btnClose.setOnClickListener(v -> closeWindow());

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
            windowManager.updateViewLayout(windowView, windowParams);
        });

        btnMinimize.setOnClickListener(v -> {
            windowParams.height = 150;
            windowManager.updateViewLayout(windowView, windowParams);
        });

        header.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = windowParams.x; initialY = windowParams.y;
                        initialTouchX = event.getRawX(); initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.x = initialX + (int) (event.getRawX() - initialTouchX);
                        windowParams.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(windowView, windowParams);
                        return true;
                }
                return false;
            }
        });

        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialWidth = windowParams.width; initialHeight = windowParams.height;
                        initialTouchX = event.getRawX(); initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.width = initialWidth + (int) (event.getRawX() - initialTouchX);
                        windowParams.height = initialHeight + (int) (event.getRawY() - initialTouchY);
                        if (windowParams.width < 500) windowParams.width = 500;
                        if (windowParams.height < 400) windowParams.height = 400;
                        windowManager.updateViewLayout(windowView, windowParams);
                        return true;
                }
                return false;
            }
        });
    }

    // --- 4. LOGIKA MINI APPS ---
    
    // A. Kalkulator Asli
    private void setupCalculatorLogic(View view) {
        TextView tvResult = view.findViewById(R.id.tv_calc_result);
        final String[] currentInput = {"0"};
        
        // Kita gunakan OnClickListener manual untuk semua tombol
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
                        try {
                            currentInput[0] = String.valueOf(eval(currentInput[0]));
                        } catch (Exception e) {
                            currentInput[0] = "Error";
                        }
                    } else {
                        if (currentInput[0].equals("0") || currentInput[0].equals("Error")) {
                            currentInput[0] = text;
                        } else {
                            currentInput[0] += text;
                        }
                    }
                    tvResult.setText(currentInput[0]);
                });
            }
        }
    }

    // Fungsi evaluasi matematika sederhana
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
                nextChar();
                double x = parseExpression();
                if (pos < str.length()) throw new RuntimeException("Unexpected: " + (char)ch);
                return x;
            }
            double parseExpression() {
                double x = parseTerm();
                for (;;) {
                    if (eat('+')) x += parseTerm();
                    else if (eat('-')) x -= parseTerm();
                    else return x;
                }
            }
            double parseTerm() {
                double x = parseFactor();
                for (;;) {
                    if (eat('*')) x *= parseFactor();
                    else if (eat('/')) x /= parseFactor();
                    else return x;
                }
            }
            double parseFactor() {
                if (eat('+')) return parseFactor();
                if (eat('-')) return -parseFactor();
                double x;
                int startPos = this.pos;
                if (eat('(')) {
                    x = parseExpression();
                    eat(')');
                } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                    while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                    x = Double.parseDouble(str.substring(startPos, this.pos));
                } else {
                    throw new RuntimeException("Unexpected: " + (char)ch);
                }
                return x;
            }
        }.parse();
    }

    // B. Web Browser Asli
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

    private void closeWindow() {
        if (windowView != null) {
            windowManager.removeView(windowView);
            windowView = null;
            isWindowOpen = false;
            isMaximized = false;
        }
    }

    private void startForegroundNotification() {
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

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (bubbleView != null) windowManager.removeView(bubbleView);
        if (sidebarView != null) windowManager.removeView(sidebarView);
        if (windowView != null) windowManager.removeView(windowView);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
