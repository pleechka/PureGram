package org.puregram.messages;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class Files {

    private Files() {
    }

    public static File local(int account, TLObject attach) {
        final FileLoader loader = FileLoader.getInstance(account);
        File file = loader.getPathToAttach(attach, true);
        if (file == null || !file.exists()) {
            file = loader.getPathToAttach(attach);
        }
        return file != null && file.exists() && file.length() > 0 ? file : null;
    }

    public static File await(int account, TLRPC.Document document, Object parent, int seconds) {
        final File ready = local(account, document);
        if (ready != null || Thread.currentThread() == android.os.Looper.getMainLooper().getThread()) {
            return ready;
        }
        final String name = FileLoader.getAttachFileName(document);
        final CountDownLatch latch = new CountDownLatch(1);
        final NotificationCenter center = NotificationCenter.getInstance(account);
        final NotificationCenter.NotificationCenterDelegate observer = (id, observerAccount, args) -> {
            if (args.length > 0 && name.equals(args[0])) {
                latch.countDown();
            }
        };
        AndroidUtilities.runOnUIThread(() -> {
            center.addObserver(observer, NotificationCenter.fileLoaded);
            center.addObserver(observer, NotificationCenter.fileLoadFailed);
            FileLoader.getInstance(account).loadFile(document, parent, FileLoader.PRIORITY_HIGH, 0);
        });
        try {
            latch.await(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException ignore) {
        }
        AndroidUtilities.runOnUIThread(() -> {
            center.removeObserver(observer, NotificationCenter.fileLoaded);
            center.removeObserver(observer, NotificationCenter.fileLoadFailed);
        });
        return local(account, document);
    }
}
