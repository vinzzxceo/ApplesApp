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
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

public class FloatingBubbleService extends Service {

    private WindowManager windowManager;
    private View bubbleView, menuView, noteView;
    private WindowManager.LayoutParams bubbleParams, menuParams, noteParams;
    private boolean isMenuOpen = false, isNoteOpen = false;

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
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
        bubbleParams.x = 100;
        bubbleParams.y = 200;

        windowManager.addView(bubbleView, bubbleParams);

        bubbleView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private boolean isDragging = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = bubbleParams.x;
                        initialY = bubbleParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        isDragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - initialTouchX;
                        float dy = event.getRawY() - initialTouchY;
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isDragging = true;
                        
                        bubbleParams.x = initialX + (int) dx;
                        bubbleParams.y = initialY + (int) dy;
                        windowManager.updateViewLayout(bubbleView, bubbleParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!isDragging) {
                            toggleMenu();
                        } else {
                            snapToEdge(); // Fitur Snap to Edge
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void snapToEdge() {
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int bubbleWidth = bubbleView.getWidth();
        if (bubbleParams.x + bubbleWidth / 2 < screenWidth / 2) {
            bubbleParams.x = 0; // Tempel Kiri
        } else {
            bubbleParams.x = screenWidth - bubbleWidth; // Tempel Kanan
        }
        windowManager.updateViewLayout(bubbleView, bubbleParams);
    }

    private void toggleMenu() {
        if (isMenuOpen) { closeMenu(); } else { openMenu(); }
    }

    private void openMenu() {
        menuView = LayoutInflater.from(this).inflate(R.layout.floating_menu, null);
        menuParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);

        menuParams.gravity = Gravity.TOP | Gravity.START;
        menuParams.x = Math.min(bubbleParams.x + 150, getResources().getDisplayMetrics().widthPixels - 300);
        menuParams.y = bubbleParams.y;

        windowManager.addView(menuView, menuParams);
        isMenuOpen = true;

        menuView.findViewById(R.id.btn_close).setOnClickListener(v -> stopSelf());
        menuView.findViewById(R.id.btn_note).setOnClickListener(v -> openNote());
    }

    private void closeMenu() {
        if (menuView != null) { windowManager.removeView(menuView); menuView = null; isMenuOpen = false; }
    }

    private void openNote() {
        closeMenu();
        noteView = LayoutInflater.from(this).inflate(R.layout.floating_note, null);
        // Gunakan FLAG_ALT_FOCUSABLE_IM agar keyboard bisa muncul
        noteParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, PixelFormat.TRANSLUCENT);

        noteParams.gravity = Gravity.CENTER;
        windowManager.addView(noteView, noteParams);
        isNoteOpen = true;

        EditText etNote = noteView.findViewById(R.id.et_note);
        Button btnSave = noteView.findViewById(R.id.btn_save_note);

        btnSave.setOnClickListener(v -> {
            String note = etNote.getText().toString();
            if(!note.isEmpty()) {
                Toast.makeText(this, "Catatan disimpan: " + note, Toast.LENGTH_SHORT).show();
            }
            closeNote();
        });
    }

    private void closeNote() {
        if (noteView != null) { windowManager.removeView(noteView); noteView = null; isNoteOpen = false; }
    }

    private void startForegroundNotification() {
        String channelId = "apples_channel";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    channelId, "Apples Service", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }

        Notification notification = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ?
                new Notification.Builder(this, channelId).setContentTitle("Apples App Pro").setSmallIcon(R.drawable.ic_apple).build() :
                new Notification.Builder(this).setContentTitle("Apples App Pro").setSmallIcon(R.drawable.ic_apple).build();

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
        closeMenu();
        closeNote();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
