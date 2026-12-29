package org.puregram.spy;

import android.text.TextUtils;

import org.puregram.core.Peers;
import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.secretmedia.EncryptedFileInputStream;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;

public final class SpyMedia {

    public static final int TEXT = 0;
    public static final int PHOTO = 1;
    public static final int VIDEO = 2;
    public static final int ROUND = 3;
    public static final int VOICE = 4;
    public static final int FILE = 5;
    public static final int STICKER = 6;
    public static final int SERVICE = 7;
    public static final int OTHER = 8;

    private SpyMedia() {
    }

    private static TLRPC.Document document(TLRPC.Message message) {
        return message.media instanceof TLRPC.TL_messageMediaDocument ? message.media.document : null;
    }

    static int documentKind(TLRPC.Document document) {
        boolean video = false;
        for (TLRPC.DocumentAttribute attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeSticker || attribute instanceof TLRPC.TL_documentAttributeAnimated || attribute instanceof TLRPC.TL_documentAttributeCustomEmoji) {
                return STICKER;
            }
            if (attribute instanceof TLRPC.TL_documentAttributeAudio && attribute.voice) {
                return VOICE;
            }
            if (attribute instanceof TLRPC.TL_documentAttributeVideo) {
                if (attribute.round_message) {
                    return ROUND;
                }
                video = true;
            }
        }
        return video ? VIDEO : FILE;
    }

    static int kind(TLRPC.Message message) {
        if (message.action != null && !(message.action instanceof TLRPC.TL_messageActionEmpty)) {
            return SERVICE;
        }
        final TLRPC.MessageMedia media = message.media;
        if (media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage) {
            return TEXT;
        }
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return PHOTO;
        }
        if (media instanceof TLRPC.TL_messageMediaDocument) {
            return media.document != null ? documentKind(media.document) : media.round ? ROUND : media.voice ? VOICE : media.video ? VIDEO : FILE;
        }
        return OTHER;
    }

    static String token(TLRPC.Message message) {
        switch (kind(message)) {
            case PHOTO:
                return "photo";
            case VIDEO:
                return "video";
            case ROUND:
                return "round";
            case VOICE:
                return "voice";
            case STICKER:
                return "sticker";
            case FILE: {
                final TLRPC.Document document = document(message);
                final String name = document == null ? null : FileLoader.getDocumentFileName(document);
                if (document != null) {
                    for (TLRPC.DocumentAttribute attribute : document.attributes) {
                        if (attribute instanceof TLRPC.TL_documentAttributeAudio) {
                            return "audio";
                        }
                    }
                }
                return TextUtils.isEmpty(name) ? "file" : "file:" + name;
            }
            case OTHER:
                if (message.media instanceof TLRPC.TL_messageMediaGeo || message.media instanceof TLRPC.TL_messageMediaGeoLive || message.media instanceof TLRPC.TL_messageMediaVenue) {
                    return "location";
                }
                if (message.media instanceof TLRPC.TL_messageMediaContact) {
                    return "contact";
                }
                if (message.media instanceof TLRPC.TL_messageMediaPoll) {
                    return "poll";
                }
                return null;
            default:
                return null;
        }
    }

    static String identity(TLRPC.Message message) {
        final TLRPC.MessageMedia media = message.media;
        if (media instanceof TLRPC.TL_messageMediaPhoto && media.photo != null) {
            return "p" + media.photo.id;
        }
        if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null) {
            return "d" + media.document.id;
        }
        return "";
    }

    public static String title(String token) {
        if (token == null) {
            return null;
        }
        if (token.startsWith("file:")) {
            return token.substring(5);
        }
        return PureStrings.get("antiDelete.media." + token);
    }

    public static String kindTitle(int kind) {
        switch (kind) {
            case PHOTO:
                return title("photo");
            case VIDEO:
                return title("video");
            case ROUND:
                return title("round");
            case VOICE:
                return title("voice");
            case FILE:
                return title("file");
            case STICKER:
                return title("sticker");
            case SERVICE:
                return PureStrings.get("antiDelete.feedMenu.kind.service");
            case OTHER:
                return PureStrings.get("antiDelete.feedMenu.kind.other");
            default:
                return null;
        }
    }

    static String searchText(int account, Kept.Entry entry) {
        final StringBuilder text = new StringBuilder();
        if (entry.text != null) {
            text.append(entry.text).append('\n');
        }
        final TLRPC.Document document = document(entry.message);
        if (document != null) {
            text.append(FileLoader.getDocumentFileName(document)).append('\n');
            for (TLRPC.DocumentAttribute attribute : document.attributes) {
                if (attribute instanceof TLRPC.TL_documentAttributeAudio) {
                    text.append(attribute.title).append(' ').append(attribute.performer).append('\n');
                }
            }
        }
        text.append(Peers.name(account, entry.dialogId));
        if (entry.senderId != entry.dialogId) {
            text.append('\n').append(Peers.name(account, entry.senderId));
        }
        return text.toString().toLowerCase(Locale.getDefault());
    }

    private static File folder(int account) {
        final File folder = new File(ApplicationLoader.applicationContext.getFilesDir(), "puregram/kept/" + UserConfig.getInstance(account).getClientUserId());
        folder.mkdirs();
        return folder;
    }

    static String copy(int account, TLRPC.Message message) {
        final int kind = kind(message);
        if (kind == TEXT || kind == SERVICE || kind == OTHER || kind == STICKER) {
            return null;
        }
        try {
            File file = TextUtils.isEmpty(message.attachPath) ? null : new File(message.attachPath);
            if (file == null || !file.exists()) {
                file = FileLoader.getInstance(account).getPathToMessage(message);
            }
            if (file == null || !file.isFile() || file.length() == 0) {
                return null;
            }
            final File target = new File(folder(account), MessageObject.getDialogId(message) + "_" + message.id + "_" + file.getName());
            if (!target.exists()) {
                AndroidUtilities.copyFile(file, target);
            }
            return target.getAbsolutePath();
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    static void restore(int account, Kept.Entry entry) {
        final File saved = new File(entry.media);
        if (!saved.isFile()) {
            return;
        }
        try {
            final File file = FileLoader.getInstance(account).getPathToMessage(entry.message);
            if (file != null && !TextUtils.isEmpty(file.getPath()) && !file.exists()) {
                AndroidUtilities.copyFile(saved, file);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    static void delete(String path) {
        if (!TextUtils.isEmpty(path)) {
            new File(path).delete();
        }
    }

    static void revealTimed(int account, TLRPC.Message message) {
        final TLRPC.MessageMedia media = message.media;
        final File timed = FileLoader.getInstance(account).getPathToMessage(message, true, true);
        message.ttl = 0;
        message.destroyTime = 0;
        message.destroyTimeMillis = 0;
        message.media_unread = false;
        if (media == null) {
            return;
        }
        media.ttl_seconds = 0;
        media.flags &= ~4;
        if (timed == null || TextUtils.isEmpty(timed.getPath())) {
            return;
        }
        try {
            final File open = FileLoader.getInstance(account).getPathToMessage(message);
            if (open == null || TextUtils.isEmpty(open.getPath()) || open.exists()) {
                return;
            }
            final File encrypted = new File(timed.getPath() + ".enc");
            final File key = new File(FileLoader.getInternalCacheDir(), encrypted.getName() + ".key");
            if (encrypted.exists() && key.exists()) {
                write(new EncryptedFileInputStream(encrypted, key), open);
            } else if (timed.exists()) {
                write(new FileInputStream(timed), open);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void write(InputStream from, File to) throws Exception {
        try (InputStream input = from; FileOutputStream output = new FileOutputStream(to)) {
            final byte[] buffer = new byte[65536];
            int count;
            while ((count = input.read(buffer, 0, buffer.length)) > 0) {
                output.write(buffer, 0, count);
            }
        }
    }
}
