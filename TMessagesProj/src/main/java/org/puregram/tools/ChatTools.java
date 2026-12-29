package org.puregram.tools;

import static org.puregram.core.PureStrings.get;

import android.os.Bundle;

import org.puregram.core.Peers;
import org.puregram.spy.SpyUi;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.DialogsActivity;

public final class ChatTools {

    private ChatTools() {
    }

    public static void buildMenu(PureScreen screen, Rows rows) {
        rows.action(get("chatTools.menu.title"), get("chatTools.menu.info"), () -> pick(screen, Screen::new)).icon(R.drawable.msg_stats).keywords(get("chatTools.menu.keywords"));
    }

    public static void buildChat(Rows rows, long dialogId) {
        rows.link(get("chatTools.menu.title"), get("chatTools.menu.info"), () -> new Screen(dialogId)).icon(R.drawable.msg_stats);
    }

    public static void pick(BaseFragment fragment, Utilities.CallbackReturn<Long, BaseFragment> screen) {
        final Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putBoolean("checkCanWrite", false);
        args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_DEFAULT);
        final DialogsActivity picker = new DialogsActivity(args);
        picker.setDelegate((dialogs, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topics) -> {
            if (!dids.isEmpty()) {
                dialogs.presentFragment(screen.run(dids.get(0).dialogId), true);
            }
            return true;
        });
        fragment.presentFragment(picker);
    }

    public static class Screen extends PureScreen {

        private final long dialogId;

        public Screen(long dialogId) {
            this.dialogId = dialogId;
        }

        @Override
        public CharSequence getTitle() {
            return get("chatTools.menu.title");
        }

        @Override
        public void build(Rows rows) {
            rows.header(Peers.name(currentAccount, dialogId));
            rows.link(get("chatTools.statistics.title"), null, () -> new StatisticsScreen(dialogId)).icon(R.drawable.msg_stats);
            rows.footer(get("chatTools.statistics.info"));
            if (DialogObject.isEncryptedDialog(dialogId)) {
                return;
            }
            rows.action(get("chatTools.message.title"), null, () -> askMessage(this, dialogId)).icon(R.drawable.msg_search);
            rows.footer(get("chatTools.message.info"));
            rows.link(get("chatTools.duplicates.title"), null, () -> new DuplicatesScreen(dialogId)).icon(R.drawable.msg_gallery);
            rows.footer(get("chatTools.duplicates.info"));
        }
    }

    private static void askMessage(BaseFragment fragment, long dialogId) {
        Prompt.show(fragment, get("chatTools.message.title"), get("chatTools.message.prompt"), "12345", "", 12, false, value -> {
            final String text = value.trim();
            if (text.isEmpty()) {
                return;
            }
            int mid;
            try {
                mid = Integer.parseInt(text.startsWith("#") ? text.substring(1) : text);
            } catch (NumberFormatException e) {
                mid = 0;
            }
            if (mid <= 0) {
                PureScreen.toast(fragment, get("chatTools.message.wrong"));
                return;
            }
            open(fragment, dialogId, mid);
        });
    }

    static void open(BaseFragment fragment, long dialogId, int mid) {
        final int account = fragment.getCurrentAccount();
        final MessagesController controller = MessagesController.getInstance(account);
        final TLRPC.Chat chat = dialogId < 0 ? controller.getChat(-dialogId) : null;
        final TLObject method;
        if (ChatObject.isChannel(chat)) {
            final TLRPC.TL_channels_getMessages request = new TLRPC.TL_channels_getMessages();
            request.channel = controller.getInputChannel(chat.id);
            request.id.add(mid);
            method = request;
        } else {
            final TLRPC.TL_messages_getMessages request = new TLRPC.TL_messages_getMessages();
            request.id.add(mid);
            method = request;
        }
        ConnectionsManager.getInstance(account).sendRequest(method, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            TLRPC.Message found = null;
            if (response instanceof TLRPC.messages_Messages) {
                final TLRPC.messages_Messages messages = (TLRPC.messages_Messages) response;
                controller.putUsers(messages.users, false);
                controller.putChats(messages.chats, false);
                for (TLRPC.Message message : messages.messages) {
                    if (message.id == mid && !(message instanceof TLRPC.TL_messageEmpty) && MessageObject.getDialogId(message) == dialogId) {
                        found = message;
                    }
                }
            }
            if (found == null) {
                PureScreen.toast(fragment, get("chatTools.message.notFound"));
            } else if (chat != null && chat.forum) {
                ForumUtilities.openTopic(fragment, chat.id, controller.getTopicsController().findTopic(chat.id, MessageObject.getTopicId(account, found, true)), mid);
            } else {
                SpyUi.openChat(fragment, dialogId, mid);
            }
        }));
    }
}
