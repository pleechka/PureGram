package org.puregram.messages;

import org.puregram.core.Setting;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;

public final class ChatHooks {

    private ChatHooks() {
    }

    public static boolean hidesChannelButton(TLRPC.Chat chat, boolean plainChat) {
        return plainChat && MessagesSettings.hideChannelButton.get() && ChatObject.isChannelAndNotMegaGroup(chat) && !ChatObject.isNotInChat(chat) && !ChatObject.canWriteToChat(chat);
    }

    public static boolean canEdit(MessageObject message, TLRPC.Chat chat) {
        return MessagesSettings.doubleTapToEdit.get() && message != null && message.isOut() && !message.isDateObject && !message.isSending() && !message.isEditing() && message.getId() > 0
            && message.type != MessageObject.TYPE_STORY && message.type != MessageObject.TYPE_POLL && message.canEditMessage(chat);
    }

    public static boolean noDeleteEffect() {
        return MessagesSettings.noDeleteEffect.get();
    }

    public static boolean setSendByEnter(boolean value) {
        MessagesController.getGlobalMainSettings().edit().putBoolean("send_by_enter", value).apply();
        return value;
    }

    public static boolean sendByEnter() {
        return MessagesController.getGlobalMainSettings().getBoolean("send_by_enter", false);
    }

    public static ChatActivity.ReplyQuote quote(ChatActivity chat, MessageObject message) {
        return AutoQuote.of(chat, message);
    }

    public static float alpha(MessageObject message) {
        return Filters.dims(message) ? .35f : 1f;
    }

    public static CharSequence preview(MessageObject message) {
        if (org.puregram.ghost.BlockedAuthors.hides(message)) {
            return org.puregram.core.PureStrings.get("ghostMode.blocked.hiddenPreview");
        }
        return Filters.hides(message) ? org.puregram.core.PureStrings.get("chats.keywords.hiddenPreview") : null;
    }

    public static boolean revealsSpoilers(android.view.View view) {
        return MessagesSettings.revealSpoilers.get() && !(view instanceof android.widget.EditText);
    }

    public static void start() {
        Setting.observe(setting -> {
            if (setting != MessagesSettings.removeAds && setting != MessagesSettings.hideJoined) {
                return;
            }
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (!UserConfig.getInstance(account).isClientActivated()) {
                    continue;
                }
                if (setting == MessagesSettings.removeAds) {
                    Ads.onChanged(account);
                } else {
                    final int target = account;
                    org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                        MessagesController.getInstance(target).sortDialogs(null);
                        org.telegram.messenger.NotificationCenter.getInstance(target).postNotificationName(org.telegram.messenger.NotificationCenter.dialogsNeedReload, true);
                    });
                }
            }
        });
    }
}
