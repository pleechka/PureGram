package org.puregram.spy;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;

public final class MessageMenu {

    private static final int VERSIONS = 7201;
    private static final int LOCAL_EDIT = 7202;
    private static final int LOCAL_RESET = 7203;
    private static final int BOOKMARK = 7204;
    private static final int BOOKMARK_REMOVE = 7205;
    private static final int DELETE = 7206;

    private static final int[] SERVER_ONLY = {
        ChatActivity.OPTION_REPLY, ChatActivity.OPTION_FORWARD, ChatActivity.OPTION_EDIT, ChatActivity.OPTION_PIN, ChatActivity.OPTION_UNPIN, ChatActivity.OPTION_COPY_LINK,
        ChatActivity.OPTION_REPORT_CHAT, ChatActivity.OPTION_VIEW_REPLIES_OR_THREAD, ChatActivity.OPTION_STATISTICS, ChatActivity.OPTION_DELETE
    };

    private MessageMenu() {
    }

    private static MessageObject main(MessageObject message, MessageObject.GroupedMessages group) {
        if (group != null) {
            for (MessageObject item : group.messages) {
                if (item.caption != null) {
                    return item;
                }
            }
            if (!group.messages.isEmpty()) {
                return group.messages.get(0);
            }
        }
        return message;
    }

    public static void fill(ChatActivity chat, MessageObject selected, MessageObject.GroupedMessages group, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        final MessageObject message = main(selected, group);
        if (message == null || message.messageOwner == null || message.scheduled || message.isSponsored() || message.getId() == 0 || !chat.pureKeepsMessages()) {
            return;
        }
        final int account = message.currentAccount;
        final long dialogId = message.getDialogId();
        final boolean kept = Kept.isKept(message);
        if (kept) {
            for (int option : SERVER_ONLY) {
                final int index = options.indexOf(option);
                if (index >= 0) {
                    options.remove(index);
                    items.remove(index);
                    icons.remove(index);
                }
            }
        }
        int position = options.indexOf(ChatActivity.OPTION_DELETE);
        if (position < 0) {
            position = options.size();
        }
        final int versions = Edits.count(account, dialogId, message.getId());
        if (versions > 0) {
            add(position++, VERSIONS, plural("antiDelete.messageMenu.history", versions), R.drawable.msg_log, icons, items, options);
        }
        if (SpySettings.localEdit.get(account) && message.messageOwner.action == null && message.messageOwner.message != null && !message.messageOwner.message.isEmpty()) {
            add(position++, LOCAL_EDIT, get("antiDelete.messageMenu.localEdit"), R.drawable.msg_edit, icons, items, options);
            if (LocalEdits.text(message) != null) {
                add(position++, LOCAL_RESET, get("antiDelete.messageMenu.resetLocalEdit"), R.drawable.msg_reset, icons, items, options);
            }
        }
        if (SpySettings.bookmarks.get(account)) {
            final boolean has = Bookmarks.has(account, dialogId, message.getId());
            add(position++, has ? BOOKMARK_REMOVE : BOOKMARK, get(has ? "bookmarks.messageMenu.remove" : "bookmarks.messageMenu.add"), R.drawable.msg_saved, icons, items, options);
        }
        if (kept) {
            add(options.size(), DELETE, get("antiDelete.messageMenu.deleteForMe"), R.drawable.msg_delete, icons, items, options);
        }
    }

    private static void add(int position, int option, CharSequence title, int icon, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        items.add(position, title);
        options.add(position, option);
        icons.add(position, icon);
    }

    public static boolean perform(ChatActivity chat, int option, MessageObject selected, MessageObject.GroupedMessages group) {
        if (option < VERSIONS || option > DELETE) {
            return false;
        }
        final MessageObject message = main(selected, group);
        switch (option) {
            case VERSIONS:
                chat.presentFragment(new SpyScreens.Versions(message.getDialogId(), message.getId(), message));
                break;
            case LOCAL_EDIT: {
                final String current = LocalEdits.text(message);
                Prompt.show(chat, get("antiDelete.messageMenu.localEditTitle"), get("antiDelete.messageMenu.localEditText"), get("antiDelete.messageMenu.localEditPlaceholder"),
                    current != null ? current : message.messageOwner.message, 4096, true, text -> LocalEdits.set(message, text));
                break;
            }
            case LOCAL_RESET:
                LocalEdits.set(message, null);
                break;
            case BOOKMARK:
                Prompt.show(chat, get("bookmarks.messageMenu.titlePrompt"), get("bookmarks.messageMenu.titlePromptText"), get("bookmarks.messageMenu.titlePlaceholder"),
                    defaultTitle(message), Bookmarks.MAX_TITLE, false, title -> Bookmarks.add(message, title.trim().isEmpty() ? get("bookmarks.messageMenu.defaultTitle") : title.trim()));
                break;
            case BOOKMARK_REMOVE:
                Bookmarks.remove(message.currentAccount, message.getDialogId(), message.getId());
                SpyUi.redraw(message);
                break;
            case DELETE: {
                final ArrayList<Integer> ids = new ArrayList<>();
                if (group != null) {
                    for (MessageObject item : group.messages) {
                        if (Kept.isKept(item)) {
                            ids.add(item.getId());
                        }
                    }
                } else {
                    ids.add(message.getId());
                }
                PureScreen.confirm(chat, get("antiDelete.messageMenu.deleteForMe"), get("android.antiDelete.deleteText"), get("antiDelete.history.clear"), true,
                    () -> Kept.removeCompletely(message.currentAccount, message.getDialogId(), ids));
                break;
            }
        }
        return true;
    }

    private static String defaultTitle(MessageObject message) {
        String text = message.messageOwner.message;
        if (text == null || text.trim().isEmpty()) {
            text = SpyMedia.title(SpyMedia.token(message.messageOwner));
        }
        if (text == null) {
            return get("bookmarks.messageMenu.defaultTitle");
        }
        text = text.trim().replace('\n', ' ');
        return text.length() > Bookmarks.MAX_TITLE ? text.substring(0, Bookmarks.MAX_TITLE) : text;
    }
}
