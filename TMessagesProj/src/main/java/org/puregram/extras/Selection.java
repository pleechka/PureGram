package org.puregram.extras;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.util.SparseArray;
import android.view.View;

import org.puregram.ui.PureScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;

public final class Selection {

    public static final int MENU = 7310;
    public static final int SAVE = 7311;
    public static final int WITHOUT_AUTHOR = 7312;
    public static final int BETWEEN = 7313;
    private static final int LIMIT = 100;

    private Selection() {
    }

    public static void addMenu(ActionBarMenu mode, ArrayList<View> views) {
        if (!Extras.selectionPanelButtons.get()) {
            return;
        }
        final ActionBarMenuItem item = mode.addItemWithWidth(MENU, R.drawable.ic_ab_other, AndroidUtilities.dp(48), LocaleController.getString(R.string.AccDescrMoreOptions));
        item.addSubItem(SAVE, R.drawable.msg_saved, get("extras.selection.saveToCloud"));
        item.addSubItem(WITHOUT_AUTHOR, R.drawable.msg_forward, get("extras.selection.forwardWithoutAuthor"));
        item.addSubItem(BETWEEN, R.drawable.msg_select, get("extras.selection.selectBetween"));
        views.add(item);
    }

    public static void update(ActionBarMenu mode, boolean canForward, int count) {
        final ActionBarMenuItem item = mode.getItem(MENU);
        if (item == null) {
            return;
        }
        item.setSubItemShown(SAVE, canForward);
        item.setSubItemShown(WITHOUT_AUTHOR, canForward);
        item.setSubItemShown(BETWEEN, count > 1);
        item.setVisibility(canForward || count > 1 ? View.VISIBLE : View.GONE);
    }

    public static ArrayList<MessageObject> list(SparseArray<MessageObject>[] selected) {
        final ArrayList<MessageObject> result = new ArrayList<>();
        for (int a = selected.length - 1; a >= 0; a--) {
            for (int b = 0; b < selected[a].size(); b++) {
                result.add(selected[a].valueAt(b));
            }
        }
        return result;
    }

    public static void save(BaseFragment fragment, ArrayList<MessageObject> messages) {
        final int account = fragment.getCurrentAccount();
        final long self = UserConfig.getInstance(account).getClientUserId();
        SendMessagesHelper.getInstance(account).sendMessage(messages, self, false, false, true, 0, 0);
        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.saved_messages, get("extras.selection.savedToCloud")).show();
    }

    public static void between(BaseFragment fragment, long dialogId, boolean wholeChat, ArrayList<MessageObject> loaded, SparseArray<MessageObject> selected, Utilities.Callback<ArrayList<MessageObject>> done) {
        if (selected.size() < 2) {
            return;
        }
        final int first = selected.keyAt(0);
        final int last = selected.keyAt(selected.size() - 1);
        if (first <= 0) {
            PureScreen.toast(fragment, get("extras.selection.betweenFailed"));
            return;
        }
        boolean hasFirst = false;
        boolean hasLast = false;
        final ArrayList<MessageObject> found = new ArrayList<>();
        for (MessageObject message : loaded) {
            final int id = message.getId();
            hasFirst |= id == first;
            hasLast |= id == last;
            if (id > first && id < last && isSelectable(message)) {
                found.add(message);
            }
        }
        if (hasFirst && hasLast) {
            finish(fragment, found, selected, done);
            return;
        }
        if (!wholeChat) {
            PureScreen.toast(fragment, get("extras.selection.betweenFailed"));
            return;
        }
        final int account = fragment.getCurrentAccount();
        final TLRPC.TL_messages_getHistory request = new TLRPC.TL_messages_getHistory();
        request.peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        request.offset_id = last;
        request.min_id = first;
        request.limit = LIMIT;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.messages_Messages)) {
                PureScreen.toast(fragment, get("extras.selection.betweenFailed"));
                return;
            }
            final TLRPC.messages_Messages result = (TLRPC.messages_Messages) response;
            MessagesController.getInstance(account).putUsers(result.users, false);
            MessagesController.getInstance(account).putChats(result.chats, false);
            final ArrayList<MessageObject> messages = new ArrayList<>();
            for (TLRPC.Message message : result.messages) {
                if (message.id <= first || message.id >= last || message instanceof TLRPC.TL_messageEmpty) {
                    continue;
                }
                final MessageObject object = new MessageObject(account, message, true, true);
                if (isSelectable(object)) {
                    messages.add(object);
                }
            }
            finish(fragment, messages, selected, done);
        }));
    }

    private static boolean isSelectable(MessageObject message) {
        return message.contentType == 0 && message.getId() > 0 && !message.isSponsored() && message.messageOwner != null && (message.messageOwner.action == null || message.messageOwner.action instanceof TLRPC.TL_messageActionEmpty);
    }

    private static void finish(BaseFragment fragment, ArrayList<MessageObject> found, SparseArray<MessageObject> selected, Utilities.Callback<ArrayList<MessageObject>> done) {
        final ArrayList<MessageObject> result = new ArrayList<>();
        for (MessageObject message : found) {
            if (selected.indexOfKey(message.getId()) >= 0) {
                continue;
            }
            if (selected.size() + result.size() >= LIMIT) {
                PureScreen.toast(fragment, plural("extras.selection.betweenLimit", LIMIT));
                break;
            }
            result.add(message);
        }
        done.run(result);
    }
}
