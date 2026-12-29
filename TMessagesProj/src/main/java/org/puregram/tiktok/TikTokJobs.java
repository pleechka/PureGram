package org.puregram.tiktok;

import android.graphics.Bitmap;
import android.text.TextUtils;

import org.puregram.core.Gallery;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessageSuggestionParams;
import org.telegram.messenger.SendMessageChatArguments;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

final class TikTokJobs {

    static final class Target implements Cloneable {
        int account;
        long dialogId;
        long topicId;
        MessageObject reply;
        MessageObject thread;
        ChatActivity.ReplyQuote quote;
        boolean notify = true;
        int scheduleDate;
        int scheduleRepeatPeriod;
        long payStars;
        long monoForumPeer;
        MessageSuggestionParams suggestion;
        SendMessageChatArguments arguments;
        CharSequence caption;
        CharSequence original;

        Target copy() {
            try {
                return (Target) clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    enum State {RESOLVING, DOWNLOADING, SAVING, DONE, FAILED}

    static final class Job {
        TikTokLinks.Link link;
        Target target;
        boolean autoSend;
        boolean save;
        State state = State.RESOLVING;
        TikTokClient.Item item;
        TikTokClient client;
        TikTokClient.Failure failure;
        final ArrayList<File> files = new ArrayList<>();
        boolean saved;
        boolean sent;
        boolean sentLinkInstead;
        long done;
        long total;
        int photo;

        boolean isActive() {
            return state != State.DONE && state != State.FAILED;
        }

        float progress() {
            if (state != State.DOWNLOADING) {
                return 0;
            }
            final float part = total > 0 ? Math.min(1f, done / (float) total) : 0;
            return item != null && !item.photos.isEmpty() ? (Math.max(0, photo - 1) + part) / item.photos.size() : part;
        }
    }

    private static final long KEEP = 7L * 24 * 60 * 60 * 1000;

    private static final ArrayList<Job> jobs = new ArrayList<>();
    private static final WeakHashMap<TikTokPanel, Boolean> panels = new WeakHashMap<>();
    private static boolean cleaned;

    private TikTokJobs() {
    }

    static void attach(TikTokPanel panel) {
        panels.put(panel, true);
    }

    static void detach(TikTokPanel panel) {
        panels.remove(panel);
    }

    static List<Job> of(int account, long dialogId) {
        final ArrayList<Job> result = new ArrayList<>();
        for (Job job : jobs) {
            if (job.target.account == account && job.target.dialogId == dialogId) {
                result.add(job);
            }
        }
        return result;
    }

    static void start(TikTokLinks.Link link, Target target, boolean save) {
        for (Job job : jobs) {
            if (job.link.equals(link) && job.target.account == target.account && job.target.dialogId == target.dialogId) {
                if (job.state == State.FAILED) {
                    retry(job);
                }
                return;
            }
        }
        add(link, target, false, save);
    }

    static void startInstead(TikTokLinks.Link link, Target target, boolean save) {
        add(link, target, true, save);
    }

    private static void add(TikTokLinks.Link link, Target target, boolean autoSend, boolean save) {
        clean();
        final Job job = new Job();
        job.link = link;
        job.target = target;
        job.autoSend = autoSend;
        job.save = save;
        jobs.add(job);
        run(job);
    }

    static void retry(Job job) {
        if (job.isActive()) {
            return;
        }
        job.files.clear();
        run(job);
    }

    static void dismiss(Job job) {
        jobs.remove(job);
        if (job.client != null) {
            job.client.cancel();
            job.client = null;
        }
        if (!job.sent) {
            final ArrayList<File> files = new ArrayList<>(job.files);
            Utilities.globalQueue.postRunnable(() -> {
                for (File file : files) {
                    file.delete();
                }
            });
        }
        publish();
    }

    private static void publish() {
        for (TikTokPanel panel : new ArrayList<>(panels.keySet())) {
            panel.update(true);
        }
    }

    private static File directory() {
        final File result = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), "puregram-tiktok");
        result.mkdirs();
        return result;
    }

    private static void clean() {
        if (cleaned) {
            return;
        }
        cleaned = true;
        Utilities.globalQueue.postRunnable(() -> {
            final File[] files = directory().listFiles();
            for (int i = 0; files != null && i < files.length; i++) {
                if (System.currentTimeMillis() - files[i].lastModified() > KEEP) {
                    files[i].delete();
                }
            }
        });
    }

    private static void run(Job job) {
        final TikTokClient client = new TikTokClient();
        job.client = client;
        job.failure = null;
        job.done = job.total = 0;
        job.photo = 0;
        job.state = State.RESOLVING;
        publish();
        new Thread(() -> {
            try {
                String id = job.link.id;
                if (id == null) {
                    id = TikTokLinks.itemId(client.resolve(job.link.shortUrl));
                    if (id == null) {
                        throw new TikTokClient.Failure("badLink");
                    }
                }
                final TikTokClient.Item item = client.item(id);
                post(job, client, () -> {
                    job.item = item;
                    job.state = State.DOWNLOADING;
                    publish();
                });
                final ArrayList<File> files = download(job, client, item);
                final boolean video = item.photos.isEmpty();
                if (job.save) {
                    post(job, client, () -> {
                        job.state = State.SAVING;
                        publish();
                    });
                }
                boolean saved = job.save;
                for (File file : job.save ? files : new ArrayList<File>()) {
                    saved &= Gallery.save(file, file.getName(), video ? "video/mp4" : "image/jpeg");
                }
                final boolean savedFinal = saved;
                post(job, client, () -> {
                    job.client = null;
                    job.files.clear();
                    job.files.addAll(files);
                    job.saved = savedFinal;
                    job.state = State.DONE;
                    if (job.autoSend && !job.sentLinkInstead) {
                        send(job);
                    }
                    publish();
                });
            } catch (TikTokClient.Failure e) {
                post(job, client, () -> {
                    job.client = null;
                    job.failure = e;
                    job.state = State.FAILED;
                    sendOriginal(job);
                    publish();
                });
            }
        }, "puregram-tiktok").start();
    }

    private static void post(Job job, TikTokClient client, Runnable action) {
        AndroidUtilities.runOnUIThread(() -> {
            if (job.client == client && jobs.contains(job)) {
                action.run();
            }
        });
    }

    private static ArrayList<File> download(Job job, TikTokClient client, TikTokClient.Item item) throws TikTokClient.Failure {
        final ArrayList<File> files = new ArrayList<>();
        final String name = "tiktok-" + item.id + "-" + Long.toString(System.currentTimeMillis(), 36);
        final long[] shown = new long[2];
        if (item.photos.isEmpty()) {
            final File file = new File(directory(), name + ".mp4");
            client.download(item.video, file, (done, total) -> progress(job, client, shown, 1, done, total));
            if (!isVideo(file)) {
                file.delete();
                throw new TikTokClient.Failure("unavailable");
            }
            files.add(file);
            return files;
        }
        TikTokClient.Failure failure = null;
        for (int i = 0; i < item.photos.size(); i++) {
            final int number = i + 1;
            final File file = new File(directory(), name + "-" + number + ".jpg");
            shown[0] = 0;
            try {
                client.download(item.photos.get(i), file, (done, total) -> progress(job, client, shown, number, done, total));
                files.add(file);
            } catch (TikTokClient.Failure e) {
                if (e.code.equals("cancelled")) {
                    throw e;
                }
                failure = e;
            }
        }
        if (files.isEmpty()) {
            throw failure != null ? failure : new TikTokClient.Failure("unavailable");
        }
        return files;
    }

    private static void progress(Job job, TikTokClient client, long[] shown, int photo, long done, long total) {
        final long now = System.currentTimeMillis();
        if (now - shown[0] < 100 && done != total) {
            return;
        }
        shown[0] = now;
        post(job, client, () -> {
            job.photo = photo;
            job.done = done;
            job.total = total;
            publish();
        });
    }

    private static boolean isVideo(File file) {
        try (InputStream input = new FileInputStream(file)) {
            final byte[] head = new byte[8];
            return input.read(head) == 8 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p';
        } catch (Exception e) {
            return false;
        }
    }

    static void send(Job job) {
        if (job.sent || job.state != State.DONE || job.files.isEmpty()) {
            return;
        }
        job.sent = true;
        final Target target = job.target;
        final CharSequence[] caption = {target.caption == null ? "" : target.caption};
        final ArrayList<TLRPC.MessageEntity> entities = MediaDataController.getInstance(target.account).getEntities(caption, true);
        final AccountInstance account = AccountInstance.getInstance(target.account);
        if (!job.item.photos.isEmpty()) {
            for (int from = 0; from < job.files.size(); from += 10) {
                final ArrayList<SendMessagesHelper.SendingMediaInfo> media = new ArrayList<>();
                for (File file : job.files.subList(from, Math.min(job.files.size(), from + 10))) {
                    final SendMessagesHelper.SendingMediaInfo info = new SendMessagesHelper.SendingMediaInfo();
                    info.path = file.getAbsolutePath();
                    if (from == 0 && media.isEmpty() && caption[0].length() > 0) {
                        info.caption = caption[0].toString();
                        info.entities = entities;
                    }
                    media.add(info);
                }
                SendMessagesHelper.prepareSendingMedia(account, media, target.dialogId, from == 0 ? target.reply : null, target.thread, null, from == 0 ? target.quote : null, false, media.size() > 1, null, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, target.scheduleDate != 0 ? ChatActivity.MODE_SCHEDULED : 0, false, null, target.arguments, 0, false, target.payStars, target.monoForumPeer, from == 0 ? target.suggestion : null, null, false);
            }
        } else if (DialogObject.isEncryptedDialog(target.dialogId)) {
            SendMessagesHelper.prepareSendingVideo(account, job.files.get(0).getAbsolutePath(), null, null, null, target.dialogId, target.reply, target.thread, null, target.quote, entities, 0, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, false, false, caption[0], target.arguments, 0, target.payStars, target.monoForumPeer, target.suggestion, false);
        } else {
            sendVideo(job, caption[0].toString(), entities);
        }
        publish();
        AndroidUtilities.runOnUIThread(() -> dismiss(job), 4000);
    }

    private static void sendVideo(Job job, String caption, ArrayList<TLRPC.MessageEntity> entities) {
        final Target target = job.target;
        final TikTokClient.Item item = job.item;
        final File file = job.files.get(0);
        Utilities.globalQueue.postRunnable(() -> {
            final String path = file.getAbsolutePath();
            final TLRPC.TL_document document = new TLRPC.TL_document();
            document.file_reference = new byte[0];
            document.mime_type = "video/mp4";
            document.size = file.length();
            final Bitmap frame = SendMessagesHelper.createVideoThumbnailAtTime(path, 0);
            final TLRPC.PhotoSize thumb = frame == null ? null : ImageLoader.scaleAndSaveImage(frame, 320, 320, 55, false);
            if (thumb != null) {
                document.thumbs.add(thumb);
                document.flags |= 1;
            }
            final TLRPC.TL_documentAttributeVideo video = new TLRPC.TL_documentAttributeVideo();
            video.supports_streaming = true;
            video.w = item.width > 0 ? item.width : frame == null ? 0 : frame.getWidth();
            video.h = item.height > 0 ? item.height : frame == null ? 0 : frame.getHeight();
            video.duration = item.duration;
            document.attributes.add(video);
            final TLRPC.TL_documentAttributeFilename name = new TLRPC.TL_documentAttributeFilename();
            name.file_name = "tiktok-" + item.id + ".mp4";
            document.attributes.add(name);
            AndroidUtilities.runOnUIThread(() -> {
                final SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(document, null, path, target.dialogId, target.reply, target.thread, caption, entities, null, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, 0, null, null, false);
                fill(params, target);
                SendMessagesHelper.getInstance(target.account).sendMessage(params);
            });
        });
    }

    private static void fill(SendMessagesHelper.SendMessageParams params, Target target) {
        params.replyQuote = target.quote;
        params.sendMessageChatArguments = target.arguments;
        params.payStars = target.payStars;
        params.monoForumPeer = target.monoForumPeer;
        params.suggestionParams = target.suggestion;
    }

    private static void sendOriginal(Job job) {
        final Target target = job.target;
        if (!job.autoSend || job.sentLinkInstead || TextUtils.isEmpty(target.original)) {
            return;
        }
        job.sentLinkInstead = true;
        final CharSequence[] text = {target.original};
        final ArrayList<TLRPC.MessageEntity> entities = MediaDataController.getInstance(target.account).getEntities(text, true);
        final SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(text[0].toString(), target.dialogId, target.reply, target.thread, null, true, entities, null, null, target.notify, target.scheduleDate, target.scheduleRepeatPeriod, null, false);
        fill(params, target);
        SendMessagesHelper.getInstance(target.account).sendMessage(params);
    }
}
