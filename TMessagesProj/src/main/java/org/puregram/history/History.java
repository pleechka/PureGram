package org.puregram.history;

import android.text.TextUtils;

import androidx.collection.LongSparseArray;

import org.puregram.spy.Kept;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class History {

    public static final class Failure extends Exception {
        public final boolean stopped;

        Failure(String text, boolean stopped) {
            super(text);
            this.stopped = stopped;
        }
    }

    public interface Stop {
        boolean stopped();
    }

    public static final class Page {
        public final ArrayList<TLRPC.Message> messages = new ArrayList<>();
        public boolean end;
    }

    public static final int LIMIT = 100;
    private static final int TIMEOUT = 120;
    private static final int FLOOD_LIMIT = 900;

    public final int account;
    public final long dialogId;
    public final LongSparseArray<TLRPC.User> users = new LongSparseArray<>();
    public final LongSparseArray<TLRPC.Chat> chats = new LongSparseArray<>();
    private final Stop stop;

    public History(int account, long dialogId, Stop stop) {
        this.account = account;
        this.dialogId = dialogId;
        this.stop = stop;
    }

    public boolean isLocal() {
        return DialogObject.isEncryptedDialog(dialogId);
    }

    public static TLObject request(int account, TLObject method, Stop stop) throws Failure {
        while (true) {
            final TLObject[] response = {null};
            final String[] error = {null};
            final CountDownLatch latch = new CountDownLatch(1);
            final int id = ConnectionsManager.getInstance(account).sendRequest(method, (result, failure) -> {
                response[0] = result;
                error[0] = failure == null ? null : String.valueOf(failure.text);
                latch.countDown();
            });
            int waited = 0;
            try {
                while (!latch.await(1, TimeUnit.SECONDS)) {
                    if (ConnectionsManager.getInstance(account).getConnectionState() == ConnectionsManager.ConnectionStateConnected) {
                        waited++;
                    }
                    if (stop.stopped() || waited > TIMEOUT) {
                        ConnectionsManager.getInstance(account).cancelRequest(id, true);
                        throw new Failure("timeout", stop.stopped());
                    }
                }
            } catch (InterruptedException e) {
                throw new Failure("interrupted", true);
            }
            if (response[0] != null && error[0] == null) {
                return response[0];
            }
            final int seconds = flood(error[0]);
            if (seconds <= 0 || seconds > FLOOD_LIMIT) {
                throw new Failure(error[0], stop.stopped());
            }
            sleep(seconds + 1, stop);
        }
    }

    public static void sleep(int seconds, Stop stop) throws Failure {
        try {
            for (int i = 0; i < seconds; i++) {
                if (stop.stopped()) {
                    throw new Failure("stopped", true);
                }
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            throw new Failure("interrupted", true);
        }
    }

    private static int flood(String text) {
        if (text == null || !text.contains("FLOOD") || !text.contains("WAIT_")) {
            return 0;
        }
        try {
            return Integer.parseInt(text.substring(text.lastIndexOf('_') + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public Page older(int offsetId) throws Failure {
        return load(offsetId, 0);
    }

    public Page newer(int fromId) throws Failure {
        return load(fromId, -LIMIT);
    }

    public Page olderMedia(int offsetId) throws Failure {
        final TLRPC.TL_messages_search method = new TLRPC.TL_messages_search();
        method.peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        method.q = "";
        method.filter = new TLRPC.TL_inputMessagesFilterPhotoVideo();
        method.offset_id = offsetId;
        method.limit = LIMIT;
        final Page page = read((TLRPC.messages_Messages) request(account, method, stop));
        page.end = page.messages.isEmpty();
        Collections.sort(page.messages, (a, b) -> Integer.compare(b.id, a.id));
        return page;
    }

    private Page load(int offsetId, int addOffset) throws Failure {
        final TLRPC.TL_messages_getHistory method = new TLRPC.TL_messages_getHistory();
        method.peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        method.offset_id = offsetId;
        method.add_offset = addOffset;
        method.limit = LIMIT;
        final Page page = read((TLRPC.messages_Messages) request(account, method, stop));
        final boolean forward = addOffset < 0;
        if (forward) {
            for (int i = page.messages.size() - 1; i >= 0; i--) {
                if (page.messages.get(i).id < offsetId) {
                    page.messages.remove(i);
                }
            }
        }
        page.end = page.messages.isEmpty();
        int low = page.end ? 0 : Integer.MAX_VALUE;
        int high = page.end ? Integer.MAX_VALUE : 0;
        final HashSet<Integer> known = new HashSet<>();
        for (TLRPC.Message message : page.messages) {
            known.add(message.id);
            low = page.end ? low : Math.min(low, message.id);
            high = page.end ? high : Math.max(high, message.id);
        }
        if (forward) {
            low = offsetId;
        } else {
            high = offsetId == 0 ? Integer.MAX_VALUE : offsetId - 1;
        }
        for (Kept.Entry entry : Kept.query(account, "dialog_id = " + dialogId + " AND mid >= " + low + " AND mid <= " + high, "mid", Integer.MAX_VALUE, 0, true)) {
            if (known.add(entry.mid)) {
                page.messages.add(entry.message);
            }
        }
        Collections.sort(page.messages, (a, b) -> forward ? Integer.compare(a.id, b.id) : Integer.compare(b.id, a.id));
        return page;
    }

    private Page read(TLRPC.messages_Messages response) {
        remember(response.users, response.chats);
        final Page page = new Page();
        for (TLRPC.Message message : response.messages) {
            if (message instanceof TLRPC.TL_messageEmpty) {
                continue;
            }
            message.dialog_id = dialogId;
            page.messages.add(message);
        }
        return page;
    }

    public void remember(ArrayList<TLRPC.User> newUsers, ArrayList<TLRPC.Chat> newChats) {
        for (TLRPC.User user : newUsers) {
            if (user != null && (!user.min || users.get(user.id) == null)) {
                users.put(user.id, user);
            }
        }
        for (TLRPC.Chat chat : newChats) {
            if (chat != null && (!chat.min || chats.get(chat.id) == null)) {
                chats.put(chat.id, chat);
            }
        }
    }

    public Page local(int offset, boolean forward) {
        final Page page = new Page();
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        final long self = UserConfig.getInstance(account).getClientUserId();
        final CountDownLatch latch = new CountDownLatch(1);
        storage.getStorageQueue().postRunnable(() -> {
            SQLiteCursor cursor = null;
            try {
                cursor = storage.getDatabase().queryFinalized("SELECT data, mid, date FROM messages_v2 WHERE uid = " + dialogId + " ORDER BY " + (forward ? "date ASC, mid DESC" : "date DESC, mid ASC") + " LIMIT " + LIMIT + " OFFSET " + offset);
                while (cursor.next()) {
                    final NativeByteBuffer data = cursor.byteBufferValue(0);
                    if (data == null) {
                        continue;
                    }
                    final TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                    if (message != null) {
                        message.readAttachPath(data, self);
                        message.id = cursor.intValue(1);
                        message.date = cursor.intValue(2);
                        message.dialog_id = dialogId;
                        page.messages.add(message);
                    }
                    data.reuse();
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
                latch.countDown();
            }
        });
        try {
            latch.await();
        } catch (InterruptedException ignored) {
        }
        page.end = page.messages.isEmpty();
        return page;
    }

    public static long migratedFrom(int account, long dialogId, Stop stop) throws Failure {
        final MessagesController controller = MessagesController.getInstance(account);
        final TLRPC.Chat chat = dialogId < 0 ? controller.getChat(-dialogId) : null;
        if (!ChatObject.isChannel(chat) || !chat.megagroup) {
            return 0;
        }
        TLRPC.ChatFull full = controller.getChatFull(chat.id);
        if (full == null) {
            final TLRPC.TL_channels_getFullChannel method = new TLRPC.TL_channels_getFullChannel();
            method.channel = controller.getInputChannel(chat.id);
            try {
                full = ((TLRPC.TL_messages_chatFull) request(account, method, stop)).full_chat;
            } catch (Failure e) {
                if (e.stopped || TextUtils.equals(e.getMessage(), "timeout")) {
                    throw e;
                }
                return 0;
            }
        }
        return full == null ? 0 : -full.migrated_from_chat_id;
    }

    public TLRPC.User user(long id) {
        final TLRPC.User user = users.get(id);
        return user != null ? user : MessagesController.getInstance(account).getUser(id);
    }

    public TLRPC.Chat chat(long id) {
        final TLRPC.Chat chat = chats.get(id);
        return chat != null ? chat : MessagesController.getInstance(account).getChat(id);
    }

    public long sender(TLRPC.Message message) {
        if (message.from_id != null) {
            return MessageObject.getPeerId(message.from_id);
        }
        return message.out ? UserConfig.getInstance(account).getClientUserId() : dialogId;
    }
}
