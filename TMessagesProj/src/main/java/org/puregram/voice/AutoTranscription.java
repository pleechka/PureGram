package org.puregram.voice;

import static org.puregram.core.PureStrings.get;

import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.text.TextUtils;

import org.puregram.messages.Translation;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Dictation.DictationAsr;
import org.telegram.ui.Dictation.DictationLanguages;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;

public final class AutoTranscription {

    static final String[] FORMATS = {"plain", "quote", "bold", "italic", "underline", "strikethrough", "monospace", "spoiler"};

    private static final int MAX_DURATION = 5 * 60;
    private static final int MAX_QUEUE = 20;
    private static final long SERVER_TIMEOUT = 90_000;

    private static final class Job {
        final int account;
        final long dialogId;
        final TLRPC.Message message;
        final MessageObject object;
        boolean finished;

        Job(int account, long dialogId, TLRPC.Message message, MessageObject object) {
            this.account = account;
            this.dialogId = dialogId;
            this.message = message;
            this.object = object;
        }
    }

    private static final NotificationCenter.NotificationCenterDelegate[] observers = new NotificationCenter.NotificationCenterDelegate[UserConfig.MAX_ACCOUNT_COUNT];
    private static final ArrayDeque<Job> queue = new ArrayDeque<>();
    private static final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private static final HashMap<Long, Utilities.Callback<String>> waiting = new HashMap<>();
    private static Job current;

    private AutoTranscription() {
    }

    public static void onAccountStarted(int account) {
        AndroidUtilities.runOnUIThread(() -> {
            if (observers[account] != null) {
                return;
            }
            observers[account] = (id, current, args) -> {
                if (VoiceSettings.autoTranscribe.get() && args[2] instanceof TLRPC.Message && !Boolean.TRUE.equals(args[6])) {
                    consider(account, (Long) args[3], (TLRPC.Message) args[2]);
                }
            };
            NotificationCenter.getInstance(account).addObserver(observers[account], NotificationCenter.messageReceivedByServer2);
        });
    }

    private static void consider(int account, long dialogId, TLRPC.Message message) {
        if (message.id <= 0 || !TextUtils.isEmpty(message.message) || message.fwd_from != null || message.media == null || message.media.ttl_seconds != 0 || DialogObject.isEncryptedDialog(dialogId) || queue.size() >= MAX_QUEUE) {
            return;
        }
        if (!message.out && dialogId != UserConfig.getInstance(account).getClientUserId()) {
            return;
        }
        final MessageObject object = new MessageObject(account, message, false, false);
        if (!object.isVoice() && !(object.isRoundVideo() && VoiceSettings.autoTranscribeRound.get())) {
            return;
        }
        final double duration = object.getDuration();
        if (duration <= 0 || duration > MAX_DURATION || !seen.add(account + "_" + dialogId + "_" + message.id)) {
            return;
        }
        if (seen.size() > 500) {
            final Iterator<String> iterator = seen.iterator();
            iterator.next();
            iterator.remove();
        }
        queue.add(new Job(account, dialogId, message, object));
        next();
    }

    private static void next() {
        if (current != null) {
            return;
        }
        final Job job = current = queue.poll();
        if (job == null) {
            return;
        }
        if (!VoiceSettings.autoTranscribe.get() || !phoneAllows()) {
            finish(job);
            return;
        }
        transcribe(job, text -> {
            if (TextUtils.isEmpty(text) || text.trim().isEmpty()) {
                finish(job);
                return;
            }
            translate(job, text.trim());
        });
    }

    private static void finish(Job job) {
        if (job.finished) {
            return;
        }
        job.finished = true;
        if (current == job) {
            current = null;
            next();
        }
    }

    private static boolean phoneAllows() {
        final PowerManager power = (PowerManager) ApplicationLoader.applicationContext.getSystemService(Context.POWER_SERVICE);
        return power == null || !power.isPowerSaveMode() && (Build.VERSION.SDK_INT < 29 || power.getCurrentThermalStatus() < PowerManager.THERMAL_STATUS_SEVERE);
    }

    private static void transcribe(Job job, Utilities.Callback<String> done) {
        if (!DictationAsr.isLocalTranscription(job.account)) {
            onServer(job, done);
            return;
        }
        if (!DictationAsr.isLocalTranscriptionAvailable(job.account)) {
            done.run(null);
            return;
        }
        final DictationAsr.Route route = DictationAsr.route(DictationLanguages.collectForFile(job.dialogId));
        File file = TextUtils.isEmpty(job.message.attachPath) ? null : new File(job.message.attachPath);
        if (file == null || !file.exists()) {
            file = FileLoader.getInstance(job.account).getPathToMessage(job.message);
        }
        if (route == null || DictationAsr.needsManualDownload(route.model) || file == null || !file.exists()) {
            done.run(null);
            return;
        }
        DictationAsr.transcribeFile(file.getAbsolutePath(), route, new DictationAsr.FileListener() {
            @Override
            public void onText(String text, int[] words, boolean finished) {
                if (!finished) {
                    return;
                }
                if (!TextUtils.isEmpty(text)) {
                    keep(job, text, words, true);
                }
                done.run(text);
            }
        });
    }

    private static void onServer(Job job, Utilities.Callback<String> done) {
        final TLRPC.TL_messages_transcribeAudio request = new TLRPC.TL_messages_transcribeAudio();
        request.peer = MessagesController.getInstance(job.account).getInputPeer(job.dialogId);
        request.msg_id = job.message.id;
        ConnectionsManager.getInstance(job.account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.TL_messages_transcribedAudio)) {
                done.run(null);
                return;
            }
            final TLRPC.TL_messages_transcribedAudio result = (TLRPC.TL_messages_transcribedAudio) response;
            if (!result.pending) {
                keep(job, result.text, null, false);
                done.run(result.text);
                return;
            }
            final long id = result.transcription_id;
            waiting.put(id, text -> {
                keep(job, text, null, false);
                done.run(text);
            });
            AndroidUtilities.runOnUIThread(() -> {
                if (waiting.remove(id) != null) {
                    done.run(null);
                }
            }, SERVER_TIMEOUT);
        }));
    }

    public static void onServerText(long id, String text) {
        AndroidUtilities.runOnUIThread(() -> {
            final Utilities.Callback<String> callback = waiting.remove(id);
            if (callback != null) {
                callback.run(text);
            }
        });
    }

    private static void keep(Job job, String text, int[] words, boolean local) {
        final TLRPC.Message message = job.message;
        message.voiceTranscription = text;
        message.voiceTranscriptionWords = words == null || words.length == 0 ? null : words;
        message.voiceTranscriptionLocal = local;
        message.voiceTranscriptionFinal = true;
        message.voiceTranscriptionOpen = false;
        MessagesStorage.getInstance(job.account).updateMessageVoiceTranscription(job.dialogId, message.id, text, message);
    }

    static String language() {
        final String language = VoiceSettings.autoTranscribeLanguage.get();
        return language.isEmpty() ? LocaleController.getInstance().getCurrentLocale().getLanguage() : language;
    }

    private static void translate(Job job, String text) {
        if (!VoiceSettings.autoTranscribeTranslate.get()) {
            caption(job, text);
            return;
        }
        final TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
        source.text = text;
        Translation.translate(job.account, source, language(), result -> AndroidUtilities.runOnUIThread(() -> {
            if (result == null || TextUtils.isEmpty(result.text)) {
                if (LaunchActivity.isActive) {
                    BulletinFactory.global().createErrorBulletin(get("voice.autoTranscribe.translationFailed")).show();
                }
                caption(job, text);
            } else {
                caption(job, result.text);
            }
        }));
    }

    private static TLRPC.MessageEntity entity() {
        switch (VoiceSettings.autoTranscribeFormat.get()) {
            case "plain":
                return null;
            case "bold":
                return new TLRPC.TL_messageEntityBold();
            case "italic":
                return new TLRPC.TL_messageEntityItalic();
            case "underline":
                return new TLRPC.TL_messageEntityUnderline();
            case "strikethrough":
                return new TLRPC.TL_messageEntityStrike();
            case "monospace":
                return new TLRPC.TL_messageEntityCode();
            case "spoiler":
                return new TLRPC.TL_messageEntitySpoiler();
            default:
                return new TLRPC.TL_messageEntityBlockquote();
        }
    }

    private static void caption(Job job, String text) {
        final int limit = MessagesController.getInstance(job.account).getCaptionMaxLengthLimit();
        final String caption = limit > 0 && text.length() > limit ? text.substring(0, limit) : text;
        final TLRPC.TL_messages_editMessage request = new TLRPC.TL_messages_editMessage();
        request.peer = MessagesController.getInstance(job.account).getInputPeer(job.dialogId);
        request.id = job.message.id;
        request.message = caption;
        request.flags |= 2048;
        final TLRPC.MessageEntity entity = entity();
        if (entity != null) {
            entity.offset = 0;
            entity.length = caption.length();
            request.entities = new ArrayList<>();
            request.entities.add(entity);
            request.flags |= 8;
        }
        ConnectionsManager.getInstance(job.account).sendRequest(request, (response, error) -> {
            if (response instanceof TLRPC.Updates) {
                MessagesController.getInstance(job.account).processUpdates((TLRPC.Updates) response, false);
            } else if (error != null) {
                FileLog.d("auto transcription: " + error.text);
            }
            AndroidUtilities.runOnUIThread(() -> finish(job));
        });
    }
}
