package org.puregram.messages;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Peers;
import org.puregram.core.PureStrings;
import org.puregram.spy.SpyUi;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.TranslateController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.EditTextCaption;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.TranslateAlert2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class Translation {

    static final String[] LANGUAGES = {"en", "ru", "uk", "ar", "de", "fr", "es", "it", "pt", "pl", "tr", "nl", "cs", "sr", "bg", "ro", "hu", "fi", "sv", "no", "da", "el", "he", "fa", "hi", "id", "vi", "th", "ko", "ja", "zh", "ka", "hy", "az", "kk", "uz", "be"};

    private static boolean translating;
    private static String ready;

    private Translation() {
    }

    public static boolean available() {
        return true;
    }

    public static boolean usesGoogle() {
        return "google".equals(MessagesSettings.translationService.get()) && MessagesSettings.googleAccepted.get();
    }

    public static String method(String configured) {
        return usesGoogle() ? "alternative" : configured;
    }

    public static boolean byTexts(int account) {
        return !UserConfig.getInstance(account).isPremium();
    }

    public static String name(String language) {
        final Locale locale = new Locale(language);
        final String result = locale.getDisplayLanguage(LocaleController.getInstance().getCurrentLocale());
        return result.isEmpty() ? language : result.substring(0, 1).toUpperCase(locale) + result.substring(1);
    }

    static String languageOf(int account, long dialogId) {
        if (MessagesSettings.chatLanguages.get(account).isEmpty()) {
            return null;
        }
        final JSONObject map = MessagesSettings.chatLanguages.object(account);
        for (java.util.Iterator<String> keys = map.keys(); keys.hasNext(); ) {
            final String key = keys.next();
            if (Peers.fromKey(key) == dialogId) {
                return map.optString(key, null);
            }
        }
        return null;
    }

    static void setLanguage(int account, long dialogId, String language) {
        final JSONObject map = MessagesSettings.chatLanguages.object(account);
        for (java.util.Iterator<String> keys = map.keys(); keys.hasNext(); ) {
            if (Peers.fromKey(keys.next()) == dialogId) {
                keys.remove();
            }
        }
        if (language != null) {
            try {
                map.put(Peers.toKey(account, dialogId), language);
            } catch (JSONException ignore) {
            }
        }
        MessagesSettings.chatLanguages.put(account, map);
    }

    private static <T> Utilities.Callback<T> limited(int seconds, Utilities.Callback<T> done) {
        final boolean[] finished = {false};
        final Utilities.Callback<T> result = value -> {
            if (!finished[0]) {
                finished[0] = true;
                done.run(value);
            }
        };
        AndroidUtilities.runOnUIThread(() -> result.run(null), ApplicationLoader.isNetworkOnline() ? seconds * 1000L : 1000);
        return result;
    }

    public static void translate(int account, TLRPC.TL_textWithEntities source, String language, Utilities.Callback<TLRPC.TL_textWithEntities> whenDone) {
        final Utilities.Callback<TLRPC.TL_textWithEntities> done = limited(15, whenDone);
        if (usesGoogle()) {
            TranslateAlert2.alternativeTranslate(source.text, null, language, (text, limited) -> {
                if (text == null || text.isEmpty()) {
                    done.run(null);
                    return;
                }
                final TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
                result.text = text;
                done.run(result);
            });
            return;
        }
        final TLRPC.TL_messages_translateText request = new TLRPC.TL_messages_translateText();
        request.flags |= 2;
        request.text.add(source);
        request.to_lang = language;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (response instanceof TLRPC.TL_messages_translateResult && !((TLRPC.TL_messages_translateResult) response).result.isEmpty()) {
                final TLRPC.TL_textWithEntities result = ((TLRPC.TL_messages_translateResult) response).result.get(0);
                done.run(result == null || result.text == null || result.text.isEmpty() ? null : TranslateAlert2.preprocess(source, result));
            } else {
                done.run(null);
            }
        }));
    }

    public static void translateAll(int account, ArrayList<String> texts, String language, Utilities.Callback<ArrayList<String>> whenDone) {
        final Utilities.Callback<ArrayList<String>> done = limited(30, whenDone);
        final int size = usesGoogle() ? 1 : 20;
        final ArrayList<String> result = new ArrayList<>(Collections.nCopies(texts.size(), (String) null));
        final int[] left = {(texts.size() + size - 1) / size};
        final boolean[] translated = {false};
        for (int i = 0; i < texts.size(); i += size) {
            final int start = i;
            final Utilities.Callback<ArrayList<TLRPC.TL_textWithEntities>> part = values -> {
                for (int a = 0; values != null && a < values.size() && start + a < result.size(); a++) {
                    final TLRPC.TL_textWithEntities value = values.get(a);
                    if (value != null && value.text != null && !value.text.isEmpty()) {
                        result.set(start + a, value.text);
                        translated[0] = true;
                    }
                }
                if (--left[0] == 0) {
                    done.run(translated[0] ? result : null);
                }
            };
            if (size == 1) {
                final TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
                source.text = texts.get(i);
                translate(account, source, language, value -> part.run(new ArrayList<>(Collections.singletonList(value))));
                continue;
            }
            final TLRPC.TL_messages_translateText request = new TLRPC.TL_messages_translateText();
            request.flags |= 2;
            request.to_lang = language;
            for (int a = i; a < Math.min(texts.size(), i + size); a++) {
                final TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
                source.text = texts.get(a);
                request.text.add(source);
            }
            ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> part.run(response instanceof TLRPC.TL_messages_translateResult ? ((TLRPC.TL_messages_translateResult) response).result : null)));
        }
    }

    public static boolean beforeSending(ChatActivityEnterView view, int account, long dialogId, EditTextCaption field, Runnable send) {
        if (field == null || !MessagesSettings.translateBeforeSending.get() || dialogId == 0 || DialogObject.isEncryptedDialog(dialogId)) {
            ready = null;
            return false;
        }
        final CharSequence typed = field.getTextToUse();
        if (typed == null || typed.toString().trim().isEmpty() || typed.toString().startsWith("/") || typed.toString().equals(ready)) {
            ready = null;
            return false;
        }
        if (translating) {
            return true;
        }
        translating = true;
        final String chatLanguage = languageOf(account, dialogId);
        final TLRPC.TL_textWithEntities source = source(account, typed);
        final boolean[] cancelled = {false};
        final AlertDialog progress = new AlertDialog(view.getContext(), AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(true);
        progress.setOnCancelListener(d -> {
            cancelled[0] = true;
            translating = false;
        });
        progress.showDelayed(300);
        translate(account, source, chatLanguage != null ? chatLanguage : MessagesSettings.sendingLanguage.get(), result -> {
            if (cancelled[0]) {
                return;
            }
            translating = false;
            progress.dismiss();
            if (result != null) {
                apply(field, result);
                ready = String.valueOf(field.getTextToUse());
                send.run();
                return;
            }
            new AlertDialog.Builder(view.getContext())
                .setTitle(PureStrings.get("translation.error.title"))
                .setMessage(source.text)
                .setPositiveButton(PureStrings.get("translation.error.sendOriginal"), (d, which) -> {
                    ready = String.valueOf(field.getTextToUse());
                    send.run();
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
        });
        return true;
    }

    private static boolean canTranslate(EditTextCaption field, long dialogId) {
        final CharSequence typed = field == null ? null : field.getTextToUse();
        return dialogId != 0 && !DialogObject.isEncryptedDialog(dialogId) && typed != null && !typed.toString().trim().isEmpty();
    }

    public static void addMenu(ItemOptions options, ChatActivityEnterView view, int account, long dialogId, EditTextCaption field, Runnable close) {
        if (!canTranslate(field, dialogId)) {
            return;
        }
        final String language = languageOf(account, dialogId);
        if (language != null) {
            options.add(R.drawable.msg_translate, PureStrings.get("translation.send.translateTo", "language", name(language)), () -> {
                close.run();
                translateInput(view.getContext(), account, field, language);
            });
        }
        options.add(R.drawable.msg_language, PureStrings.get(language == null ? "translation.send.chooseLanguage" : "translation.send.chatLanguage"), () -> {
            close.run();
            chooseLanguage(view.getContext(), PureStrings.get("translation.language.title"), language, code -> {
                setLanguage(account, dialogId, code);
                translateInput(view.getContext(), account, field, code);
            });
        });
    }

    static void chooseLanguage(Context context, String title, String current, Utilities.Callback<String> done) {
        final String[] names = new String[LANGUAGES.length];
        int selected = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = name(LANGUAGES[i]);
            if (LANGUAGES[i].equals(current)) {
                selected = i;
            }
        }
        final Dialog dialog = AlertsCreator.createSingleChoiceDialog((Activity) AndroidUtilities.findActivity(context), names, title, selected, (d, which) -> done.run(LANGUAGES[which]));
        dialog.show();
    }

    private static TLRPC.TL_textWithEntities source(int account, CharSequence typed) {
        final CharSequence[] text = {typed};
        final TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
        final ArrayList<TLRPC.MessageEntity> entities = MediaDataController.getInstance(account).getEntities(text, true);
        result.text = text[0].toString();
        if (entities != null) {
            result.entities = entities;
        }
        return result;
    }

    private static void apply(EditTextCaption field, TLRPC.TL_textWithEntities result) {
        field.setText(ChatActivityEnterView.applyMessageEntities(result.entities, result.text, field.getPaint().getFontMetricsInt()));
        field.setSelection(field.length());
    }

    private static void translateInput(Context context, int account, EditTextCaption field, String language) {
        final CharSequence typed = field.getTextToUse();
        if (typed == null || typed.toString().trim().isEmpty()) {
            return;
        }
        translate(account, source(account, typed), language, result -> {
            if (result != null) {
                apply(field, result);
            } else {
                Toast.makeText(context, PureStrings.get("translation.error.title"), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static String base(String language) {
        if (language == null) {
            return "";
        }
        final int end = language.indexOf('-') > 0 ? language.indexOf('-') : language.indexOf('_');
        final String result = end > 0 ? language.substring(0, end) : language;
        return "nb".equals(result) ? "no" : "iw".equals(result) ? "he" : "in".equals(result) ? "id" : result;
    }

    private static final Set<String> detecting = Collections.synchronizedSet(new HashSet<>());

    public static boolean needsButton(MessageObject message) {
        if (message == null || message.messageOwner == null || !MessagesSettings.quickTranslate.get() || message.isOut() || message.isSponsored() || message.getId() <= 0
            || message.messageOwner.noforwards || message.messageOwner.message == null || message.messageOwner.message.trim().length() < 4 || DialogObject.isEncryptedDialog(message.getDialogId())) {
            return false;
        }
        final String language = message.messageOwner.originalLanguage;
        if (language == null) {
            detect(message);
            return false;
        }
        return !TranslateController.UNKNOWN_LANGUAGE.equals(language) && !base(language).equals(base(LocaleController.getInstance().getCurrentLocale().getLanguage()));
    }

    private static void detect(MessageObject message) {
        final String key = message.currentAccount + "_" + message.getDialogId() + "_" + message.getId();
        if (!LanguageDetector.hasSupport() || !detecting.add(key)) {
            return;
        }
        LanguageDetector.detectLanguage(message.messageOwner.message, language -> AndroidUtilities.runOnUIThread(() -> {
            message.messageOwner.originalLanguage = language;
            if (needsButton(message)) {
                SpyUi.redraw(message);
            }
        }), error -> {
        });
    }

    public static void open(ChatActivity chat, MessageObject message) {
        final CharSequence text = message.messageOwner.message;
        TranslateAlert2.showAlert(chat.getParentActivity(), chat, message.currentAccount, MessagesController.getInstance(message.currentAccount).getInputPeer(message.getDialogId()), message.getId(), false,
            message.messageOwner.originalLanguage, LocaleController.getInstance().getCurrentLocale().getLanguage(), text, message.messageOwner.entities, false, null, null);
    }
}
