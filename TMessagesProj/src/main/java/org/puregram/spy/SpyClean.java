package org.puregram.spy;

import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.util.HashSet;
import java.util.Set;

public final class SpyClean {

    private static final Set<Long> started = new HashSet<>();

    private SpyClean() {
    }

    public static void start(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        if (userId == 0) {
            return;
        }
        synchronized (started) {
            if (!started.add(userId)) {
                return;
            }
        }
        Utilities.globalQueue.postRunnable(() -> {
            Kept.warmUp(account);
            Edits.warmUp(account);
            LocalEdits.warmUp(account);
            Bookmarks.warmUp(account);
        });
        Utilities.globalQueue.postRunnable(() -> run(account), 30000);
    }

    public static void run(int account) {
        final int days = SpySettings.autoClearDays(account);
        if (days == 0) {
            return;
        }
        final long before = System.currentTimeMillis() / 1000 - days * 86400L;
        Kept.clear(account, "deleted_date < " + before);
        Edits.clear(account, "saved_date < " + before);
    }
}
