package io.github.nowstart.towerbot.data;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import java.io.File;

public final class RecordStore {
    static final int VERSION = 1;
    private static final String SCHEMA = "CREATE TABLE records (request_id TEXT PRIMARY KEY NOT NULL,"
            + " body TEXT NOT NULL, created INTEGER NOT NULL)";
    private final File file;

    public RecordStore(File file) { this.file = file; }

    private SQLiteDatabase open() {
        // Never let Android's default corruption handler remove the user's file.
        boolean fresh = !file.exists();
        SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                fresh ? SQLiteDatabase.CREATE_IF_NECESSARY : SQLiteDatabase.OPEN_READWRITE,
                corrupt -> {});
        try {
            if (fresh) {
                db.beginTransaction();
                try {
                    db.execSQL(SCHEMA);
                    db.setVersion(VERSION);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
            try (Cursor c = db.rawQuery("SELECT sql FROM sqlite_master WHERE type='table' AND name='records'", null)) {
                if (db.getVersion() != VERSION || !c.moveToFirst() || !SCHEMA.equals(c.getString(0))) {
                    throw new SQLiteException("Unsupported schema");
                }
            }
            return db;
        } catch (RuntimeException failure) {
            db.close();
            throw failure;
        }
    }

    public String latest() {
        try (SQLiteDatabase db = open();
             Cursor c = db.rawQuery("SELECT body FROM records ORDER BY rowid DESC LIMIT 1", null)) {
            return c.moveToFirst() ? c.getString(0) : "";
        }
    }

    public boolean save(String id, String body) {
        try (SQLiteDatabase db = open()) {
            db.beginTransaction();
            try {
                try (Cursor c = db.rawQuery("SELECT body FROM records WHERE request_id=?", new String[]{id})) {
                    if (c.moveToFirst()) return body.equals(c.getString(0));
                }
                db.execSQL("INSERT INTO records VALUES (?,?,?)", new Object[]{id, body, System.currentTimeMillis()});
                db.setTransactionSuccessful();
                return true;
            } finally {
                db.endTransaction();
            }
        }
    }
}
