package org.puregram.core;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Set;

public final class Peers {

    public static final int USER = 0;
    public static final int BOT = 1;
    public static final int GROUP = 2;
    public static final int CHANNEL = 3;
    public static final int SECRET = 4;
    public static final int UNKNOWN = 5;

    private Peers() {
    }

    public static long fromKey(String key) {
        try {
            final int separator = key.indexOf(':');
            if (separator < 0) {
                return Long.parseLong(key);
            }
            final long id = Long.parseLong(key.substring(separator + 1));
            switch (key.substring(0, separator)) {
                case "0":
                    return id;
                case "1":
                case "2":
                    return -id;
                default:
                    return 0;
            }
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static String toKey(int account, long dialogId) {
        if (dialogId > 0) {
            return "0:" + dialogId;
        }
        return (ChatObject.isChannel(chat(account, dialogId)) ? "2:" : "1:") + -dialogId;
    }

    public static TLRPC.Chat chat(int account, long dialogId) {
        TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
        if (chat == null) {
            final MessagesStorage storage = MessagesStorage.getInstance(account);
            chat = Thread.currentThread() == storage.getStorageQueue() ? storage.getChat(-dialogId) : storage.getChatSync(-dialogId);
            if (chat != null) {
                MessagesController.getInstance(account).putChat(chat, true);
            }
        }
        return chat;
    }

    public static TLRPC.User user(int account, long dialogId) {
        TLRPC.User user = MessagesController.getInstance(account).getUser(dialogId);
        if (user == null) {
            final MessagesStorage storage = MessagesStorage.getInstance(account);
            user = Thread.currentThread() == storage.getStorageQueue() ? storage.getUser(dialogId) : storage.getUserSync(dialogId);
            if (user != null) {
                MessagesController.getInstance(account).putUser(user, true);
            }
        }
        return user;
    }

    public static long secretUser(int account, long dialogId) {
        final TLRPC.EncryptedChat chat = MessagesController.getInstance(account).getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
        return chat == null ? 0 : chat.user_id;
    }

    public static long base(int account, long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)) {
            final long user = secretUser(account, dialogId);
            return user == 0 ? dialogId : user;
        }
        return dialogId;
    }

    public static TLObject object(int account, long dialogId) {
        final long peer = base(account, dialogId);
        if (DialogObject.isEncryptedDialog(peer)) {
            return null;
        }
        return peer > 0 ? user(account, peer) : chat(account, peer);
    }

    public static String name(int account, long dialogId) {
        if (dialogId == UserConfig.getInstance(account).getClientUserId()) {
            return LocaleController.getString(R.string.SavedMessages);
        }
        final TLObject object = object(account, dialogId);
        if (object instanceof TLRPC.User) {
            return UserObject.getUserName((TLRPC.User) object);
        }
        if (object instanceof TLRPC.Chat) {
            return ((TLRPC.Chat) object).title;
        }
        return PureStrings.get("antiDelete.history.unknownChat");
    }

    public static int kind(int account, long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)) {
            return SECRET;
        }
        if (dialogId > 0) {
            final TLRPC.User user = user(account, dialogId);
            return user != null && user.bot ? BOT : USER;
        }
        final TLRPC.Chat chat = chat(account, dialogId);
        if (chat == null) {
            return UNKNOWN;
        }
        return ChatObject.isChannelAndNotMegaGroup(chat) ? CHANNEL : GROUP;
    }

    public static ArrayList<MessagesController.DialogFilter> folders(int account) {
        final ArrayList<MessagesController.DialogFilter> result = new ArrayList<>();
        for (MessagesController.DialogFilter filter : new ArrayList<>(MessagesController.getInstance(account).getDialogFilters())) {
            if (!filter.isDefault()) {
                result.add(filter);
            }
        }
        return result;
    }

    public static boolean inFolders(int account, Set<Long> folderIds, long dialogId) {
        if (folderIds.isEmpty()) {
            return false;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final long peer = base(account, dialogId);
        final TLRPC.Dialog dialog = controller.dialogs_dict.get(peer);
        for (MessagesController.DialogFilter filter : new ArrayList<>(controller.getDialogFilters())) {
            if (!folderIds.contains((long) filter.id)) {
                continue;
            }
            if (filter.neverShow.contains(peer)) {
                continue;
            }
            if (filter.alwaysShow.contains(peer) || matchesType(account, filter, peer, dialog)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesType(int account, MessagesController.DialogFilter filter, long peer, TLRPC.Dialog dialog) {
        if (dialog != null && dialog.folder_id != 0 && (filter.flags & MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_ARCHIVED) != 0) {
            return false;
        }
        switch (kind(account, peer)) {
            case USER: {
                final TLRPC.User user = MessagesController.getInstance(account).getUser(peer);
                final boolean contact = user != null && (user.self || user.contact);
                return (filter.flags & (contact ? MessagesController.DIALOG_FILTER_FLAG_CONTACTS : MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS)) != 0;
            }
            case BOT:
                return (filter.flags & MessagesController.DIALOG_FILTER_FLAG_BOTS) != 0;
            case GROUP:
                return (filter.flags & MessagesController.DIALOG_FILTER_FLAG_GROUPS) != 0;
            case CHANNEL:
                return (filter.flags & MessagesController.DIALOG_FILTER_FLAG_CHANNELS) != 0;
            default:
                return false;
        }
    }
}
