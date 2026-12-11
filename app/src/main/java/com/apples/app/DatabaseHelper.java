package com.apples.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class DatabaseHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "ApplesApp.db";
    private static final int DB_VERSION = 1;

    public DatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // Tabel untuk menyimpan konfigurasi jendela
        db.execSQL("CREATE TABLE window_config (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "window_type TEXT, " +
                "x_pos INTEGER, y_pos INTEGER, " +
                "width INTEGER, height INTEGER, " +
                "is_maximized INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS window_config");
        onCreate(db);
    }

    public void saveWindowState(String type, int x, int y, int w, int h, boolean isMax) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("window_type", type);
        values.put("x_pos", x);
        values.put("y_pos", y);
        values.put("width", w);
        values.put("height", h);
        values.put("is_maximized", isMax ? 1 : 0);

        Cursor cursor = db.rawQuery("SELECT * FROM window_config WHERE window_type=?", new String[]{type});
        if (cursor.getCount() > 0) {
            db.update("window_config", values, "window_type=?", new String[]{type});
        } else {
            db.insert("window_config", null, values);
        }
        cursor.close();
    }
}
