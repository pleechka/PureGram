package org.puregram.core;

import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

import java.util.concurrent.ConcurrentHashMap;

public final class PureDb extends SQLiteOpenHelper {

    private static final int VERSION = 2;
    private static final ConcurrentHashMap<Long, PureDb> databases = new ConcurrentHashMap<>();

    public final long userId;

    private PureDb(long userId) {
        super(ApplicationLoader.applicationContext, "puregram_" + userId + ".db", null, VERSION);
        this.userId = userId;
        setWriteAheadLoggingEnabled(true);
    }

    public static PureDb of(int account) {
        return ofUser(UserConfig.getInstance(account).getClientUserId());
    }

    public static PureDb ofUser(long userId) {
        if (userId == 0) {
            return null;
        }
        PureDb db = databases.get(userId);
        if (db == null) {
            synchronized (databases) {
                db = databases.get(userId);
                if (db == null) {
                    databases.put(userId, db = new PureDb(userId));
                }
            }
        }
        return db;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE reads(dialog_id INTEGER, thread_id INTEGER, max_id INTEGER, date INTEGER, local INTEGER, PRIMARY KEY(dialog_id, thread_id))");
        db.execSQL("CREATE TABLE deleted(dialog_id INTEGER, mid INTEGER, topic_id INTEGER, date INTEGER, deleted_date INTEGER, sender_id INTEGER, own INTEGER, kind INTEGER, source INTEGER, text TEXT, search TEXT, data BLOB, media TEXT, PRIMARY KEY(dialog_id, mid))");
        db.execSQL("CREATE INDEX deleted_by_time ON deleted(deleted_date)");
        db.execSQL("CREATE TABLE edits(id INTEGER PRIMARY KEY AUTOINCREMENT, dialog_id INTEGER, mid INTEGER, date INTEGER, saved_date INTEGER, own INTEGER, text TEXT, entities BLOB, media TEXT)");
        db.execSQL("CREATE INDEX edits_by_message ON edits(dialog_id, mid)");
        db.execSQL("CREATE TABLE local_edits(dialog_id INTEGER, mid INTEGER, date INTEGER, text TEXT, PRIMARY KEY(dialog_id, mid))");
        db.execSQL("CREATE TABLE bookmarks(dialog_id INTEGER, mid INTEGER, topic_id INTEGER, date INTEGER, message_date INTEGER, title TEXT, PRIMARY KEY(dialog_id, mid))");
        createPeople(db);
    }

    private static void createPeople(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE people(id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, kind INTEGER, date INTEGER, old TEXT, new TEXT, own INTEGER)");
        db.execSQL("CREATE INDEX people_by_user ON people(user_id, kind)");
        db.execSQL("CREATE TABLE notes(user_id INTEGER PRIMARY KEY, note TEXT)");
        db.execSQL("CREATE TABLE registered(user_id INTEGER PRIMARY KEY, month TEXT, existed INTEGER, checked INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            createPeople(db);
        }
    }
}
