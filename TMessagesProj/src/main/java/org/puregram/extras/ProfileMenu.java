package org.puregram.extras;

import static org.puregram.core.PureStrings.get;

import android.content.SharedPreferences;
import android.os.Bundle;

import org.puregram.messages.LocalCreator;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChannelAdminLogActivity;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ChatUsersActivity;

import java.util.List;

public final class ProfileMenu {

    private static final int RECENT = 7320;
    private static final int ADMINISTRATORS = 7321;
    private static final int PINNED = 7322;
    private static final int LOCAL = 7323;

    private ProfileMenu() {
    }

    public static boolean showsRecent(TLRPC.Chat chat) {
        return Extras.recentActionsShortcut.get() && chat != null && ChatObject.isChannel(chat) && (chat.creator || ChatObject.hasAdminRights(chat));
    }

    public static boolean showsLists(TLRPC.Chat chat) {
        return Extras.adminListsForAllAdmins.get() && chat != null && ChatObject.hasAdminRights(chat);
    }

    private static boolean isPinHidden(int account, long dialogId, int pinned) {
        return pinned != 0 && MessagesController.getNotificationsSettings(account).getInt("pin_" + dialogId, 0) != 0;
    }

    public static void add(int account, ActionBarMenuItem menu, long dialogId, TLRPC.Chat chat, TLRPC.ChatFull chatInfo, TLRPC.UserFull userInfo) {
        final int pinned = chatInfo != null ? chatInfo.pinned_msg_id : userInfo != null ? userInfo.pinned_msg_id : 0;
        if (Extras.hiddenPinnedMenuItem.get() && isPinHidden(account, dialogId, pinned)) {
            menu.addSubItem(PINNED, R.drawable.msg_pin, get("extras.profile.showPinned"));
        }
        if (chat == null) {
            return;
        }
        if (Extras.administratorsMenuItem.get() && !ChatObject.isNotInChat(chat) && (chat.megagroup || !ChatObject.isChannel(chat))) {
            menu.addSubItem(ADMINISTRATORS, R.drawable.msg_admins, get("extras.profile.administrators"));
        }
        final boolean local = LocalCreator.channels.contains(account, dialogId);
        if (local || LocalCreator.isOffered(chat)) {
            menu.addSubItem(LOCAL, local ? R.drawable.msg_viewchats : R.drawable.msg_edit, get(local ? "chats.localCreator.disable" : "chats.localCreator.enable"));
        }
        if (showsRecent(chat)) {
            menu.addSubItem(RECENT, R.drawable.msg_log, get("extras.profile.recentActions"));
        }
    }

    public static boolean onClick(BaseFragment fragment, int id, long dialogId, TLRPC.Chat chat, TLRPC.ChatFull chatInfo) {
        if (id == RECENT && chat != null) {
            fragment.presentFragment(new ChannelAdminLogActivity(chat));
        } else if (id == ADMINISTRATORS && chat != null) {
            final Bundle args = new Bundle();
            args.putLong("chat_id", chat.id);
            args.putInt("type", ChatUsersActivity.TYPE_ADMIN);
            final ChatUsersActivity users = new ChatUsersActivity(args);
            users.setInfo(chatInfo);
            fragment.presentFragment(users);
        } else if (id == LOCAL && chat != null) {
            LocalCreator.toggle(fragment.getCurrentAccount(), dialogId);
            PureScreen.toast(fragment, get(LocalCreator.channels.contains(fragment.getCurrentAccount(), dialogId) ? "chats.localCreator.enabled" : "chats.localCreator.disabled"));
        } else if (id == PINNED) {
            showPinned(fragment, dialogId);
        } else {
            return false;
        }
        return true;
    }

    private static void showPinned(BaseFragment fragment, long dialogId) {
        final SharedPreferences preferences = MessagesController.getNotificationsSettings(fragment.getCurrentAccount());
        preferences.edit().remove("pin_" + dialogId).apply();
        fragment.getNotificationCenter().postNotificationName(NotificationCenter.notificationsSettingsUpdated);
        if (fragment.getParentLayout() != null) {
            final List<BaseFragment> stack = fragment.getParentLayout().getFragmentStack();
            final int index = stack.indexOf(fragment);
            if (index > 0 && stack.get(index - 1) instanceof ChatActivity && ((ChatActivity) stack.get(index - 1)).getDialogId() == dialogId) {
                fragment.finishFragment();
                return;
            }
        }
        fragment.presentFragment(ChatActivity.of(dialogId));
    }
}
