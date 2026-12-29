package org.puregram.messages;

import android.view.View;
import android.view.ViewConfiguration;

import org.puregram.look.LookSettings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;

public final class TripleTap {

    private static View view;
    private static Runnable pending;

    private TripleTap() {
    }

    public static MessageObject message(ChatActivity fragment, View view) {
        if ("off".equals(LookSettings.tripleTap.get()) || !(view instanceof ChatMessageCell) || !fragment.pureKeepsMessages() || fragment.getActionBar() == null || fragment.getActionBar().isActionModeShowed()) {
            return null;
        }
        final MessageObject message = ((ChatMessageCell) view).getMessageObject();
        return message != null && (message.getId() > 0 || fragment.getCurrentEncryptedChat() != null) && message.isSent() && !message.isSponsored() && message.canDeleteMessage(false, fragment.getCurrentChat()) ? message : null;
    }

    public static void second(View tapped, Runnable doubleTap) {
        cancel();
        view = tapped;
        AndroidUtilities.runOnUIThread(pending = () -> {
            pending = null;
            view = null;
            doubleTap.run();
        }, ViewConfiguration.getDoubleTapTimeout() + 100);
    }

    private static void cancel() {
        if (pending != null) {
            AndroidUtilities.cancelRunOnUIThread(pending);
        }
        pending = null;
        view = null;
    }

    public static boolean third(ChatActivity fragment, View tapped) {
        if (pending == null || view != tapped) {
            return false;
        }
        cancel();
        final MessageObject message = message(fragment, tapped);
        if (message == null) {
            return false;
        }
        final ArrayList<Integer> ids = new ArrayList<>();
        ids.add(message.getId());
        final ArrayList<Long> random = new ArrayList<>();
        final TLRPC.EncryptedChat secret = fragment.getCurrentEncryptedChat();
        if (secret != null && message.messageOwner.random_id != 0) {
            random.add(message.messageOwner.random_id);
        }
        MessagesController.getInstance(fragment.getCurrentAccount()).deleteMessages(ids, random.isEmpty() ? null : random, secret, message.getDialogId(), 0, "everyone".equals(LookSettings.tripleTap.get()), 0);
        return true;
    }
}
