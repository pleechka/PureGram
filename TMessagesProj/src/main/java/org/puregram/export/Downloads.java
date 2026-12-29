package org.puregram.export;

import android.text.TextUtils;

import org.puregram.core.Files;
import org.puregram.history.History;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class Downloads {

    private static final int STALL = 90;
    private static volatile String current;

    private Downloads() {
    }

    public static boolean isExport(String name) {
        return name != null && name.equals(current);
    }

    public static File load(int account, MessageObject message) {
        final TLRPC.MessageMedia source = MessageObject.getMedia(message.messageOwner);
        final Item.Media media = new Item.Media();
        media.parent = message;
        if (source instanceof TLRPC.TL_messageMediaPhoto) {
            media.photo = source.photo;
            media.source = FileLoader.getClosestPhotoSizeWithSize(source.photo.sizes, 2560);
        } else {
            media.source = source.document;
        }
        return media.source == null ? null : load(account, media, () -> false);
    }

    static File load(int account, Item.Media media, History.Stop stop) {
        final FileLoader loader = FileLoader.getInstance(account);
        final String extension = media.photo != null ? "jpg" : null;
        final File ready = find(loader, media, extension);
        if (ready != null) {
            return ready;
        }
        final String name = FileLoader.getAttachFileName(media.source, extension);
        final CountDownLatch latch = new CountDownLatch(1);
        final File[] result = {null};
        final long[] position = {0};
        final NotificationCenter.NotificationCenterDelegate observer = (id, observed, args) -> {
            if (!name.equals(args[0])) {
                return;
            }
            if (id == NotificationCenter.fileLoadProgressChanged) {
                position[0] = (Long) args[1];
                return;
            }
            if (id == NotificationCenter.fileLoaded) {
                result[0] = (File) args[1];
            }
            latch.countDown();
        };
        current = name;
        AndroidUtilities.runOnUIThread(() -> {
            final NotificationCenter center = NotificationCenter.getInstance(account);
            center.addObserver(observer, NotificationCenter.fileLoaded);
            center.addObserver(observer, NotificationCenter.fileLoadFailed);
            center.addObserver(observer, NotificationCenter.fileLoadProgressChanged);
            if (media.photo != null) {
                loader.loadFile(ImageLocation.getForPhoto((TLRPC.PhotoSize) media.source, media.photo), media.parent, extension, FileLoader.PRIORITY_NORMAL, 1);
            } else {
                loader.loadFile((TLRPC.Document) media.source, media.parent, FileLoader.PRIORITY_NORMAL, 1);
            }
        });
        int still = 0;
        long last = 0;
        boolean done = false;
        try {
            while (!stop.stopped() && still < STALL && !(done = latch.await(1, TimeUnit.SECONDS))) {
                if (position[0] != last) {
                    last = position[0];
                    still = 0;
                } else if (ConnectionsManager.getInstance(account).getConnectionState() == ConnectionsManager.ConnectionStateConnected) {
                    still++;
                }
            }
        } catch (InterruptedException ignored) {
        }
        final boolean cancel = !done;
        AndroidUtilities.runOnUIThread(() -> {
            final NotificationCenter center = NotificationCenter.getInstance(account);
            center.removeObserver(observer, NotificationCenter.fileLoaded);
            center.removeObserver(observer, NotificationCenter.fileLoadFailed);
            center.removeObserver(observer, NotificationCenter.fileLoadProgressChanged);
            if (cancel) {
                loader.cancelLoadFile(name);
            }
        });
        current = null;
        final File file = result[0] != null && result[0].exists() ? result[0] : done ? find(loader, media, extension) : null;
        media.loaded = file != null;
        return file;
    }

    private static File find(FileLoader loader, Item.Media media, String extension) {
        final String attached = media.parent instanceof MessageObject ? ((MessageObject) media.parent).messageOwner.attachPath : null;
        if (!TextUtils.isEmpty(attached) && new File(attached).length() > 0) {
            return new File(attached);
        }
        for (int i = 0; i < 2; i++) {
            final File file = loader.getPathToAttach(media.source, extension, i == 1, true);
            if (file != null && file.isFile() && file.length() > 0) {
                return file;
            }
        }
        return null;
    }

    static boolean put(File source, File target, boolean move) {
        target.getParentFile().mkdirs();
        if (move && source.renameTo(target)) {
            return true;
        }
        try (InputStream input = new FileInputStream(source); OutputStream output = new FileOutputStream(target)) {
            Files.copy(input, output);
        } catch (Exception e) {
            FileLog.e(e);
            target.delete();
            return false;
        }
        if (move) {
            source.delete();
        }
        return true;
    }
}
