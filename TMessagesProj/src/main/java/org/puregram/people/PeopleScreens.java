package org.puregram.people;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import org.puregram.core.Peers;
import org.puregram.security.ChatLock;
import org.puregram.spy.Edits;
import org.puregram.spy.Kept;
import org.puregram.spy.SpyScreens;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Row;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.PhotoViewer;
import org.telegram.ui.ProfileActivity;

import java.io.File;
import java.util.ArrayList;

public final class PeopleScreens {

    private PeopleScreens() {
    }

    public static void editNote(BaseFragment fragment, long userId, Runnable saved) {
        final int account = fragment.getCurrentAccount();
        Prompt.show(fragment, get("people.card.note"), get("people.card.noteFooter"), get("people.card.notePlaceholder"), People.note(account, userId), 2000, true, text -> {
            People.setNote(account, userId, text.trim());
            if (saved != null) {
                saved.run();
            }
        });
    }

    public static void buildChat(PureScreen screen, Rows rows, long dialogId) {
        final long base = Peers.base(rows.account, dialogId);
        if (Peers.kind(rows.account, base) != Peers.USER || UserObject.isUserSelf(Peers.user(rows.account, base))) {
            return;
        }
        rows.link(get("people.card.title"), get("people.menu.info"), () -> new Card(base, dialogId)).icon(R.drawable.msg_contacts);
        rows.gap();
    }

    public static class Main extends PureScreen {

        @Override
        public CharSequence getTitle() {
            return get("people.card.title");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(PeopleSettings.records, get("people.menu.records"), get("people.menu.recordsInfo")).keywords(get("people.menu.keywords"));
            rows.toggle(PeopleSettings.showsNote, get("people.menu.showsNote"), get("people.menu.showsNoteInfo"));
            rows.footer(get("people.menu.footer"));
            rows.link(get("people.list.title"), get("people.menu.listInfo"), All::new).icon(R.drawable.msg_groups);
            rows.action(get("people.menu.clearAll"), null, () -> confirm(get("people.menu.clearAll"), get("people.card.clearText"), get("antiDelete.history.clear"), true,
                () -> People.clear(currentAccount, 0, this::update))).icon(R.drawable.msg_delete).red();
        }
    }

    public static class All extends PureScreen {

        private ArrayList<People.Person> people;

        @Override
        public CharSequence getTitle() {
            return get("people.list.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            final int account = currentAccount;
            Utilities.globalQueue.postRunnable(() -> {
                final ArrayList<People.Person> loaded = new ArrayList<>();
                for (People.Person person : People.all(account)) {
                    if (!ChatLock.hides(account, person.userId) && Peers.user(account, person.userId) != null) {
                        loaded.add(person);
                    }
                }
                AndroidUtilities.runOnUIThread(() -> {
                    people = loaded;
                    update();
                });
            });
        }

        @Override
        public void build(Rows rows) {
            if (people == null || people.isEmpty()) {
                rows.footer(people == null ? "" : get("people.list.empty"));
                return;
            }
            for (People.Person person : people) {
                final People.Change last = person.changes.isEmpty() ? null : person.changes.get(0);
                final String text = last == null ? person.note.replace('\n', ' ') : LocaleController.formatDateTime(last.date, true) + " · " + last.text();
                rows.peer(person.userId, text, () -> presentFragment(new Card(person.userId, person.userId)));
            }
        }
    }

    public static class Card extends PureScreen {

        private static final class Photo {
            People.Change change;
            File file;
            Drawable picture;
        }

        private final long userId;
        private final long dialogId;
        private People.Person person;
        private ArrayList<Photo> photos = new ArrayList<>();
        private int deleted;
        private int edited;

        public Card(long userId, long dialogId) {
            this.userId = userId;
            this.dialogId = dialogId;
        }

        @Override
        public CharSequence getTitle() {
            return get("people.card.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            ChatLock.onResume(this, dialogId);
            load();
        }

        @Override
        public void onPause() {
            super.onPause();
            ChatLock.onPause(this);
        }

        private void load() {
            final int account = currentAccount;
            Utilities.globalQueue.postRunnable(() -> {
                final People.Person loaded = People.person(account, userId);
                final ArrayList<Photo> pictures = new ArrayList<>();
                for (People.Change change : loaded.changes) {
                    if (change.kind != People.PHOTO || change.old.isEmpty()) {
                        continue;
                    }
                    final Photo photo = new Photo();
                    photo.change = change;
                    final File file = People.photo(account, userId, change.old);
                    if (file.exists()) {
                        photo.file = file;
                        photo.picture = thumbnail(file);
                    }
                    pictures.add(photo);
                }
                final int first = Kept.count(account, dialogId);
                final int second = Edits.messages(account, dialogId);
                AndroidUtilities.runOnUIThread(() -> {
                    person = loaded;
                    photos = pictures;
                    deleted = first;
                    edited = second;
                    update();
                });
            });
        }

        private static Drawable thumbnail(File file) {
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            options.inSampleSize = Math.max(1, Math.min(options.outWidth, options.outHeight) / dp(40));
            options.inJustDecodeBounds = false;
            final Bitmap bitmap = BitmapFactory.decodeFile(file.getPath(), options);
            if (bitmap == null) {
                return null;
            }
            final RoundedBitmapDrawable result = RoundedBitmapDrawableFactory.create(org.telegram.messenger.ApplicationLoader.applicationContext.getResources(), bitmap);
            result.setCircular(true);
            return result;
        }

        private static String until(People.Change change) {
            return get("people.card.until", "date", LocaleController.formatDateTime(change.date, true));
        }

        private void copy(String text) {
            AndroidUtilities.addToClipboard(text);
            BulletinFactory.of(this).createCopyBulletin(get("people.card.copied")).show();
        }

        @Override
        public void build(Rows rows) {
            final TLRPC.User user = Peers.user(currentAccount, userId);
            final String username = UserObject.getPublicUsername(user);
            rows.peer(userId, username == null ? null : "@" + username, () -> presentFragment(ProfileActivity.of(userId)));
            rows.gap();

            final String note = People.note(currentAccount, userId);
            rows.header(get("people.card.note"));
            if (!note.isEmpty()) {
                rows.action(note, null, () -> copy(note));
            }
            rows.action(get(note.isEmpty() ? "people.card.noteAdd" : "people.card.noteEdit"), null, () -> editNote(this, userId, this::update)).icon(R.drawable.msg_edit);
            rows.footer(get("people.card.noteFooter"));
            if (person == null) {
                return;
            }

            boolean ownNames = false;
            for (People.Change change : person.changes) {
                ownNames |= change.kind == People.NAME && change.own;
            }
            history(rows, People.NAME, get("people.card.names"), user == null ? null : UserObject.getUserName(user), ownNames ? get("people.card.namesFooter") : null);
            history(rows, People.USERNAME, get("people.card.usernames"), username == null ? "" : username, null);
            history(rows, People.PHONE, get("people.card.phones"), user == null || TextUtils.isEmpty(user.phone) ? null : user.phone, null);

            if (!photos.isEmpty()) {
                rows.header(get("people.card.photos"));
                for (Photo photo : photos) {
                    final Row row = rows.action(get(photo.file == null ? "people.card.photoMissing" : "people.card.photo"), until(photo.change), photo.file == null ? null : () -> open(photo));
                    row.keywords(photo.change.old);
                    if (photo.picture != null) {
                        row.picture = photo.picture;
                    } else {
                        row.icon(R.drawable.msg_photos);
                    }
                }
                rows.gap();
            }

            if (deleted > 0 || edited > 0) {
                rows.header(get("people.card.chat"));
                if (deleted > 0) {
                    rows.link(get("people.card.deleted"), null, () -> new SpyScreens.ChatHistory(dialogId, false)).value(String.valueOf(deleted)).icon(R.drawable.msg_delete);
                }
                if (edited > 0) {
                    rows.link(get("people.card.edited"), null, () -> new SpyScreens.ChatHistory(dialogId, true)).value(String.valueOf(edited)).icon(R.drawable.msg_edit);
                }
                rows.gap();
            }

            if (person.changes.isEmpty()) {
                rows.footer(get(PeopleSettings.records.get() ? "people.card.empty" : "people.card.emptyOff"));
            } else {
                rows.action(get("people.card.clear"), null, () -> confirm(get("people.card.clear"), get("people.card.clearText"), get("antiDelete.history.clear"), true,
                    () -> People.clear(currentAccount, userId, this::load))).red();
            }
        }

        private void history(Rows rows, int kind, String title, String current, String footer) {
            String now = current;
            boolean found = false;
            for (People.Change change : person.changes) {
                if (change.kind != kind) {
                    continue;
                }
                if (!found) {
                    found = true;
                    rows.header(title);
                    now = now == null ? change.fresh : now;
                    value(rows, kind, now, get("people.card.now"), kind + "now");
                }
                value(rows, kind, change.old, until(change), kind + "at" + change.date);
            }
            if (found) {
                if (footer == null) {
                    rows.gap();
                } else {
                    rows.footer(footer);
                }
            }
        }

        private void value(Rows rows, int kind, String value, String when, String key) {
            final String text = People.shown(kind, value);
            rows.action(text, when, value.isEmpty() ? null : () -> copy(text)).keywords(key);
        }

        private void open(Photo photo) {
            final ArrayList<Object> entries = new ArrayList<>();
            int index = 0;
            for (Photo item : photos) {
                if (item.file == null) {
                    continue;
                }
                if (item == photo) {
                    index = entries.size();
                }
                final BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(item.file.getPath(), options);
                entries.add(new MediaController.PhotoEntry(0, entries.size(), item.change.date * 1000L, item.file.getPath(), 0, false, options.outWidth, options.outHeight, item.file.length()));
            }
            PhotoViewer.getInstance().setParentActivity(this);
            PhotoViewer.getInstance().openPhotoForSelect(entries, index, PhotoViewer.SELECT_TYPE_NO_SELECT, false, new PhotoViewer.EmptyPhotoViewerProvider(), null);
        }
    }

    public static class AwayMain extends PureScreen {

        @Override
        public CharSequence getTitle() {
            return get("away.title");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("away.menu.last"), null, AwayLast::new).icon(R.drawable.msg_list).keywords(get("away.menu.keywords"));
            rows.toggle(PeopleSettings.away, get("away.menu.enabled"), get("away.menu.enabledInfo")).keywords(get("away.menu.keywords"));
            if (PeopleSettings.away.get()) {
                rows.choice(PeopleSettings.awayMinimum, get("away.menu.minimum"), null, new String[]{"15", "60", "180", "480"},
                    new String[]{get("away.minimum.quarter"), get("away.minimum.hour"), get("away.minimum.threeHours"), get("away.minimum.eightHours")});
            }
            rows.gap();
            rows.header(get("away.menu.contents"));
            rows.toggle(PeopleSettings.awayDeleted, get("away.menu.deleted"), null);
            rows.toggle(PeopleSettings.awayEdited, get("away.menu.edited"), null);
            rows.toggle(PeopleSettings.awayPeople, get("away.menu.people"), null);
            rows.footer(get("away.menu.footer"));
        }
    }

    public static class AwayLast extends PureScreen {

        private Away.Summary summary;

        @Override
        public CharSequence getTitle() {
            return get("away.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            final int account = currentAccount;
            final int from = PeopleSettings.lastFrom.get(account);
            final int to = PeopleSettings.lastTo.get(account);
            if (from <= 0 || to < from) {
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                final Away.Summary collected = Away.collect(account, from, to);
                AndroidUtilities.runOnUIThread(() -> {
                    summary = collected;
                    update();
                });
            });
        }

        @Override
        public void build(Rows rows) {
            final int from = PeopleSettings.lastFrom.get(rows.account);
            if (from <= 0) {
                rows.footer(get("away.screen.never"));
                return;
            }
            rows.footer(get("away.screen.period", "from", LocaleController.formatDateTime(from, true), "to", LocaleController.formatDateTime(PeopleSettings.lastTo.get(rows.account), true)));
            if (summary == null) {
                return;
            }
            if (summary.isEmpty()) {
                rows.footer(get("away.screen.nothing"));
                return;
            }
            chats(rows, summary.deleted, false, get("away.screen.deleted"));
            chats(rows, summary.edited, true, get("away.screen.edited"));
            if (!summary.people.isEmpty()) {
                rows.header(get("away.screen.people"));
                for (People.Person person : summary.people) {
                    rows.peer(person.userId, People.describe(person.changes), () -> presentFragment(new Card(person.userId, person.userId)));
                }
                rows.gap();
            }
        }

        private void chats(Rows rows, ArrayList<Away.Chat> chats, boolean edited, String title) {
            if (chats.isEmpty()) {
                return;
            }
            rows.header(title);
            for (Away.Chat chat : chats) {
                final String count = plural(edited ? "antiDelete.history.editedCount" : "antiDelete.history.deletedCount", chat.count);
                rows.peer(chat.dialogId, TextUtils.isEmpty(chat.text) ? count : count + " · " + chat.text, () -> presentFragment(new SpyScreens.ChatHistory(chat.dialogId, edited)));
            }
            rows.gap();
        }
    }
}
