package com.apples.app;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private static final int OVERLAY_REQUEST = 1001;
    private static final int NOTIF_REQUEST = 1002;
    
    private SharedPreferences prefs;
    private Switch switchAutoStart;
    private Spinner spinnerColor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("ApplesPrefs", MODE_PRIVATE);
        
        switchAutoStart = findViewById(R.id.switch_autostart);
        spinnerColor = findViewById(R.id.spinner_color);
        Button startBtn = findViewById(R.id.btn_start);

        // Setup Spinner Warna
        String[] colors = {"Merah", "Biru", "Hijau", "Hitam"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, colors);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerColor.setAdapter(adapter);

        // Load data tersimpan
        switchAutoStart.setChecked(prefs.getBoolean("autostart", false));
        spinnerColor.setSelection(prefs.getInt("color", 0));

        startBtn.setOnClickListener(v -> {
            // Simpan pengaturan
            prefs.edit()
                .putBoolean("autostart", switchAutoStart.isChecked())
                .putInt("color", spinnerColor.getSelectedItemPosition())
                .apply();

            checkPermissionsAndStart();
        });
    }

    private void checkPermissionsAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, OVERLAY_REQUEST);
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIF_REQUEST);
                return;
            }
        }
        startBubbleService();
    }

    private void startBubbleService() {
        Intent serviceIntent = new Intent(this, FloatingWindowService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
        Toast.makeText(this, "Pengaturan disimpan & Bubble diaktifkan!", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OVERLAY_REQUEST) checkPermissionsAndStart();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIF_REQUEST) checkPermissionsAndStart();
    }
}
