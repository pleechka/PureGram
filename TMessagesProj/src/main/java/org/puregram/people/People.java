package org.puregram.people;

import static org.puregram.core.PureStrings.get;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import org.puregram.core.Files;
import org.puregram.core.PureDb;
import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class People {

    static final int NAME = 0;
    static final int USERNAME = 1;
    static final int PHOTO = 2;
    static final int PHONE = 3;

    private static final int LIMIT = 200;
    private static final int FLICKER = 600;

    public static final class Change {
        public final int kind;
        public final String old;
        public final String fresh;
        int date;
        boolean own;

        Change(int kind, String old, String fresh) {
            this.kind = kind;
            this.old = old;
            this.fresh = fresh;
        }

        public String text() {
            if (kind == PHOTO) {
                return get(fresh.isEmpty() ? "people.change.photoRemoved" : "people.change.photo");
            }
            final String key = kind == NAME ? "people.change.name" : kind == USERNAME ? "people.change.username" : "people.change.phone";
            return get(key, "old", shown(kind, old), "new", shown(kind, fresh));
        }
    }

    public static final class Person {
        public final long userId;
        public final ArrayList<Change> changes = new ArrayList<>();
        public String note = "";

        Person(long userId) {
            this.userId = userId;
        }
    }

    private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, String>> notes = new ConcurrentHashMap<>();

    private People() {
    }

    static String shown(int kind, String value) {
        if (value.isEmpty()) {
            return get("people.change.none");
        }
        return kind == USERNAME ? "@" + value : kind == PHONE ? PhoneFormat.getInstance().format("+" + value) : value;
    }

    public static void onAccountStarted(int account) {
        final long self = UserConfig.getInstance(account).getClientUserId();
        Utilities.globalQueue.postRunnable(() -> {
            final PureDb pure = PureDb.ofUser(self);
            if (pure == null) {
                return;
            }
            final ConcurrentHashMap<Long, String> loaded = notes(self);
            try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT user_id, note FROM notes", null)) {
                while (cursor.moveToNext()) {
                    loaded.putIfAbsent(cursor.getLong(0), cursor.getString(1));
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    private static ConcurrentHashMap<Long, String> notes(long self) {
        ConcurrentHashMap<Long, String> result = notes.get(self);
        if (result == null) {
            final ConcurrentHashMap<Long, String> created = new ConcurrentHashMap<>();
            result = notes.putIfAbsent(self, created);
            if (result == null) {
                result = created;
            }
        }
        return result;
    }

    public static String note(int account, long userId) {
        final String note = notes(UserConfig.getInstance(account).getClientUserId()).get(userId);
        return note == null ? "" : note;
    }

    static void setNote(int account, long userId, String note) {
        final long self = UserConfig.getInstance(account).getClientUserId();
        if (note.isEmpty()) {
            notes(self).remove(userId);
        } else {
            notes(self).put(userId, note);
        }
        Utilities.globalQueue.postRunnable(() -> {
            final PureDb pure = PureDb.ofUser(self);
            if (pure == null) {
                return;
            }
            try {
                if (note.isEmpty()) {
                    pure.getWritableDatabase().delete("notes", "user_id = " + userId, null);
                } else {
                    final ContentValues values = new ContentValues();
                    values.put("user_id", userId);
                    values.put("note", note);
                    pure.getWritableDatabase().insertWithOnConflict("notes", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    public static void onStored(int account, TLRPC.User user) {
        if (user == null || user.min || user.bot || user.deleted || user.self || !PeopleSettings.records.get()) {
            return;
        }
        final TLRPC.User previous = stored(account, user);
        if (previous == null || previous.min || previous.bot) {
            return;
        }
        final ArrayList<Change> changes = new ArrayList<>();
        final String oldName = UserObject.getUserName(previous).trim();
        final String newName = UserObject.getUserName(user).trim();
        if (!oldName.isEmpty() && !oldName.equals(newName) && !previous.deleted) {
            changes.add(new Change(NAME, oldName, newName));
        }
        final String oldUsername = text(UserObject.getPublicUsername(previous));
        final String newUsername = text(UserObject.getPublicUsername(user));
        if (!oldUsername.equals(newUsername)) {
            changes.add(new Change(USERNAME, oldUsername, newUsername));
        }
        if (!TextUtils.isEmpty(previous.phone) && !TextUtils.isEmpty(user.phone) && !previous.phone.equals(user.phone)) {
            changes.add(new Change(PHONE, previous.phone, user.phone));
        }
        final String oldPhoto = photoId(previous);
        final String newPhoto = photoId(user);
        final boolean photoChanged = oldPhoto != null && newPhoto != null && !oldPhoto.equals(newPhoto);
        if (photoChanged) {
            changes.add(new Change(PHOTO, oldPhoto, newPhoto));
        }
        if (changes.isEmpty()) {
            return;
        }
        final int now = (int) (System.currentTimeMillis() / 1000);
        for (Change change : changes) {
            change.date = now;
            change.own = change.kind == NAME && user.contact;
        }
        Utilities.globalQueue.postRunnable(() -> {
            add(account, user.id, changes);
            if (photoChanged) {
                if (!oldPhoto.isEmpty()) {
                    keepPhoto(account, previous, oldPhoto);
                }
                if (!newPhoto.isEmpty()) {
                    loadPhoto(account, user, newPhoto);
                }
            }
        });
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String photoId(TLRPC.User user) {
        if (user.photo == null || user.photo instanceof TLRPC.TL_userProfilePhotoEmpty) {
            return "";
        }
        return user.photo.personal || user.photo.photo_id == 0 ? null : String.valueOf(user.photo.photo_id);
    }

    private static TLRPC.User stored(int account, TLRPC.User user) {
        SQLiteCursor cursor = null;
        try {
            cursor = MessagesStorage.getInstance(account).getDatabase().queryFinalized("SELECT data FROM users WHERE uid = " + user.id + (user.contact ? "" : " AND EXISTS(SELECT did FROM dialogs WHERE did = " + user.id + ")"));
            if (cursor.next()) {
                final NativeByteBuffer data = cursor.byteBufferValue(0);
                if (data != null) {
                    final TLRPC.User result = TLRPC.User.TLdeserialize(data, data.readInt32(false), false);
                    data.reuse();
                    return result;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        return null;
    }

    private static void add(int account, long userId, ArrayList<Change> changes) {
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return;
        }
        try {
            final SQLiteDatabase db = pure.getWritableDatabase();
            for (Change change : changes) {
                long flicker = 0;
                try (Cursor cursor = db.rawQuery("SELECT id, date, old, new FROM people WHERE user_id = " + userId + " AND kind = " + change.kind + " ORDER BY id DESC LIMIT 1", null)) {
                    if (cursor.moveToNext() && change.date - cursor.getInt(1) < FLICKER && change.fresh.equals(cursor.getString(2)) && change.old.equals(cursor.getString(3))) {
                        flicker = cursor.getLong(0);
                    }
                }
                if (flicker != 0) {
                    db.delete("people", "id = " + flicker, null);
                    continue;
                }
                final ContentValues values = new ContentValues();
                values.put("user_id", userId);
                values.put("kind", change.kind);
                values.put("date", change.date);
                values.put("old", change.old);
                values.put("new", change.fresh);
                values.put("own", change.own ? 1 : 0);
                db.insert("people", null, values);
            }
            db.execSQL("DELETE FROM people WHERE user_id = " + userId + " AND id NOT IN(SELECT id FROM people WHERE user_id = " + userId + " ORDER BY id DESC LIMIT " + LIMIT + ")");
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    static Person person(int account, long userId) {
        final ArrayList<Person> people = query(account, "user_id = " + userId);
        final Person person = people.isEmpty() ? new Person(userId) : people.get(0);
        person.note = note(account, userId);
        return person;
    }

    static ArrayList<Person> all(int account) {
        final ArrayList<Person> result = query(account, "1");
        final HashMap<Long, Person> known = new HashMap<>();
        for (Person person : result) {
            person.note = note(account, person.userId);
            known.put(person.userId, person);
        }
        for (long userId : notes(UserConfig.getInstance(account).getClientUserId()).keySet()) {
            if (!known.containsKey(userId)) {
                final Person person = new Person(userId);
                person.note = note(account, userId);
                result.add(person);
            }
        }
        return result;
    }

    static ArrayList<Person> changed(int account, long from, long to) {
        final ArrayList<Person> result = query(account, "date BETWEEN " + from + " AND " + to + " AND own = 0");
        for (Person person : result) {
            final ArrayList<Change> summary = new ArrayList<>();
            for (int kind : new int[]{NAME, USERNAME, PHONE, PHOTO}) {
                Change first = null;
                Change last = null;
                for (Change change : person.changes) {
                    if (change.kind == kind) {
                        last = last == null ? change : last;
                        first = change;
                    }
                }
                if (first != null && !first.old.equals(last.fresh)) {
                    summary.add(new Change(kind, first.old, last.fresh));
                }
            }
            person.changes.clear();
            person.changes.addAll(summary);
        }
        final ArrayList<Person> changed = new ArrayList<>();
        for (Person person : result) {
            if (!person.changes.isEmpty()) {
                changed.add(person);
            }
        }
        return changed;
    }

    private static ArrayList<Person> query(int account, String where) {
        final ArrayList<Person> result = new ArrayList<>();
        final HashMap<Long, Person> known = new HashMap<>();
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return result;
        }
        try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT user_id, kind, date, old, new, own FROM people WHERE " + where + " ORDER BY id DESC", null)) {
            while (cursor.moveToNext()) {
                final long userId = cursor.getLong(0);
                Person person = known.get(userId);
                if (person == null) {
                    known.put(userId, person = new Person(userId));
                    result.add(person);
                }
                final Change change = new Change(cursor.getInt(1), cursor.getString(3), cursor.getString(4));
                change.date = cursor.getInt(2);
                change.own = cursor.getInt(5) != 0;
                person.changes.add(change);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    static void clear(int account, long userId, Runnable done) {
        Utilities.globalQueue.postRunnable(() -> {
            final PureDb pure = PureDb.of(account);
            if (pure != null) {
                try {
                    pure.getWritableDatabase().delete("people", userId == 0 ? null : "user_id = " + userId, null);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            final File[] files = directory(account).listFiles();
            if (files != null) {
                for (File file : files) {
                    if (userId == 0 || file.getName().startsWith(userId + "_")) {
                        file.delete();
                    }
                }
            }
            AndroidUtilities.runOnUIThread(done);
        });
    }

    private static File directory(int account) {
        return new File(Files.directory("people"), String.valueOf(UserConfig.getInstance(account).getClientUserId()));
    }

    static File photo(int account, long userId, String photoId) {
        return new File(directory(account), userId + "_" + photoId + ".jpg");
    }

    private static void keepPhoto(int account, TLRPC.User user, String photoId) {
        final File target = photo(account, user.id, photoId);
        if (target.exists()) {
            return;
        }
        for (TLRPC.FileLocation location : new TLRPC.FileLocation[]{user.photo.photo_big, user.photo.photo_small}) {
            if (location == null) {
                continue;
            }
            final File source = FileLoader.getInstance(account).getPathToAttach(location, "jpg", true);
            if (source != null && source.exists()) {
                copy(source, target);
                return;
            }
        }
    }

    private static void copy(File source, File target) {
        target.getParentFile().mkdirs();
        final File part = new File(target.getPath() + ".part");
        try (FileInputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(part)) {
            Files.copy(input, output);
        } catch (Exception e) {
            FileLog.e(e);
            part.delete();
            return;
        }
        part.renameTo(target);
    }

    private static void loadPhoto(int account, TLRPC.User user, String photoId) {
        if (!ApplicationLoader.isNetworkOnline()) {
            return;
        }
        final ImageLocation location = ImageLocation.getForUser(user, ImageLocation.TYPE_BIG);
        if (location == null || location.location == null) {
            return;
        }
        final String name = FileLoader.getAttachFileName(location.location, "jpg");
        AndroidUtilities.runOnUIThread(() -> {
            final NotificationCenter center = NotificationCenter.getInstance(account);
            final NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
            final Runnable stop = () -> {
                center.removeObserver(observer[0], NotificationCenter.fileLoaded);
                center.removeObserver(observer[0], NotificationCenter.fileLoadFailed);
            };
            observer[0] = (id, current, args) -> {
                if (!name.equals(args[0])) {
                    return;
                }
                AndroidUtilities.cancelRunOnUIThread(stop);
                AndroidUtilities.runOnUIThread(stop);
                if (id == NotificationCenter.fileLoaded) {
                    Utilities.globalQueue.postRunnable(() -> keepPhoto(account, user, photoId));
                }
            };
            center.addObserver(observer[0], NotificationCenter.fileLoaded);
            center.addObserver(observer[0], NotificationCenter.fileLoadFailed);
            AndroidUtilities.runOnUIThread(stop, 60000);
            FileLoader.getInstance(account).loadFile(location, user, "jpg", FileLoader.PRIORITY_LOW, 1);
        });
    }

    static String describe(Collection<Change> changes) {
        final ArrayList<String> parts = new ArrayList<>();
        for (Change change : changes) {
            parts.add(change.text());
        }
        return TextUtils.join(" · ", parts);
    }
}
