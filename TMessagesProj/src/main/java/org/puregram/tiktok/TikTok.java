package org.puregram.tiktok;

import static org.puregram.core.PureStrings.get;

import org.puregram.core.Setting;
import org.puregram.ui.Rows;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessageSuggestionParams;
import org.telegram.messenger.R;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ItemOptions;

import java.util.ArrayList;

public final class TikTok {

    public static final Setting.Bool enabled = new Setting.Bool("tikTok.isEnabled", false);
    public static final Setting.Bool autoSend = new Setting.Bool("tikTok.autoSend", false);
    public static final Setting.Bool saveToGallery = new Setting.Bool("tikTok.saveToPhotos", false);

    private TikTok() {
    }

    public static boolean onSending(ChatActivity chat, CharSequence text, MessageObject reply, MessageObject thread, ChatActivity.ReplyQuote quote, boolean notify, int scheduleDate, int scheduleRepeatPeriod, long payStars, long monoForumPeer, MessageSuggestionParams suggestion) {
        if (!enabled.get() || chat == null || text == null || chat.getDialogId() == 0) {
            return false;
        }
        final ArrayList<TikTokLinks.Link> links = TikTokLinks.find(text);
        if (links.isEmpty()) {
            return false;
        }
        final TikTokJobs.Target target = new TikTokJobs.Target();
        target.account = chat.getCurrentAccount();
        target.dialogId = chat.getDialogId();
        target.topicId = chat.isTopic ? chat.getTopicId() : 0;
        target.thread = thread;
        target.notify = notify;
        target.scheduleDate = scheduleDate;
        target.scheduleRepeatPeriod = scheduleRepeatPeriod;
        target.payStars = payStars;
        target.monoForumPeer = monoForumPeer;
        target.arguments = chat.getMessageChatSendParams();
        if (!autoSend.get()) {
            for (TikTokLinks.Link link : links) {
                TikTokJobs.start(link, target, saveToGallery.get());
            }
            return false;
        }
        for (int i = 0; i < links.size(); i++) {
            final TikTokJobs.Target own = i == 0 ? target : target.copy();
            if (i == 0) {
                own.reply = reply;
                own.quote = quote;
                own.suggestion = suggestion;
                own.original = text;
                own.caption = TikTokLinks.without(text);
            }
            TikTokJobs.startInstead(links.get(i), own, saveToGallery.get());
        }
        return true;
    }

    public static void addLinkItem(ChatActivity chat, ItemOptions options, String url) {
        final TikTokLinks.Link link = enabled.get() ? TikTokLinks.parse(url) : null;
        if (link == null) {
            return;
        }
        options.add(R.drawable.msg_download, get("tikTok.link.download"), () -> {
            final TikTokJobs.Target target = new TikTokJobs.Target();
            target.account = chat.getCurrentAccount();
            target.dialogId = chat.getDialogId();
            target.topicId = chat.isTopic ? chat.getTopicId() : 0;
            target.thread = chat.getThreadMessage();
            target.arguments = chat.getMessageChatSendParams();
            TikTokJobs.start(link, target, true);
        });
    }

    public static void build(Rows rows, Runnable update) {
        rows.header(get("tikTok.menu.header"));
        rows.toggle(enabled.get(), get("tikTok.menu.enable"), get("tikTok.menu.enableInfo"), value -> {
            enabled.set(value);
            update.run();
        }).keywords(get("tikTok.menu.keywords"));
        if (enabled.get()) {
            rows.toggle(autoSend, get("tikTok.menu.autoSend"), get("tikTok.menu.autoSendInfo"));
            rows.toggle(saveToGallery, get("tikTok.menu.saveToPhotos"), get("tikTok.menu.saveToPhotosInfo"));
        }
        rows.footer(get("tikTok.menu.footer"));
    }
}
