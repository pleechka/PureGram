package org.puregram.ghost;

import org.puregram.core.Peers;
import org.puregram.core.PureStrings;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public final class SendDelay {

    public static final int MIN = 12;
    public static final int MAX = 180;

    private static final Map<Integer, Boolean> issued = new LinkedHashMap<Integer, Boolean>() {
        @Override
        protected boolean removeEldestEntry(Entry<Integer, Boolean> eldest) {
            return size() > 200;
        }
    };
    private static String lastGroup;
    private static int lastGroupDate;

    private SendDelay() {
    }

    private static int seconds(int account) {
        return Math.max(MIN, Math.min(MAX, GhostSettings.sendDelaySeconds.get(account)));
    }

    private static int issue(int account) {
        final int date = ConnectionsManager.getInstance(account).getCurrentTime() + seconds(account);
        synchronized (issued) {
            issued.put(date, true);
        }
        return date;
    }

    private static boolean isIssued(int date) {
        synchronized (issued) {
            return issued.containsKey(date);
        }
    }

    private static boolean allowed(int account, long peer) {
        return GhostSettings.sendDelay.get(account) && peer != 0 && peer != UserConfig.getInstance(account).getClientUserId()
            && !DialogObject.isEncryptedDialog(peer) && Peers.kind(account, peer) != Peers.BOT
            && !MessagesController.getInstance(account).isMonoForum(peer)
            && MessagesController.getInstance(account).getSendPaidMessagesStars(peer) <= 0;
    }

    public static void apply(int account, SendMessagesHelper.SendMessageParams params) {
        if (params.scheduleDate != 0 || params.retryMessageObject != null || params.ttl != 0 || params.payStars > 0 || params.stars > 0
            || params.sendingStory != null || params.replyToStoryItem != null || params.quick_reply_shortcut != null || params.quick_reply_shortcut_id != 0
            || params.sendMessageChatArguments != null && (params.sendMessageChatArguments.quickReplyShortcut != null || params.sendMessageChatArguments.quickReplyShortcutId != 0 || params.sendMessageChatArguments.welcomeMessageChatId != 0)
            || params.replyToMsg != null && params.replyToMsg.isEphemeral() || params.location instanceof TLRPC.TL_messageMediaGeoLive || !allowed(account, params.peer)) {
            return;
        }
        final String group = params.params == null ? null : params.params.get("groupId");
        if (group != null && !"0".equals(group)) {
            if (!group.equals(lastGroup)) {
                lastGroup = group;
                lastGroupDate = issue(account);
            }
            params.scheduleDate = lastGroupDate;
        } else {
            params.scheduleDate = issue(account);
        }
    }

    public static int forForward(int account, long peer, int scheduleDate, long payStars) {
        return scheduleDate != 0 || payStars > 0 || !allowed(account, peer) ? 0 : issue(account);
    }

    private static int refreshed(int account, int date) {
        return isIssued(date) && date < ConnectionsManager.getInstance(account).getCurrentTime() + MIN - 1 ? issue(account) : date;
    }

    static void refresh(int account, TLObject request) {
        if (request instanceof TLRPC.TL_messages_sendMedia) {
            final TLRPC.TL_messages_sendMedia send = (TLRPC.TL_messages_sendMedia) request;
            send.schedule_date = refreshed(account, send.schedule_date);
        } else if (request instanceof TLRPC.TL_messages_sendMultiMedia) {
            final TLRPC.TL_messages_sendMultiMedia send = (TLRPC.TL_messages_sendMultiMedia) request;
            send.schedule_date = refreshed(account, send.schedule_date);
        } else if (request instanceof TLRPC.TL_messages_sendMessage) {
            final TLRPC.TL_messages_sendMessage send = (TLRPC.TL_messages_sendMessage) request;
            send.schedule_date = refreshed(account, send.schedule_date);
        }
    }

    public static boolean onQueued(BaseFragment fragment, ArrayList<MessageObject> messages) {
        if (messages.isEmpty() || messages.get(0).messageOwner == null || !isIssued(messages.get(0).messageOwner.date)) {
            return false;
        }
        if (BulletinFactory.canShowBulletin(fragment)) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.timer_3, PureStrings.plural("android.sendDelay.queued", seconds(fragment.getCurrentAccount()))).show();
        }
        return true;
    }
}
