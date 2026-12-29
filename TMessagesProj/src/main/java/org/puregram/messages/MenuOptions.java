package org.puregram.messages;

import static org.puregram.core.PureStrings.get;

import org.puregram.core.Setting;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ChatRightsEditActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;

public final class MenuOptions {

    public static final int SAVE_TO_CLOUD = 7210;
    public static final int FORWARD_WITHOUT_AUTHOR = 7211;
    public static final int RESTRICT = 7212;
    public static final int HIDE_AUTHOR = 7213;
    public static final int SHOW_AUTHOR = 7214;

    static final class Item {
        final String key;
        final int[] options;
        final int title;
        final String pureTitle;
        final Setting.Bool shown;

        Item(String key, Setting.Bool shown, String pureTitle, int title, int... options) {
            this.key = key;
            this.shown = shown;
            this.pureTitle = pureTitle;
            this.title = title;
            this.options = options;
        }

        CharSequence name() {
            return pureTitle != null ? get(pureTitle) : LocaleController.getString(title);
        }

        boolean has(int option) {
            for (int item : options) {
                if (item == option) {
                    return true;
                }
            }
            return false;
        }
    }

    static final Item[] ITEMS = {
        new Item("reply", MessagesSettings.menuReply, "messageMenu.menu.reply", 0, ChatActivity.OPTION_REPLY),
        new Item("copy", null, null, R.string.Copy, ChatActivity.OPTION_COPY),
        new Item("replies", MessagesSettings.menuReplies, "messageMenu.menu.replies", 0, ChatActivity.OPTION_VIEW_REPLIES_OR_THREAD),
        new Item("link", null, null, R.string.CopyLink, ChatActivity.OPTION_COPY_LINK),
        new Item("saveMedia", MessagesSettings.menuSaveMedia, "messageMenu.menu.saveMedia", 0, ChatActivity.OPTION_SAVE_TO_GALLERY),
        new Item("edit", null, null, R.string.Edit, ChatActivity.OPTION_EDIT),
        new Item("pin", MessagesSettings.menuPin, "messageMenu.menu.pin", 0, ChatActivity.OPTION_PIN, ChatActivity.OPTION_UNPIN),
        new Item("forward", null, null, R.string.Forward, ChatActivity.OPTION_FORWARD),
        new Item("saveToCloud", MessagesSettings.menuSaveToCloud, "messageMenu.menu.saveToCloud", 0, SAVE_TO_CLOUD),
        new Item("forwardWithoutAuthor", MessagesSettings.menuForwardWithoutAuthor, "messageMenu.menu.forwardWithoutAuthor", 0, FORWARD_WITHOUT_AUTHOR),
        new Item("restrict", MessagesSettings.menuRestrict, "messageMenu.menu.restrict", 0, RESTRICT),
        new Item("report", MessagesSettings.menuReport, "messageMenu.menu.report", 0, ChatActivity.OPTION_REPORT_CHAT),
        new Item("delete", null, null, R.string.Delete, ChatActivity.OPTION_DELETE),
    };

    private MenuOptions() {
    }

    static ArrayList<Item> ordered() {
        final ArrayList<Item> left = new ArrayList<>(java.util.Arrays.asList(ITEMS));
        final ArrayList<Item> result = new ArrayList<>();
        for (String key : MessagesSettings.menuOrder.get().split(",")) {
            for (int i = 0; i < left.size(); i++) {
                if (left.get(i).key.equals(key)) {
                    result.add(left.remove(i));
                    break;
                }
            }
        }
        result.addAll(left);
        return result;
    }

    static void saveOrder(ArrayList<Item> items) {
        final StringBuilder builder = new StringBuilder();
        boolean changed = false;
        for (int i = 0; i < items.size(); i++) {
            builder.append(i == 0 ? "" : ",").append(items.get(i).key);
            changed |= items.get(i) != ITEMS[i];
        }
        MessagesSettings.menuOrder.set(changed ? builder.toString() : "");
    }

    private static long author(MessageObject message) {
        return message.messageOwner.from_id == null ? 0 : MessageObject.getPeerId(message.messageOwner.from_id);
    }

    public static void fill(ChatActivity chat, MessageObject message, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        ForwardOptions.cancelOnce();
        if (message == null || message.messageOwner == null || message.scheduled || message.isSponsored() || !chat.pureKeepsMessages() || options.isEmpty()) {
            return;
        }
        final int account = message.currentAccount;
        final boolean custom = MessagesSettings.customMenu.get();
        if (custom) {
            for (int i = options.size() - 1; i >= 0; i--) {
                for (Item item : ITEMS) {
                    if (item.shown != null && !item.shown.get() && item.has(options.get(i))) {
                        options.remove(i);
                        items.remove(i);
                        icons.remove(i);
                        break;
                    }
                }
            }
            final int forward = options.indexOf(ChatActivity.OPTION_FORWARD);
            if (forward >= 0) {
                int position = forward + 1;
                if (MessagesSettings.menuSaveToCloud.get() && message.getDialogId() != UserConfig.getInstance(account).getClientUserId()) {
                    add(position++, SAVE_TO_CLOUD, get("messageMenu.menu.saveToCloud"), R.drawable.msg_saved, icons, items, options);
                }
                if (MessagesSettings.menuForwardWithoutAuthor.get()) {
                    add(position, FORWARD_WITHOUT_AUTHOR, get("messageMenu.menu.forwardWithoutAuthor"), R.drawable.msg_forward, icons, items, options);
                }
            }
            final TLRPC.Chat group = chat.getCurrentChat();
            if (MessagesSettings.menuRestrict.get() && group != null && group.megagroup && !message.isOutOwner() && author(message) > 0 && ChatObject.canBlockUsers(group)) {
                add(beforeDelete(options), RESTRICT, get("messageMenu.menu.restrict"), R.drawable.msg_block2, icons, items, options);
            }
        }
        if (MessagesSettings.keywordFilter.get() && chat.getCurrentChat() != null && !message.isOutOwner() && message.messageOwner.action == null) {
            final long author = author(message);
            if (author != 0 && author != message.getDialogId()) {
                final boolean hidden = MessagesSettings.hiddenAuthors.contains(account, author);
                add(beforeDelete(options), hidden ? SHOW_AUTHOR : HIDE_AUTHOR, get(hidden ? "chats.hiddenAuthors.show" : "chats.hiddenAuthors.hide"), R.drawable.msg_archive_hide, icons, items, options);
            }
        }
        if (custom && !MessagesSettings.menuOrder.get().isEmpty()) {
            sort(icons, items, options);
        }
    }

    private static int beforeDelete(ArrayList<Integer> options) {
        int index = options.indexOf(ChatActivity.OPTION_REPORT_CHAT);
        if (index < 0) {
            index = options.indexOf(ChatActivity.OPTION_DELETE);
        }
        return index < 0 ? options.size() : index;
    }

    private static void add(int position, int option, CharSequence title, int icon, ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        items.add(position, title);
        options.add(position, option);
        icons.add(position, icon);
    }

    private static void sort(ArrayList<Integer> icons, ArrayList<CharSequence> items, ArrayList<Integer> options) {
        final ArrayList<Integer> places = new ArrayList<>();
        final ArrayList<Integer> known = new ArrayList<>();
        for (Item item : ordered()) {
            for (int option : item.options) {
                final int index = options.indexOf(option);
                if (index >= 0) {
                    known.add(index);
                    places.add(index);
                }
            }
        }
        java.util.Collections.sort(places);
        final ArrayList<Integer> oldIcons = new ArrayList<>(icons);
        final ArrayList<CharSequence> oldItems = new ArrayList<>(items);
        final ArrayList<Integer> oldOptions = new ArrayList<>(options);
        for (int i = 0; i < places.size(); i++) {
            icons.set(places.get(i), oldIcons.get(known.get(i)));
            items.set(places.get(i), oldItems.get(known.get(i)));
            options.set(places.get(i), oldOptions.get(known.get(i)));
        }
    }

    public static boolean perform(ChatActivity chat, int option, MessageObject message, MessageObject.GroupedMessages group) {
        final int account = message.currentAccount;
        switch (option) {
            case SAVE_TO_CLOUD: {
                final ArrayList<MessageObject> messages = new ArrayList<>();
                if (group != null) {
                    messages.addAll(group.messages);
                } else {
                    messages.add(message);
                }
                SendMessagesHelper.getInstance(account).sendMessage(messages, UserConfig.getInstance(account).getClientUserId(), false, false, true, 0, 0L);
                if (BulletinFactory.canShowBulletin(chat)) {
                    BulletinFactory.of(chat).createSimpleBulletin(R.raw.saved_messages, get("messageMenu.savedToCloud")).show();
                }
                return true;
            }
            case RESTRICT:
                restrict(chat, message);
                return true;
            case HIDE_AUTHOR:
                MessagesSettings.hiddenAuthors.put(account, author(message), true);
                PureScreen.toast(chat, get("chats.hiddenAuthors.hidden"));
                return true;
            case SHOW_AUTHOR:
                MessagesSettings.hiddenAuthors.put(account, author(message), false);
                return true;
            default:
                return false;
        }
    }

    private static void restrict(ChatActivity chat, MessageObject message) {
        final int account = message.currentAccount;
        final TLRPC.Chat group = chat.getCurrentChat();
        final long userId = author(message);
        final TLRPC.TL_channels_getParticipant request = new TLRPC.TL_channels_getParticipant();
        request.channel = MessagesController.getInputChannel(group);
        request.participant = MessagesController.getInstance(account).getInputPeer(userId);
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            TLRPC.TL_chatBannedRights rights = null;
            boolean present = false;
            if (response instanceof TLRPC.TL_channels_channelParticipant) {
                final TLRPC.ChannelParticipant participant = ((TLRPC.TL_channels_channelParticipant) response).participant;
                if (participant instanceof TLRPC.TL_channelParticipantCreator || participant instanceof TLRPC.TL_channelParticipantAdmin && !participant.can_edit) {
                    PureScreen.toast(chat, LocaleController.getString(R.string.UserRestrictionsCantModify));
                    return;
                }
                rights = participant.banned_rights;
                present = !(participant instanceof TLRPC.TL_channelParticipantLeft);
            }
            chat.presentFragment(new ChatRightsEditActivity(userId, group.id, null, group.default_banned_rights, rights, "", ChatRightsEditActivity.TYPE_BANNED, true, !present, null));
        }));
    }
}
