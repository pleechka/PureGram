package org.puregram.ghost;

import static org.puregram.core.PureStrings.get;

import android.widget.FrameLayout;

import org.puregram.messages.Restrictions;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.HashSet;

public final class GhostMenus {

    private static final int READ = 7221;
    private static final int READ_MEDIA = 7222;
    private static final int MARK_OPENED = 7223;

    private static final HashSet<String> reported = new HashSet<>();

    private GhostMenus() {
    }

    private static String key(MessageObject message) {
        return message.currentAccount + "_" + message.getDialogId() + "_" + message.getId();
    }

    private static MessageObject last(MessageObject message, MessageObject.GroupedMessages group) {
        MessageObject result = message;
        if (group != null) {
            for (MessageObject item : group.messages) {
                if (result == null || item.getId() > result.getId()) {
                    result = item;
                }
            }
        }
        return result;
    }

    public static void fill(ChatActivity chat, MessageObject selected, MessageObject.GroupedMessages group, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        final MessageObject message = last(selected, group);
        if (message == null || message.messageOwner == null || message.isOut() || message.scheduled || message.isSponsored() || message.isEphemeral() || message.messageOwner.action != null || !chat.pureKeepsMessages()) {
            return;
        }
        final int account = message.currentAccount;
        final long dialogId = message.getDialogId();
        final boolean secret = DialogObject.isEncryptedDialog(dialogId);
        if (dialogId == UserConfig.getInstance(account).getClientUserId() || !secret && message.getId() <= 0) {
            return;
        }
        final boolean hides = Ghost.hides(account, Ghost.READS, dialogId);
        int position = 0;
        if (hides && !GhostReads.knownRead(account, dialogId, chat.getTopicId(), message.getId())) {
            position = add(position, READ, "ghostMode.action.read", R.drawable.msg_markread, icons, items, options);
        }
        if (secret || !message.isContentUnread() || !Restrictions.isTimed(message) || reported.contains(key(message))) {
            return;
        }
        if (hides) {
            add(position, READ_MEDIA, "ghostMode.action.readMedia", R.drawable.msg_views, icons, items, options);
        } else {
            add(position, MARK_OPENED, "restrictions.keptMedia.markOpened", R.drawable.msg_views, icons, items, options);
        }
    }

    private static int add(int position, int option, String title, int icon, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        items.add(position, get(title));
        options.add(position, option);
        icons.add(position, icon);
        return position + 1;
    }

    public static boolean perform(ChatActivity chat, int option, MessageObject selected, MessageObject.GroupedMessages group) {
        if (option < READ || option > MARK_OPENED) {
            return false;
        }
        final MessageObject message = last(selected, group);
        if (option == READ) {
            GhostReads.readMessage(message, chat.getTopicId(), done -> PureScreen.toast(chat, get(done ? "ghostMode.action.readDone" : "ghostMode.action.failed")));
            return true;
        }
        final boolean ghost = option == READ_MEDIA;
        GhostReads.readContents(message, done -> {
            if (done) {
                reported.add(key(message));
            }
            PureScreen.toast(chat, get(done ? ghost ? "ghostMode.action.readMediaDone" : "restrictions.keptMedia.markedOpened" : ghost ? "ghostMode.action.failed" : "restrictions.keptMedia.failed"));
        });
        return true;
    }

    public static void story(ActionBarPopupWindow.ActionBarPopupWindowLayout popup, Theme.ResourcesProvider resources, FrameLayout container, int account, long dialogId, TL_stories.StoryItem story, Runnable dismiss) {
        if (story == null || dialogId == UserConfig.getInstance(account).getClientUserId() || !Ghost.hides(account, Ghost.STORIES, dialogId)) {
            return;
        }
        ActionBarMenuItem.addItem(popup, R.drawable.msg_views, get("ghostMode.action.readStory"), false, resources).setOnClickListener(view -> {
            dismiss.run();
            GhostReads.readStory(account, dialogId, story, done ->
                BulletinFactory.of(container, resources).createSimpleBulletin(done ? R.raw.contact_check : R.raw.error, get(done ? "ghostMode.action.readStoryDone" : "ghostMode.action.failed")).show());
        });
    }
}
