package org.puregram.ghost;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_forum;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;
import java.util.HashSet;

public final class GhostGate {

    private static final HashSet<String> startedTyping = new HashSet<>();

    private GhostGate() {
    }

    private static long peer(int account, TLRPC.InputPeer peer) {
        if (peer instanceof TLRPC.TL_inputPeerSelf) {
            return UserConfig.getInstance(account).getClientUserId();
        }
        return peer == null ? 0 : DialogObject.getPeerDialogId(peer);
    }

    private static long channel(TLRPC.InputChannel channel) {
        return channel == null ? 0 : -channel.channel_id;
    }

    public static TLRPC.TL_error error() {
        final TLRPC.TL_error error = new TLRPC.TL_error();
        error.code = 400;
        error.text = "PUREGRAM_GHOST";
        return error;
    }

    public static boolean blocks(int account, TLObject request) {
        if (org.puregram.messages.Ads.blocks(request)) {
            return true;
        }
        org.puregram.messages.Outgoing.onRequest(account, request);
        if (GhostReads.takeExplicit(request)) {
            return false;
        }
        SendDelay.refresh(account, request);
        if (request instanceof TLRPC.TL_messages_setTyping) {
            final TLRPC.TL_messages_setTyping typing = (TLRPC.TL_messages_setTyping) request;
            return blocksTyping(account, peer(account, typing.peer), activity(typing.action));
        }
        if (request instanceof TLRPC.TL_messages_setEncryptedTyping) {
            final TLRPC.TL_messages_setEncryptedTyping typing = (TLRPC.TL_messages_setEncryptedTyping) request;
            return blocksTyping(account, DialogObject.makeEncryptedDialogId(typing.peer.chat_id), typing.typing ? "typingText" : "cancel");
        }
        if (request instanceof TLRPC.TL_messages_readHistory) {
            final TLRPC.TL_messages_readHistory read = (TLRPC.TL_messages_readHistory) request;
            return GhostReads.blocks(account, peer(account, read.peer), 0, read.max_id);
        }
        if (request instanceof TLRPC.TL_channels_readHistory) {
            final TLRPC.TL_channels_readHistory read = (TLRPC.TL_channels_readHistory) request;
            return GhostReads.blocks(account, channel(read.channel), 0, read.max_id);
        }
        if (request instanceof TLRPC.TL_messages_readDiscussion) {
            final TLRPC.TL_messages_readDiscussion read = (TLRPC.TL_messages_readDiscussion) request;
            return GhostReads.blocks(account, peer(account, read.peer), read.msg_id, read.read_max_id);
        }
        if (request instanceof TLRPC.TL_messages_readSavedHistory) {
            final TLRPC.TL_messages_readSavedHistory read = (TLRPC.TL_messages_readSavedHistory) request;
            return GhostReads.blocks(account, peer(account, read.parent_peer), peer(account, read.peer), read.max_id);
        }
        if (request instanceof TLRPC.TL_messages_readEncryptedHistory) {
            final TLRPC.TL_messages_readEncryptedHistory read = (TLRPC.TL_messages_readEncryptedHistory) request;
            return GhostReads.blocks(account, DialogObject.makeEncryptedDialogId(read.peer.chat_id), 0, read.max_date);
        }
        if (request instanceof TLRPC.TL_messages_readMessageContents) {
            return Ghost.hides(account, Ghost.READS, ((TLRPC.TL_messages_readMessageContents) request).pureDialogId);
        }
        if (request instanceof TLRPC.TL_channels_readMessageContents) {
            return Ghost.hides(account, Ghost.READS, channel(((TLRPC.TL_channels_readMessageContents) request).channel));
        }
        if (request instanceof TLRPC.TL_messages_readMentions) {
            return Ghost.hides(account, Ghost.READS, peer(account, ((TLRPC.TL_messages_readMentions) request).peer));
        }
        if (request instanceof TLRPC.TL_messages_readReactions) {
            return Ghost.hides(account, Ghost.READS, peer(account, ((TLRPC.TL_messages_readReactions) request).peer));
        }
        if (request instanceof TLRPC.TL_messages_readPollVotes) {
            return Ghost.hides(account, Ghost.READS, peer(account, ((TLRPC.TL_messages_readPollVotes) request).peer));
        }
        if (request instanceof TL_stories.TL_stories_readStories) {
            final TL_stories.TL_stories_readStories read = (TL_stories.TL_stories_readStories) request;
            return GhostReads.blocksStories(account, peer(account, read.peer), read.max_id);
        }
        if (request instanceof TL_stories.TL_stories_incrementStoryViews) {
            return Ghost.hides(account, Ghost.STORIES, peer(account, ((TL_stories.TL_stories_incrementStoryViews) request).peer));
        }
        return false;
    }

    private static String activity(TLRPC.SendMessageAction action) {
        if (action instanceof TLRPC.TL_sendMessageCancelAction) {
            return "cancel";
        } else if (action instanceof TLRPC.TL_sendMessageTypingAction || action instanceof TLRPC.TL_sendMessageChooseContactAction || action instanceof TLRPC.TL_sendMessageGeoLocationAction) {
            return "typingText";
        } else if (action instanceof TLRPC.TL_sendMessageRecordAudioAction || action instanceof TLRPC.TL_sendMessageUploadAudioAction) {
            return "recordingVoice";
        } else if (action instanceof TLRPC.TL_sendMessageRecordRoundAction || action instanceof TLRPC.TL_sendMessageRecordVideoAction) {
            return "recordingInstantVideo";
        } else if (action instanceof TLRPC.TL_sendMessageUploadRoundAction) {
            return "uploadingInstantVideo";
        } else if (action instanceof TLRPC.TL_sendMessageUploadVideoAction) {
            return "uploadingVideo";
        } else if (action instanceof TLRPC.TL_sendMessageUploadPhotoAction) {
            return "uploadingPhoto";
        } else if (action instanceof TLRPC.TL_sendMessageUploadDocumentAction) {
            return "uploadingFile";
        } else if (action instanceof TLRPC.TL_sendMessageChooseStickerAction) {
            return "choosingSticker";
        } else if (action instanceof TLRPC.TL_sendMessageGamePlayAction) {
            return "playingGame";
        } else if (action instanceof TLRPC.TL_speakingInGroupCallAction) {
            return "speakingInGroupCall";
        } else if (action instanceof TLRPC.TL_sendMessageEmojiInteraction) {
            return "interactingWithEmoji";
        } else if (action instanceof TLRPC.TL_sendMessageEmojiInteractionSeen) {
            return "seeingEmojiInteraction";
        }
        return null;
    }

    private static boolean blocksTyping(int account, long dialogId, String activity) {
        if (activity == null) {
            return false;
        }
        final String key = account + "_" + dialogId;
        if ("cancel".equals(activity)) {
            return !startedTyping.remove(key) && Ghost.hides(account, Ghost.TYPING, dialogId);
        }
        if (Ghost.hidesActivity(account, dialogId, activity)) {
            return true;
        }
        if (Ghost.hidesOnline(account) && dialogId > 0 && Ghost.opensOnlineWindow(account)) {
            return true;
        }
        startedTyping.add(key);
        return false;
    }

    public static void onResponse(int account, TLObject request, TLObject response, TLRPC.TL_error error) {
        if (error != null) {
            return;
        }
        GhostOnline.onAnswered(account, request);
        if (response instanceof TLRPC.messages_Dialogs) {
            GhostReads.patchDialogs(account, ((TLRPC.messages_Dialogs) response).dialogs);
            return;
        }
        if (response instanceof TLRPC.TL_messages_peerDialogs) {
            GhostReads.patchDialogs(account, ((TLRPC.TL_messages_peerDialogs) response).dialogs);
            return;
        }
        if (response instanceof TLRPC.TL_messages_forumTopics && request instanceof TL_forum.TL_messages_getForumTopics) {
            GhostReads.patchTopics(account, peer(account, ((TL_forum.TL_messages_getForumTopics) request).peer), ((TLRPC.TL_messages_forumTopics) response).topics);
            return;
        }
        if (response instanceof TLRPC.TL_updates_channelDifferenceTooLong) {
            final ArrayList<TLRPC.Dialog> dialogs = new ArrayList<>();
            dialogs.add(((TLRPC.TL_updates_channelDifferenceTooLong) response).dialog);
            GhostReads.patchDialogs(account, dialogs);
            return;
        }
        if (response instanceof TL_stories.TL_stories_allStories) {
            GhostReads.patchStories(account, ((TL_stories.TL_stories_allStories) response).peer_stories);
            return;
        }
        if (response instanceof TL_stories.TL_stories_peerStories) {
            final ArrayList<TL_stories.PeerStories> stories = new ArrayList<>();
            stories.add(((TL_stories.TL_stories_peerStories) response).stories);
            GhostReads.patchStories(account, stories);
            return;
        }
        long dialogId = 0;
        long threadId = 0;
        boolean scheduled = false;
        if (request instanceof TLRPC.TL_messages_sendMessage) {
            final TLRPC.TL_messages_sendMessage send = (TLRPC.TL_messages_sendMessage) request;
            dialogId = peer(account, send.peer);
            threadId = thread(send.reply_to);
            scheduled = send.schedule_date != 0;
        } else if (request instanceof TLRPC.TL_messages_sendMedia) {
            final TLRPC.TL_messages_sendMedia send = (TLRPC.TL_messages_sendMedia) request;
            dialogId = peer(account, send.peer);
            threadId = thread(send.reply_to);
            scheduled = send.schedule_date != 0;
        } else if (request instanceof TLRPC.TL_messages_sendMultiMedia) {
            final TLRPC.TL_messages_sendMultiMedia send = (TLRPC.TL_messages_sendMultiMedia) request;
            dialogId = peer(account, send.peer);
            threadId = thread(send.reply_to);
            scheduled = send.schedule_date != 0;
        } else if (request instanceof TLRPC.TL_messages_sendInlineBotResult) {
            final TLRPC.TL_messages_sendInlineBotResult send = (TLRPC.TL_messages_sendInlineBotResult) request;
            dialogId = peer(account, send.peer);
            threadId = thread(send.reply_to);
            scheduled = send.schedule_date != 0;
        } else if (request instanceof TLRPC.TL_messages_forwardMessages) {
            final TLRPC.TL_messages_forwardMessages send = (TLRPC.TL_messages_forwardMessages) request;
            dialogId = peer(account, send.to_peer);
            threadId = send.top_msg_id;
            scheduled = send.schedule_date != 0;
        } else if (request instanceof TLRPC.TL_messages_sendReaction) {
            dialogId = peer(account, ((TLRPC.TL_messages_sendReaction) request).peer);
        } else if (request instanceof TLRPC.TL_messages_sendVote) {
            dialogId = peer(account, ((TLRPC.TL_messages_sendVote) request).peer);
        } else if (request instanceof TLRPC.TL_messages_sendEncrypted) {
            dialogId = DialogObject.makeEncryptedDialogId(((TLRPC.TL_messages_sendEncrypted) request).peer.chat_id);
        } else if (request instanceof TLRPC.TL_messages_sendEncryptedFile) {
            dialogId = DialogObject.makeEncryptedDialogId(((TLRPC.TL_messages_sendEncryptedFile) request).peer.chat_id);
        }
        if (dialogId == 0) {
            return;
        }
        if (Ghost.hidesOnline(account)) {
            MessagesController.getInstance(account).pureSendOffline();
        }
        if (!scheduled) {
            final long chat = dialogId;
            final long thread = threadId;
            Utilities.stageQueue.postRunnable(() -> GhostReads.onAction(account, chat, thread));
        }
    }

    private static long thread(TLRPC.InputReplyTo reply) {
        return reply instanceof TLRPC.TL_inputReplyToMessage ? reply.top_msg_id : 0;
    }

    public static boolean hidesSecretRead(int account, int chatId) {
        return Ghost.hides(account, Ghost.READS, DialogObject.makeEncryptedDialogId(chatId));
    }
}
