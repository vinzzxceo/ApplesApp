package com.apples.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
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
import android.widget.Toast;

public class FloatingWindowService extends Service {

    private WindowManager windowManager;
    private View bubbleView, sidebarView, windowView, crosshairView;
    private WindowManager.LayoutParams bubbleParams, sidebarParams, windowParams, crosshairParams;
    private DatabaseHelper dbHelper;
    private boolean isWindowOpen = false, isMaximized = false;
    private Handler stopwatchHandler = new Handler();
    private long startTime = 0L;
    private boolean isStopwatchRunning = false;

    @Override
    public void onCreate() {
        super.onCreate();
        // 1. Cek Izin Overlay dengan aman
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        dbHelper = new DatabaseHelper(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 2. Tangani Intent Null (Penyebab utama crash saat service di-restart sistem)
        if (intent == null) {
            startForegroundNotificationSafely();
            setupBubble();
            return START_STICKY;
        }

        // 3. Jalankan Notifikasi Foreground dengan aman
        try {
            startForegroundNotificationSafely();
            setupBubble();
        } catch (Exception e) {
            // Jika gagal (misal karena batasan Android 12+), hentikan service dengan anggun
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
            // Android 14+ wajib menyertakan tipe foreground service
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
    }

    private void setupBubble() {
        if (bubbleView != null) return; // Jangan buat duplikat jika sudah ada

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
            stopSelf(); // Hentikan service jika gagal menambahkan view (misal izin dicabut)
            return;
        }

        // ... (Sisa logika bubble touch listener tetap sama seperti sebelumnya)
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

    // ... (Fungsi snapToEdge, toggleSidebar, showCrosshair, openAppWindow, setupWindowControls, setupStopwatchLogic, closeWindow tetap sama seperti sebelumnya, pastikan tidak ada perubahan)
    // ... (Salin sisa kode dari file sebelumnya ke sini)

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
