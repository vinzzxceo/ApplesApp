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
import android.widget.ImageView;
import android.widget.TextView;

public class FloatingWindowService extends Service {

    private WindowManager windowManager;
    private View bubbleView, windowView;
    private WindowManager.LayoutParams bubbleParams, windowParams;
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
                        if (!isDragging) openWindow();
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

    private void openWindow() {
        if (isWindowOpen) return;

        windowView = LayoutInflater.from(this).inflate(R.layout.window_container, null);
        windowParams = new WindowManager.LayoutParams(
                600, 800, // Ukuran default
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, // Agar keyboard tidak otomatis muncul
                PixelFormat.TRANSLUCENT);

        windowParams.gravity = Gravity.TOP | Gravity.START;
        windowParams.x = 100; windowParams.y = 300;

        windowManager.addView(windowView, windowParams);
        isWindowOpen = true;

        setupWindowControls();
    }

    private void setupWindowControls() {
        View header = windowView.findViewById(R.id.window_header);
        TextView btnMinimize = windowView.findViewById(R.id.btn_minimize);
        TextView btnMaximize = windowView.findViewById(R.id.btn_maximize);
        TextView btnClose = windowView.findViewById(R.id.btn_window_close);
        ImageView resizeHandle = windowView.findViewById(R.id.resize_handle);

        // 1. Fitur Close
        btnClose.setOnClickListener(v -> closeWindow());

        // 2. Fitur Maximize / Restore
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

        // 3. Fitur Minimize (Mengecilkan jendela jadi header saja)
        btnMinimize.setOnClickListener(v -> {
            windowParams.height = 150; // Hanya menyisakan title bar
            windowManager.updateViewLayout(windowView, windowParams);
        });

        // 4. Fitur Drag pada Header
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

        // 5. Fitur Resize (Tarik pojok kanan bawah)
        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialWidth = windowParams.width;
                        initialHeight = windowParams.height;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        windowParams.width = initialWidth + (int) (event.getRawX() - initialTouchX);
                        windowParams.height = initialHeight + (int) (event.getRawY() - initialTouchY);
                        // Batasi ukuran minimum
                        if (windowParams.width < 400) windowParams.width = 400;
                        if (windowParams.height < 300) windowParams.height = 300;
                        windowManager.updateViewLayout(windowView, windowParams);
                        return true;
                }
                return false;
            }
        });
    }

    private void closeWindow() {
        if (windowView != null) {
            // Simpan state ke database sebelum ditutup
            dbHelper.saveWindowState("main_window", windowParams.x, windowParams.y, windowParams.width, windowParams.height, isMaximized);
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
        if (windowView != null) windowManager.removeView(windowView);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
