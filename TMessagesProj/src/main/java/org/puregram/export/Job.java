package org.puregram.export;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import org.json.JSONException;
import org.puregram.core.Files;
import org.puregram.history.History;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

final class Job {

    static final long MINIMUM_SPACE = 150L << 20;
    private static final int RETRIES = 4;
    private static final int MIGRATED = -1000000000;

    static final class Failure extends Exception {
        Failure(String code) {
            super(code);
        }
    }

    final int account;
    volatile Journal journal;
    final File directory;
    private final Runnable changed;
    private volatile boolean stopped;
    private volatile boolean deleted;
    private volatile boolean running;
    private RandomAccessFile json;
    private Format format;

    Job(int account, Journal journal, File directory, Runnable changed) {
        this.account = account;
        this.journal = journal;
        this.directory = directory;
        this.changed = changed;
    }

    boolean isRunning() {
        return running;
    }

    File output() {
        return new File(directory, "output/" + journal.output);
    }

    static long freeSpace() {
        return ApplicationLoader.getFilesDirFixed().getUsableSpace();
    }

    void start() {
        if (running || journal.stage == Journal.FINISHED) {
            return;
        }
        running = true;
        stopped = false;
        journal.error = null;
        new Thread(() -> {
            String error = null;
            try {
                work();
            } catch (Failure e) {
                error = e.getMessage();
            } catch (History.Failure e) {
                error = stopped ? null : "network";
            } catch (Exception e) {
                FileLog.e(e);
                error = "writeFailed";
            }
            closeJson();
            if (error != null || stopped && !deleted) {
                final Journal saved = Journal.load(directory);
                journal = saved == null ? journal : saved;
                journal.error = error;
                journal.save(directory);
            }
            running = false;
            publish();
        }, "puregram-export").start();
        publish();
    }

    void pause() {
        stopped = true;
    }

    void cancel() {
        deleted = true;
        stopped = true;
        new Thread(() -> {
            while (running) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ignored) {
                }
            }
            delete(directory);
        }, "puregram-export-delete").start();
    }

    static void delete(File file) {
        final File[] files = file.listFiles();
        if (files != null) {
            for (File child : files) {
                delete(child);
            }
        }
        file.delete();
    }

    private void publish() {
        AndroidUtilities.runOnUIThread(changed);
    }

    boolean stopping() {
        return stopped;
    }

    private void work() throws Failure, History.Failure, IOException, JSONException {
        format = new Format();
        if (journal.stage == Journal.PLANNING) {
            plan();
        }
        if (journal.stage == Journal.SECTIONS) {
            sections();
        }
        openJson(journal.jsonLength);
        while (journal.chat < journal.chats.size() && !stopped) {
            chat(journal.chats.get(journal.chat));
        }
        if (!stopped) {
            finish();
        }
    }

    private void openJson(long length) throws IOException {
        if (journal.json && json == null) {
            json = new RandomAccessFile(new File(output(), "result.json"), "rw");
            json.setLength(length);
            json.seek(length);
        }
    }

    private void closeJson() {
        if (json != null) {
            try {
                json.close();
            } catch (IOException e) {
                FileLog.e(e);
            }
            json = null;
        }
    }

    private void append(String text) throws IOException {
        if (json != null) {
            json.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void commit() throws IOException, Failure {
        if (json != null) {
            json.getFD().sync();
            journal.jsonLength = json.length();
        }
        if (!journal.save(directory)) {
            throw new Failure("writeFailed");
        }
        publish();
    }

    private void write(String path, String text) throws Failure {
        final File file = new File(output(), path);
        file.getParentFile().mkdirs();
        if (!Files.write(file, text)) {
            throw new Failure("writeFailed");
        }
    }

    static void ui(Runnable action) {
        final CountDownLatch latch = new CountDownLatch(1);
        AndroidUtilities.runOnUIThread(() -> {
            try {
                action.run();
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await();
        } catch (InterruptedException ignored) {
        }
    }

    private boolean prepare(long dialogId) {
        final MessagesController controller = MessagesController.getInstance(account);
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        if (DialogObject.isEncryptedDialog(dialogId)) {
            final TLRPC.EncryptedChat chat = controller.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            return chat != null && prepare(chat.user_id);
        }
        if (dialogId > 0) {
            if (controller.getUser(dialogId) == null) {
                final TLRPC.User user = storage.getUserSync(dialogId);
                if (user == null) {
                    return false;
                }
                ui(() -> controller.putUser(user, true));
            }
        } else if (controller.getChat(-dialogId) == null) {
            final TLRPC.Chat chat = storage.getChatSync(-dialogId);
            if (chat == null) {
                return false;
            }
            ui(() -> controller.putChat(chat, true));
        }
        return true;
    }

    private void plan() throws Failure, History.Failure, IOException {
        journal.chats.clear();
        final ArrayList<Long> dialogs = journal.isAccount() ? dialogs() : new ArrayList<>(List.of(journal.dialogId));
        for (long id : dialogs) {
            if (!prepare(id)) {
                if (journal.isAccount()) {
                    continue;
                }
                throw new Failure("chatNotFound");
            }
            final Journal.Chat chat = new Journal.Chat();
            chat.id = id;
            describe(chat);
            chat.directory = journal.isAccount() ? String.format(Locale.US, "chats/chat_%03d", journal.chats.size() + 1) : "";
            journal.chats.add(chat);
        }
        output().mkdirs();
        if (journal.html) {
            final ByteArrayOutputStream style = new ByteArrayOutputStream();
            try (InputStream input = ApplicationLoader.applicationContext.getAssets().open("puregram/export.css")) {
                Files.copy(input, style);
            }
            write("css/style.css", new String(style.toByteArray(), StandardCharsets.UTF_8));
        }
        journal.stage = journal.isAccount() ? Journal.SECTIONS : Journal.CHATS;
        commit();
    }

    private void describe(Journal.Chat chat) {
        final MessagesController controller = MessagesController.getInstance(account);
        if (chat.id < 0) {
            final TLRPC.Chat info = controller.getChat(-chat.id);
            chat.name = info.title == null ? "" : info.title;
            final boolean open = ChatObject.getPublicUsername(info) != null;
            chat.type = !ChatObject.isChannel(info) ? "private_group" : (open ? "public_" : "private_") + (info.megagroup ? "supergroup" : "channel");
            return;
        }
        final long id = DialogObject.isEncryptedDialog(chat.id) ? controller.getEncryptedChat(DialogObject.getEncryptedChatId(chat.id)).user_id : chat.id;
        final TLRPC.User user = controller.getUser(id);
        chat.name = UserObject.getUserName(user);
        chat.type = id == UserConfig.getInstance(account).getClientUserId() ? "saved_messages" : user.bot ? "bot_chat" : "personal_chat";
    }

    private ArrayList<Long> dialogs() throws History.Failure {
        final MessagesController controller = MessagesController.getInstance(account);
        final ArrayList<Long> result = new ArrayList<>();
        final HashSet<Long> known = new HashSet<>();
        for (int folder = 0; folder < 2; folder++) {
            final TLRPC.TL_messages_getDialogs method = new TLRPC.TL_messages_getDialogs();
            method.folder_id = folder;
            method.flags |= 2;
            method.offset_peer = new TLRPC.TL_inputPeerEmpty();
            method.limit = 100;
            while (true) {
                final TLRPC.messages_Dialogs page = (TLRPC.messages_Dialogs) History.request(account, method, this::stopping);
                ui(() -> {
                    controller.putUsers(page.users, false);
                    controller.putChats(page.chats, false);
                });
                boolean fresh = false;
                TLRPC.Dialog last = null;
                for (TLRPC.Dialog dialog : page.dialogs) {
                    if (dialog.peer == null || dialog instanceof TLRPC.TL_dialogFolder) {
                        continue;
                    }
                    last = dialog;
                    final long id = DialogObject.getPeerDialogId(dialog.peer);
                    if (known.add(id)) {
                        fresh = true;
                        result.add(id);
                    }
                }
                if (!fresh || !(page instanceof TLRPC.TL_messages_dialogsSlice)) {
                    break;
                }
                final long lastId = DialogObject.getPeerDialogId(last.peer);
                for (TLRPC.Message message : page.messages) {
                    if (message.id == last.top_message && org.telegram.messenger.MessageObject.getDialogId(message) == lastId) {
                        method.offset_date = message.date;
                    }
                }
                method.offset_id = last.top_message;
                method.offset_peer = controller.getInputPeer(lastId);
                method.exclude_pinned = true;
            }
        }
        ui(() -> {
            for (TLRPC.Dialog dialog : controller.getAllDialogs()) {
                if (DialogObject.isEncryptedDialog(dialog.id)) {
                    result.add(dialog.id);
                }
            }
        });
        return result;
    }

    private void sections() throws Failure, History.Failure, IOException, JSONException {
        closeJson();
        openJson(0);
        final AccountData data = AccountData.collect(account, this::stopping);
        for (Item.Media media : data.photoFiles) {
            save(media, new File(output(), "profile_pictures"), "profile_pictures/");
        }
        for (Item.Media media : data.storyFiles) {
            save(media, new File(output(), "stories"), "stories/");
        }
        if (stopped) {
            return;
        }
        append(data.json(format) + ",\n\"chats\":{\"about\":" + org.json.JSONObject.quote(get("chatExport.output.chatsAbout")) + ",\"list\":[");
        if (journal.html) {
            data.pages(format, this::write);
        }
        journal.personal.clear();
        journal.personal.addAll(data.header());
        journal.stage = Journal.CHATS;
        commit();
    }

    private void save(Item.Media media, File folder, String prefix) throws Failure {
        if (media == null || stopped) {
            return;
        }
        journal.mark(media);
        if (media.state != Item.WAITING) {
            return;
        }
        if (freeSpace() - media.size < MINIMUM_SPACE / 2) {
            throw new Failure("noSpace");
        }
        final File target = new File(folder, media.target);
        final boolean ready = media.size > 0 && target.length() == media.size;
        final File source = ready ? target : Downloads.load(account, media, this::stopping);
        if (ready || source != null && Downloads.put(source, target, media.loaded)) {
            media.state = Item.SAVED;
            media.path = prefix + media.target;
            journal.files++;
            journal.bytes += target.length();
        } else {
            media.state = Item.UNAVAILABLE;
        }
        media.parent = null;
        publish();
    }

    private void chat(Journal.Chat chat) throws Failure, History.Failure, IOException, JSONException {
        if (freeSpace() < MINIMUM_SPACE) {
            throw new Failure("noSpace");
        }
        final boolean nested = !chat.directory.isEmpty();
        if (!journal.started) {
            append((journal.chat > 0 ? ",\n" : "") + Json.header(chat));
            journal.started = true;
            journal.source = 0;
            journal.cursor = 0;
            journal.page = 1;
            journal.written = 0;
            commit();
        }
        long[] sources = {chat.id};
        if (prepare(chat.id)) {
            final long migrated = migrated(chat);
            if (migrated != 0) {
                sources = new long[]{migrated, chat.id};
            }
        } else {
            chat.incomplete = true;
            sources = new long[0];
        }
        final ArrayList<Item> buffer = new ArrayList<>();
        final ArrayList<int[]> positions = new ArrayList<>();
        Item previous = null;
        History history = null;
        int source = journal.source;
        int cursor = journal.cursor;
        for (; source < sources.length; source++, cursor = 0) {
            final History older = history;
            history = new History(account, sources[source], this::stopping);
            if (older != null) {
                history.users.putAll(older.users);
                history.chats.putAll(older.chats);
            }
            final int offset = sources.length > 1 && source == 0 ? MIGRATED : 0;
            while (true) {
                final History.Page page = page(history, cursor, chat);
                if (stopped) {
                    return;
                }
                for (TLRPC.Message message : page.messages) {
                    cursor = history.isLocal() ? cursor + 1 : Math.max(cursor, message.id);
                    buffer.add(Item.of(history, message, journal, format, offset));
                    positions.add(new int[]{source, cursor});
                }
                while (buffer.size() > Html.PAGE) {
                    previous = write(chat, buffer, positions, Html.PAGE, previous, true);
                    if (stopped) {
                        return;
                    }
                }
                if (page.end) {
                    break;
                }
            }
        }
        if (!buffer.isEmpty() || journal.page == 1) {
            write(chat, buffer, positions, buffer.size(), previous, false);
            if (stopped) {
                return;
            }
        }
        append("\n]}");
        journal.chat++;
        journal.started = false;
        commit();
    }

    private long migrated(Journal.Chat chat) throws History.Failure {
        try {
            final long id = History.migratedFrom(account, chat.id, this::stopping);
            return id != 0 && prepare(id) ? id : 0;
        } catch (History.Failure e) {
            if (stopped) {
                throw e;
            }
            chat.incomplete = true;
            return 0;
        }
    }

    private History.Page page(History history, int cursor, Journal.Chat chat) throws History.Failure {
        if (history.isLocal()) {
            return history.local(cursor, true);
        }
        for (int attempt = 1; ; attempt++) {
            try {
                return history.newer(cursor + 1);
            } catch (History.Failure e) {
                if (stopped) {
                    throw e;
                }
                if (attempt > RETRIES) {
                    chat.incomplete = true;
                    final History.Page page = new History.Page();
                    page.end = true;
                    return page;
                }
                History.sleep(attempt * 2, this::stopping);
            }
        }
    }

    private Item write(Journal.Chat chat, ArrayList<Item> buffer, ArrayList<int[]> positions, int count, Item previous, boolean hasNext) throws Failure, IOException, JSONException {
        final List<Item> items = new ArrayList<>(buffer.subList(0, count));
        final File folder = chat.directory.isEmpty() ? output() : new File(output(), chat.directory);
        for (Item item : items) {
            if (item.media != null) {
                final String kind = folder(item.media);
                save(item.media, new File(folder, kind), kind + "/");
            }
            if (stopped) {
                return null;
            }
        }
        if (journal.html) {
            final String root = chat.directory.isEmpty() ? "" : "../../";
            write((chat.directory.isEmpty() ? "" : chat.directory + "/") + Html.page(journal.page), Html.messages(chat.name, items, previous, journal.page, hasNext, root, format));
        }
        if (journal.json) {
            final StringBuilder text = new StringBuilder();
            for (Item item : items) {
                text.append(journal.written++ == 0 ? "\n" : ",\n").append(Json.message(account, item, chat.directory, format));
            }
            append(text.toString());
        }
        if (count > 0) {
            final int[] position = positions.get(count - 1);
            journal.source = position[0];
            journal.cursor = position[1];
            journal.page++;
        }
        journal.messages += count;
        chat.messages += count;
        buffer.subList(0, count).clear();
        positions.subList(0, count).clear();
        commit();
        return count == 0 ? null : items.get(count - 1);
    }

    private static String folder(Item.Media media) {
        switch (media.kind) {
            case PHOTO:
                return "photos";
            case VIDEO:
            case GIF:
                return "video_files";
            case ROUND:
                return "round_video_messages";
            case VOICE:
                return "voice_messages";
            case STICKER:
                return "stickers";
            default:
                return "files";
        }
    }

    private void finish() throws Failure, IOException {
        if (journal.isAccount()) {
            append("\n]}\n}\n");
            if (journal.html) {
                final ArrayList<Html.Entry> links = new ArrayList<>();
                for (Journal.Chat chat : journal.chats) {
                    links.add(new Html.Entry(chat.name).link("../" + chat.directory + "/" + Html.page(1), plural("chatExport.output.messages", chat.messages) + (chat.incomplete ? " · " + get("chatExport.output.incomplete") : "")));
                }
                write("lists/chats.html", Html.list(get("chatExport.output.chats"), null, links, "../"));
                final ArrayList<Html.Entry> index = new ArrayList<>();
                index.add(new Html.Entry(get("chatExport.output.chats")).link("lists/chats.html", plural("chatExport.output.chatsCount", journal.chats.size())));
                for (String[] list : AccountData.LISTS) {
                    index.add(new Html.Entry(get("chatExport.output." + list[0])).link("lists/" + list[1] + ".html", null));
                }
                write("export_results.html", Html.list(get("chatExport.output.title"), journal.personal, index, ""));
            }
        }
        journal.stage = Journal.FINISHED;
        commit();
    }
}
