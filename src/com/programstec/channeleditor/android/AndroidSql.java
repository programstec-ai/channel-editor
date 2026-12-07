package com.programstec.channeleditor.android;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.programstec.channeleditor.core.Sql;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** SQLite on the phone for the box editors. */
public class AndroidSql implements Sql {
    private final SQLiteDatabase db;

    public AndroidSql(File file) {
        db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
    }

    public List<String[]> query(String sql, String... args) {
        List<String[]> out = new ArrayList<String[]>();
        Cursor c = db.rawQuery(sql, args);
        try {
            while (c.moveToNext()) {
                String[] row = new String[c.getColumnCount()];
                for (int i = 0; i < row.length; i++) row[i] = c.isNull(i) ? null : c.getString(i);
                out.add(row);
            }
        } finally {
            c.close();
        }
        return out;
    }

    public int update(String sql, String... args) {
        db.execSQL(sql, args);
        return 0;
    }

    public void close() {
        db.close();
    }
}
