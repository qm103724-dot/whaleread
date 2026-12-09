package com.xiaojing.novel;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public class DB extends SQLiteOpenHelper {
    public static class Book {
        public long id; public String title = "", author = "", intro = "", cover = "";
        public int source = -1; public String url = "";
        public int chapterIdx = 0; public String chapterTitle = "";
        public long addedAt = 0; public long lastRead = 0;
        public String type = "web"; // web / local
        public String localPath = "";
    }
    public static class Chapter {
        public int idx; public String title = ""; public String url = "";
        public String content = "";
    }
    public DB(Context c) { super(c, "whaleread.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE books(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, author TEXT, intro TEXT, cover TEXT,"
            + " source INTEGER, url TEXT, chapterIdx INTEGER DEFAULT 0, chapterTitle TEXT, addedAt INTEGER, lastRead INTEGER,"
            + " type TEXT, localPath TEXT)");
        db.execSQL("CREATE TABLE chapters(bookId INTEGER, idx INTEGER, title TEXT, url TEXT, content TEXT,"
            + " PRIMARY KEY(bookId, idx))");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {}

    public long addBook(Book b) {
        ContentValues v = new ContentValues();
        v.put("title", b.title); v.put("author", b.author); v.put("intro", b.intro);
        v.put("cover", b.cover); v.put("source", b.source); v.put("url", b.url);
        v.put("chapterIdx", b.chapterIdx); v.put("chapterTitle", b.chapterTitle);
        v.put("addedAt", System.currentTimeMillis()); v.put("lastRead", 0);
        v.put("type", b.type); v.put("localPath", b.localPath);
        return getWritableDatabase().insert("books", null, v);
    }

    public void updateProgress(long id, int idx, String title) {
        ContentValues v = new ContentValues();
        v.put("chapterIdx", idx); v.put("chapterTitle", title);
        v.put("lastRead", System.currentTimeMillis());
        getWritableDatabase().update("books", v, "id=?", new String[]{String.valueOf(id)});
    }

    public List<Book> books() {
        List<Book> out = new ArrayList<Book>();
        Cursor c = getReadableDatabase().query("books", null, null, null, null, null, "lastRead DESC, addedAt DESC");
        while (c != null && c.moveToNext()) {
            Book b = new Book();
            b.id = c.getLong(0); b.title = s(c,1); b.author = s(c,2); b.intro = s(c,3);
            b.cover = s(c,4); b.source = c.getInt(5); b.url = s(c,6);
            b.chapterIdx = c.getInt(7); b.chapterTitle = s(c,8);
            b.addedAt = c.getLong(9); b.lastRead = c.getLong(10); b.type = s(c,11); b.localPath = s(c,12);
            out.add(b);
        }
        if (c != null) c.close();
        return out;
    }

    public Book book(long id) {
        for (Book b : books()) if (b.id == id) return b;
        return null;
    }

    public void deleteBook(long id) {
        getWritableDatabase().delete("books", "id=?", new String[]{String.valueOf(id)});
        getWritableDatabase().delete("chapters", "bookId=?", new String[]{String.valueOf(id)});
    }

    public void saveChapters(long bookId, List<Chapter> list) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("chapters", "bookId=?", new String[]{String.valueOf(bookId)});
            for (Chapter ch : list) {
                ContentValues v = new ContentValues();
                v.put("bookId", bookId); v.put("idx", ch.idx); v.put("title", ch.title);
                v.put("url", ch.url); v.put("content", ch.content);
                db.insert("chapters", null, v);
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    public List<Chapter> chapters(long bookId) {
        List<Chapter> out = new ArrayList<Chapter>();
        Cursor c = getReadableDatabase().query("chapters", null, "bookId=?",
            new String[]{String.valueOf(bookId)}, null, null, "idx ASC");
        while (c != null && c.moveToNext()) {
            Chapter ch = new Chapter();
            ch.idx = c.getInt(1); ch.title = s(c,2); ch.url = s(c,3); ch.content = s(c,4);
            out.add(ch);
        }
        if (c != null) c.close();
        return out;
    }

    public void saveContent(long bookId, int idx, String content) {
        ContentValues v = new ContentValues();
        v.put("content", content);
        getWritableDatabase().update("chapters", v, "bookId=? AND idx=?",
            new String[]{String.valueOf(bookId), String.valueOf(idx)});
    }

    private String s(Cursor c, int i) { return c.getString(i) == null ? "" : c.getString(i); }
}
