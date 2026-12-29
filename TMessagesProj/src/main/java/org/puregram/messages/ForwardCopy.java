package org.puregram.messages;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.graphics.Bitmap;
import android.provider.MediaStore;
import android.text.TextUtils;

import org.puregram.export.Downloads;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessageSuggestionParams;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;

public final class ForwardCopy {

    private static final int PLAIN = 0;
    private static final int TEXT = 1;
    private static final int MEDIA = 2;
    private static final int STICKER = 3;
    private static final int PLACE = 4;
    private static final int CONTACT = 5;
    private static final int DICE = 6;
    private static final int UNSUPPORTED = 7;
    private static final int FAILED = 8;

    private static final class Part {
        final MessageObject message;
        int kind;
        TLRPC.TL_photo photo;
        TLRPC.TL_document document;
        String path;

        Part(MessageObject message, boolean all) {
            this.message = message;
            this.kind = kind(message, all);
        }
    }

    private final ArrayList<Part> parts = new ArrayList<>();
    private int account;
    private long peer;
    private boolean fromMyName;
    private boolean hideCaption;
    private boolean notify;
    private int date;
    private int repeat;
    private MessageObject topic;
    private int timestamp;
    private long stars;
    private long monoForum;
    private MessageSuggestionParams suggestion;

    private ForwardCopy() {
    }

    public static boolean needed(ArrayList<MessageObject> messages) {
        return Restrictions.needsCopy(messages);
    }

    public static boolean needed(int account, ArrayList<MessageObject> messages, long peer) {
        return LocalCreator.isOn(account, peer) || needed(messages);
    }

    public static int send(int account, ArrayList<MessageObject> messages, long peer, boolean fromMyName, boolean hideCaption, boolean notify, int date, int repeat, MessageObject topic, int timestamp, long stars, long monoForum, MessageSuggestionParams suggestion) {
        final int refusal = refusal(account, messages, peer);
        if (refusal != 0) {
            return refusal;
        }
        final ForwardCopy copy = new ForwardCopy();
        copy.account = account;
        copy.peer = peer;
        copy.fromMyName = fromMyName;
        copy.hideCaption = hideCaption;
        copy.notify = notify;
        copy.date = date;
        copy.repeat = repeat;
        copy.topic = topic;
        copy.timestamp = timestamp;
        copy.stars = stars;
        copy.monoForum = monoForum;
        copy.suggestion = suggestion;
        final boolean all = LocalCreator.isOn(account, peer);
        boolean hasMedia = false;
        for (MessageObject message : messages) {
            final Part part = new Part(message, all);
            copy.parts.add(part);
            hasMedia |= part.kind == MEDIA;
        }
        if (!hasMedia) {
            copy.deliver(false);
            return 0;
        }
        new Thread(() -> {
            for (Part part : copy.parts) {
                if (part.kind == MEDIA) {
                    copy.prepare(part);
                }
            }
            AndroidUtilities.runOnUIThread(() -> copy.deliver(true));
        }, "pureForwardCopy").start();
        return 0;
    }

    private static int refusal(int account, ArrayList<MessageObject> messages, long peer) {
        if (DialogObject.isEncryptedDialog(peer)) {
            return 0;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final TLRPC.Chat chat = peer < 0 ? controller.getChat(-peer) : null;
        final TLRPC.UserFull user = peer > 0 ? controller.getUserFull(peer) : null;
        for (MessageObject message : messages) {
            if (chat != null) {
                final int refusal = SendMessagesHelper.canSendMessageToChat(chat, message);
                if (refusal != 0) {
                    return refusal;
                }
            } else if (user != null && user.voice_messages_forbidden) {
                if (MessageObject.isVoiceMessage(message.messageOwner)) {
                    return 7;
                }
                if (MessageObject.isRoundVideoMessage(message.messageOwner)) {
                    return 8;
                }
            }
        }
        return 0;
    }

    private static int kind(MessageObject message, boolean all) {
        if (!all && !Restrictions.needsCopy(message)) {
            return PLAIN;
        }
        final TLRPC.Message owner = message.messageOwner;
        final TLRPC.MessageMedia media = MessageObject.getMedia(owner);
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return media.photo == null || media.photo instanceof TLRPC.TL_photoEmpty ? FAILED : MEDIA;
        }
        if (media instanceof TLRPC.TL_messageMediaDocument) {
            final TLRPC.Document document = media.document;
            if (document == null || document instanceof TLRPC.TL_documentEmpty) {
                return FAILED;
            }
            final boolean sticker = MessageObject.isStickerDocument(document) || MessageObject.isAnimatedStickerDocument(document, true) || MessageObject.isVideoSticker(document);
            final TLRPC.InputStickerSet set = sticker ? MessageObject.getInputStickerSet(document) : null;
            return set != null && !(set instanceof TLRPC.TL_inputStickerSetEmpty) && document instanceof TLRPC.TL_document ? STICKER : MEDIA;
        }
        if (media instanceof TLRPC.TL_messageMediaGeo || media instanceof TLRPC.TL_messageMediaGeoLive || media instanceof TLRPC.TL_messageMediaVenue) {
            return PLACE;
        }
        if (media instanceof TLRPC.TL_messageMediaContact) {
            return CONTACT;
        }
        if (media instanceof TLRPC.TL_messageMediaDice) {
            return DICE;
        }
        final boolean text = media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage;
        return text && !TextUtils.isEmpty(owner.message) ? TEXT : UNSUPPORTED;
    }

    private void prepare(Part part) {
        final File file = Downloads.load(account, part.message);
        if (file == null) {
            part.kind = FAILED;
            return;
        }
        try {
            final TLRPC.MessageMedia media = MessageObject.getMedia(part.message.messageOwner);
            final int id = SharedConfig.getLastLocalId();
            if (media instanceof TLRPC.TL_messageMediaPhoto) {
                part.photo = photo(media.photo, file, id);
            } else {
                part.document = document(part, media.document, file, id);
            }
            UserConfig.getInstance(account).saveConfig(false);
        } catch (Exception e) {
            FileLog.e(e);
            part.kind = FAILED;
        }
    }

    private static File local(int id, String extension) {
        return new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), Integer.MIN_VALUE + "_" + id + extension);
    }

    private static void copy(File from, File to) throws Exception {
        if (!AndroidUtilities.copyFile(from, to) || to.length() == 0) {
            throw new java.io.IOException("copy");
        }
    }

    private TLRPC.TL_photo photo(TLRPC.Photo source, File file, int id) throws Exception {
        final TLRPC.PhotoSize original = FileLoader.getClosestPhotoSizeWithSize(source.sizes, 2560);
        copy(file, local(id, ".jpg"));
        final TLRPC.TL_fileLocationToBeDeprecated location = new TLRPC.TL_fileLocationToBeDeprecated();
        location.volume_id = Integer.MIN_VALUE;
        location.dc_id = Integer.MIN_VALUE;
        location.local_id = id;
        location.file_reference = new byte[0];
        final TLRPC.TL_photoSize size = new TLRPC.TL_photoSize();
        size.location = location;
        size.w = original.w;
        size.h = original.h;
        size.type = original.type;
        size.size = (int) file.length();
        final TLRPC.TL_photo photo = new TLRPC.TL_photo();
        photo.date = ConnectionsManager.getInstance(account).getCurrentTime();
        photo.file_reference = new byte[0];
        photo.sizes.add(size);
        return photo;
    }

    private TLRPC.TL_document document(Part part, TLRPC.Document source, File file, int id) throws Exception {
        final String name = FileLoader.getDocumentFileName(source);
        final int dot = name == null ? -1 : name.lastIndexOf('.');
        final String extension = dot >= 0 && name.length() - dot <= 8 ? name.substring(dot) : FileLoader.getExtensionByMimeType(source.mime_type);
        final File target = local(id, extension == null ? "" : extension);
        copy(file, target);
        final TLRPC.TL_document document = new TLRPC.TL_document();
        document.file_reference = new byte[0];
        document.date = ConnectionsManager.getInstance(account).getCurrentTime();
        document.mime_type = source.mime_type == null ? "" : source.mime_type;
        document.size = target.length();
        part.path = target.getAbsolutePath();
        boolean video = false;
        for (TLRPC.DocumentAttribute attribute : source.attributes) {
            video |= attribute instanceof TLRPC.TL_documentAttributeVideo;
            document.attributes.add(attribute(attribute));
        }
        if (video && !MessageObject.isVideoSticker(source)) {
            final Bitmap bitmap = SendMessagesHelper.createVideoThumbnail(part.path, MediaStore.Video.Thumbnails.MINI_KIND);
            final TLRPC.PhotoSize thumb = bitmap == null ? null : ImageLoader.scaleAndSaveImage(bitmap, 320, 320, 80, false);
            if (thumb != null) {
                document.thumbs.add(thumb);
                document.flags |= 1;
            }
        }
        return document;
    }

    private TLRPC.DocumentAttribute attribute(TLRPC.DocumentAttribute source) {
        if (source instanceof TLRPC.TL_documentAttributeVideo) {
            final TLRPC.TL_documentAttributeVideo video = DialogObject.isEncryptedDialog(peer) ? new TLRPC.TL_documentAttributeVideo_layer159() : new TLRPC.TL_documentAttributeVideo();
            video.round_message = source.round_message;
            video.supports_streaming = source.supports_streaming;
            video.duration = source.duration;
            video.w = source.w;
            video.h = source.h;
            return video;
        }
        if (source instanceof TLRPC.TL_documentAttributeSticker) {
            final TLRPC.TL_documentAttributeSticker sticker = new TLRPC.TL_documentAttributeSticker();
            sticker.alt = source.alt == null ? "" : source.alt;
            sticker.stickerset = new TLRPC.TL_inputStickerSetEmpty();
            return sticker;
        }
        return source;
    }

    private ArrayList<TLRPC.MessageEntity> entities(ArrayList<TLRPC.MessageEntity> source) {
        if (source == null || source.isEmpty()) {
            return null;
        }
        final ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        for (TLRPC.MessageEntity entity : source) {
            if (entity instanceof TLRPC.TL_messageEntityMentionName) {
                final TLRPC.InputUser user = MessagesController.getInstance(account).getInputUser(((TLRPC.TL_messageEntityMentionName) entity).user_id);
                if (user != null && !(user instanceof TLRPC.TL_inputUserEmpty)) {
                    final TLRPC.TL_inputMessageEntityMentionName mention = new TLRPC.TL_inputMessageEntityMentionName();
                    mention.offset = entity.offset;
                    mention.length = entity.length;
                    mention.user_id = user;
                    result.add(mention);
                }
            } else if (!(entity instanceof TLRPC.TL_messageEntityUrl || entity instanceof TLRPC.TL_messageEntityMention || entity instanceof TLRPC.TL_messageEntityHashtag
                || entity instanceof TLRPC.TL_messageEntityCashtag || entity instanceof TLRPC.TL_messageEntityBotCommand || entity instanceof TLRPC.TL_messageEntityEmail
                || entity instanceof TLRPC.TL_messageEntityPhone || entity instanceof TLRPC.TL_messageEntityBankCard || entity instanceof TLRPC.TL_messageEntityTonAddress
                || entity instanceof TLRPC.TL_messageEntityUnknown)) {
                result.add(entity);
            }
        }
        return result.isEmpty() ? null : result;
    }

    private void deliver(boolean delayed) {
        final HashMap<Long, Integer> counts = new HashMap<>();
        final HashMap<Long, Part> last = new HashMap<>();
        final HashMap<Long, Long> groups = new HashMap<>();
        for (Part part : parts) {
            final long group = part.message.messageOwner.grouped_id;
            if (part.kind == MEDIA && group != 0) {
                final Integer count = counts.get(group);
                counts.put(group, count == null ? 1 : count + 1);
                last.put(group, part);
                if (count == null) {
                    groups.put(group, Utilities.random.nextLong());
                }
            }
        }
        final ArrayList<MessageObject> plain = new ArrayList<>();
        int unsupported = 0;
        int failed = 0;
        int sent = 0;
        for (Part part : parts) {
            if (part.kind == PLAIN) {
                plain.add(part.message);
                continue;
            }
            forward(plain);
            if (part.kind == UNSUPPORTED) {
                unsupported++;
            } else if (part.kind == FAILED) {
                failed++;
            } else {
                final long group = part.message.messageOwner.grouped_id;
                HashMap<String, String> params = null;
                if (part.kind == MEDIA && group != 0 && counts.get(group) > 1) {
                    params = new HashMap<>();
                    params.put("groupId", String.valueOf(groups.get(group)));
                    if (last.get(group) == part) {
                        params.put("final", "1");
                    }
                }
                copy(part, params);
                sent++;
            }
        }
        forward(plain);
        report(unsupported, failed, delayed && sent > 0);
    }

    private void forward(ArrayList<MessageObject> plain) {
        if (!plain.isEmpty()) {
            SendMessagesHelper.getInstance(account).sendMessage(new ArrayList<>(plain), peer, fromMyName, hideCaption, notify, date, repeat, topic, timestamp, stars, monoForum, suggestion);
            plain.clear();
        }
    }

    private void copy(Part part, HashMap<String, String> params) {
        final TLRPC.Message owner = part.message.messageOwner;
        final TLRPC.MessageMedia media = MessageObject.getMedia(owner);
        final String caption = hideCaption || TextUtils.isEmpty(owner.message) ? null : owner.message;
        final ArrayList<TLRPC.MessageEntity> entities = part.kind == TEXT || caption != null ? entities(owner.entities) : null;
        final SendMessagesHelper.SendMessageParams message;
        switch (part.kind) {
            case MEDIA:
                if (part.photo != null) {
                    message = SendMessagesHelper.SendMessageParams.of(part.photo, null, peer, null, topic, caption, entities, null, params, notify, date, repeat, 0, null, false, media.spoiler);
                } else {
                    message = SendMessagesHelper.SendMessageParams.of(part.document, null, part.path, peer, null, topic, caption, entities, null, params, notify, date, repeat, 0, null, null, false, media.spoiler);
                }
                message.invert_media = owner.invert_media;
                break;
            case STICKER:
                message = SendMessagesHelper.SendMessageParams.of((TLRPC.TL_document) media.document, null, null, peer, null, topic, null, null, null, null, notify, date, repeat, 0, part.message, null, false);
                break;
            case PLACE: {
                TLRPC.MessageMedia place = media;
                if (media instanceof TLRPC.TL_messageMediaGeoLive) {
                    place = new TLRPC.TL_messageMediaGeo();
                    place.geo = media.geo;
                }
                message = SendMessagesHelper.SendMessageParams.of(place, peer, null, topic, null, null, notify, date, repeat);
                break;
            }
            case CONTACT: {
                final TLRPC.User user = new TLRPC.TL_userContact_old2();
                user.phone = media.phone_number;
                user.first_name = media.first_name;
                user.last_name = media.last_name;
                user.id = media.user_id;
                message = SendMessagesHelper.SendMessageParams.of(user, peer, null, topic, null, null, notify, date, repeat);
                break;
            }
            case DICE:
                message = SendMessagesHelper.SendMessageParams.of(((TLRPC.TL_messageMediaDice) media).emoticon, peer, null, topic, null, false, null, null, null, notify, date, repeat, null, false);
                break;
            default: {
                final boolean preview = media instanceof TLRPC.TL_messageMediaWebPage;
                message = SendMessagesHelper.SendMessageParams.of(owner.message, peer, null, topic, preview && media.webpage instanceof TLRPC.TL_webPage ? media.webpage : null, preview, entities, null, null, notify, date, repeat, null, false);
                message.invert_media = owner.invert_media;
            }
        }
        message.payStars = stars;
        message.monoForumPeer = monoForum;
        message.suggestionParams = suggestion;
        Outgoing.verbatim = true;
        try {
            SendMessagesHelper.getInstance(account).sendMessage(message);
        } finally {
            Outgoing.verbatim = false;
        }
    }

    private static void report(int unsupported, int failed, boolean sent) {
        final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        if (unsupported == 0 && failed == 0) {
            if (sent) {
                PureScreen.toast(fragment, get("restrictions.copy.sent"));
            }
            return;
        }
        final StringBuilder text = new StringBuilder();
        if (failed > 0) {
            text.append(plural("restrictions.copy.failed", failed));
        }
        if (unsupported > 0) {
            text.append(text.length() > 0 ? "\n\n" : "").append(plural("restrictions.copy.unsupported", unsupported));
        }
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
            .setTitle(get("restrictions.copy.unsupportedTitle"))
            .setMessage(text)
            .setPositiveButton(LocaleController.getString(R.string.OK), null)
            .create());
    }
}
