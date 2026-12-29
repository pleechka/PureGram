package org.puregram.messages;

import org.telegram.messenger.MessagePreviewParams;

public final class ForwardOptions {

    private static boolean hideOnce;

    private ForwardOptions() {
    }

    public static void hideNamesOnce() {
        hideOnce = true;
    }

    public static void cancelOnce() {
        hideOnce = false;
    }

    public static boolean names() {
        return MessagesSettings.rememberForward.get() && MessagesSettings.forwardHideNames.get();
    }

    public static boolean takeNames() {
        final boolean result = hideOnce || names();
        hideOnce = false;
        return result;
    }

    public static boolean captions() {
        return MessagesSettings.rememberForward.get() && MessagesSettings.forwardHideCaptions.get() && names();
    }

    public static void init(MessagePreviewParams params) {
        params.hideCaption = captions();
        params.hideForwardSendersName = takeNames();
    }

    public static void save(MessagePreviewParams params) {
        save(params.hideForwardSendersName, params.hideCaption);
    }

    public static void save(boolean hideNames, boolean hideCaptions) {
        if (MessagesSettings.rememberForward.get()) {
            MessagesSettings.forwardHideNames.set(hideNames);
            MessagesSettings.forwardHideCaptions.set(hideCaptions);
        }
    }
}
