package app.mediascrub;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

enum ScanFiles {
    UNCHANGED("unchanged", "unchanged_report_count", "Files with no supported changes"),
    SKIPPED("skipped", "skipped_report_count", "Skipped files");

    final String table;
    final String countKey;
    final String title;

    ScanFiles(String table, String countKey, String title) {
        this.table = table;
        this.countKey = countKey;
        this.title = title;
    }

    static final String REPORT_ID = "skipped_report_id";

    record Entry(String path, String reason) {}

    static void begin(SQLiteDatabase database) {
        for (ScanFiles group : values()) {
            database.execSQL("CREATE TABLE IF NOT EXISTS latest_" + group.table + "(report_id TEXT, path TEXT, reason TEXT)");
        }
        database.execSQL("CREATE TEMP TABLE pending_files(category TEXT, path TEXT, reason TEXT)");
    }

    void add(SQLiteDatabase database, File root, File file, String reason) {
        String path = root.toPath().relativize(file.toPath()).toString();
        database.execSQL("INSERT INTO pending_files(category, path, reason) VALUES(?, ?, ?)", new Object[]{
            table, path, reason == null || reason.isBlank() ? "This file layout could not be processed." : reason
        });
    }

    static void publish(SQLiteDatabase database, String reportId) {
        database.beginTransaction();
        try {
            for (ScanFiles group : values()) {
                database.execSQL("DELETE FROM latest_" + group.table);
                database.execSQL("INSERT INTO latest_" + group.table + "(report_id, path, reason) " +
                    "SELECT ?, path, reason FROM pending_files WHERE category=? ORDER BY rowid",
                    new Object[]{reportId, group.table});
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    List<Entry> read(Context context, String reportId) {
        List<Entry> result = new ArrayList<>();
        File databaseFile = context.getDatabasePath("scans.db");
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(databaseFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = database.rawQuery("SELECT path, reason FROM latest_" + table + " WHERE report_id=? ORDER BY rowid",
                 new String[]{reportId})) {
            while (cursor.moveToNext()) result.add(new Entry(cursor.getString(0), cursor.getString(1)));
        }
        return result;
    }
}
