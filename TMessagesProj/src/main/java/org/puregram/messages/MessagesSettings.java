package org.puregram.messages;

import org.puregram.core.Setting;

public final class MessagesSettings {

    public static final Setting.Bool removeAds = new Setting.Bool("ads.remove", true);
    public static final Setting.Bool revealSpoilers = new Setting.Bool("restrictions.revealSpoilers", false);

    public static final Setting.Bool wordReplacement = new Setting.Bool("sending.wordReplacement", false);
    public static final Setting.Json replacementRules = new Setting.Json("sending.wordReplacementRules", false);
    public static final Setting.Bool antiCaps = new Setting.Bool("sending.antiCaps", false);
    public static final Setting.Bool hyperlink = new Setting.Bool("sending.hyperlinkSpoof", false);
    public static final Setting.Str hyperlinkTarget = new Setting.Str("sending.hyperlinkTarget", "", true);
    public static final Setting.Bool autoQuote = new Setting.Bool("sending.autoQuoteReply", false);
    public static final Setting.Bool autoQuoteSkipComments = new Setting.Bool("sending.autoQuoteSkipComments", true);
    public static final Setting.Bool anonymousStickers = new Setting.Bool("sending.anonymousStickers", false);
    public static final Setting.Bool withoutVia = new Setting.Bool("sending.sendWithoutViaBot", false);
    public static final Setting.Bool keepBotCaption = new Setting.Bool("sending.keepInlineBotCaption", true);
    public static final Setting.Bool hideSendAs = new Setting.Bool("sending.hideSendAsButton", false);
    public static final Setting.Bool hideAi = new Setting.Bool("sending.hideAIButton", false);
    public static final Setting.Bool renameFiles = new Setting.Bool("sending.renameFiles", true);
    public static final Setting.Bool rememberForward = new Setting.Bool("sending.rememberForwardOptions", true);
    public static final Setting.Bool forwardHideNames = new Setting.Bool("sending.forwardHideNames", false);
    public static final Setting.Bool forwardHideCaptions = new Setting.Bool("sending.forwardHideCaptions", false);
    public static final Setting.Str silent = new Setting.Str("sending.silent", "never");

    public static final Setting.Str translationService = new Setting.Str("translation.service", "telegram");
    public static final Setting.Bool googleAccepted = new Setting.Bool("translation.thirdPartyAccepted", false);
    public static final Setting.Bool photoTranslation = new Setting.Bool("translation.photo", false);
    public static final Setting.Bool quickTranslate = new Setting.Bool("translation.quickButton", false);
    public static final Setting.Bool translateBeforeSending = new Setting.Bool("translation.beforeSending", false);
    public static final Setting.Str sendingLanguage = new Setting.Str("translation.beforeSendingLanguage", "en");
    public static final Setting.Json chatLanguages = new Setting.Json("translation.outgoingLanguages", true);
    public static final Setting.Bool photoTranslation = new Setting.Bool("translation.photo", false);

    public static final Setting.Bool customMenu = new Setting.Bool("messageMenu.custom", true);
    public static final Setting.Bool menuSaveToCloud = new Setting.Bool("messageMenu.saveToCloud", true);
    public static final Setting.Bool menuForwardWithoutAuthor = new Setting.Bool("messageMenu.forwardWithoutAuthor", true);
    public static final Setting.Bool menuRestrict = new Setting.Bool("messageMenu.restrict", true);
    public static final Setting.Bool menuReply = new Setting.Bool("messageMenu.reply", true);
    public static final Setting.Bool menuPin = new Setting.Bool("messageMenu.pin", true);
    public static final Setting.Bool menuReport = new Setting.Bool("messageMenu.report", true);
    public static final Setting.Bool menuSaveMedia = new Setting.Bool("messageMenu.saveMedia", true);
    public static final Setting.Bool menuReplies = new Setting.Bool("messageMenu.replies", true);
    public static final Setting.Str menuOrder = new Setting.Str("android.messageMenu.order", "");

    public static final Setting.Bool doubleTapToEdit = new Setting.Bool("gestures.doubleTapToEdit", false);

    public static final Setting.Bool unlimitedSearch = new Setting.Bool("chats.unlimitedSearchHistory", false);
    public static final Setting.Bool hideGreeting = new Setting.Bool("chats.hideGreetingSticker", false);
    public static final Setting.Bool hideJoined = new Setting.Bool("chats.hideJoinedContacts", true);
    public static final Setting.Bool keywordFilter = new Setting.Bool("chats.keywordFilter", false);
    public static final Setting.Json keywords = new Setting.Json("chats.keywords", false);
    public static final Setting.Bool keywordHide = new Setting.Bool("chats.keywordHide", false);
    public static final Setting.LongSet hiddenAuthors = new Setting.LongSet("chats.hiddenAuthors", true);
    public static final Setting.Bool hideChannelButton = new Setting.Bool("chats.hideChannelBottomButton", false);
    public static final Setting.Bool noNext = new Setting.Bool("chats.disableScrollToNext", false);
    public static final Setting.Bool noDeleteEffect = new Setting.Bool("chats.disableDeleteEffect", false);
    public static final Setting.Bool hideRecordButton = new Setting.Bool("chats.hideRecordButton", false);

    public static final Setting.Str pinnedNotifications = new Setting.Str("notifications.pinned", "standard");
    public static final Setting.Str mentionNotifications = new Setting.Str("notifications.mentions", "standard");
    public static final Setting.Json pinnedExceptions = new Setting.Json("notifications.pinnedExceptions", true);
    public static final Setting.Json mentionExceptions = new Setting.Json("notifications.mentionExceptions", true);

    private MessagesSettings() {
    }

    public static boolean isSilent(int account) {
        switch (silent.get()) {
            case "always":
                return true;
            case "ghostMode":
                return org.puregram.ghost.GhostSettings.enabled.get(account);
            default:
                return false;
        }
    }
}
