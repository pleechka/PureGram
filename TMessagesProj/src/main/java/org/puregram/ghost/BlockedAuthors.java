package org.puregram.ghost;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class BlockedAuthors {

    private static final int PAGE = 100;

    private static final Setting.LongSet known = new Setting.LongSet("ghostMode.blockedPeers", true);
    private static final NotificationCenter.NotificationCenterDelegate[] observers = new NotificationCenter.NotificationCenterDelegate[UserConfig.MAX_ACCOUNT_COUNT];
    private static final Runnable[] reloads = new Runnable[UserConfig.MAX_ACCOUNT_COUNT];
    private static final int[] turns = new int[UserConfig.MAX_ACCOUNT_COUNT];

    static {
        known.exported = false;
        for (int i = 0; i < reloads.length; i++) {
            final int account = i;
            reloads[i] = () -> reload(account);
        }
    }

    private BlockedAuthors() {
    }

    public static void start() {
        Setting.observe(setting -> {
            if (setting != null && setting != GhostSettings.hideBlocked) {
                return;
            }
            AndroidUtilities.runOnUIThread(() -> {
                for (int account = 0; account < observers.length; account++) {
                    if (observers[account] != null) {
                        schedule(account, 0);
                        refreshList(account);
                    }
                }
            });
        });
    }

    public static void onAccountStarted(int account) {
        AndroidUtilities.runOnUIThread(() -> {
            if (observers[account] != null) {
                return;
            }
            observers[account] = (id, current, args) -> schedule(account, 1000);
            NotificationCenter.getInstance(account).addObserver(observers[account], NotificationCenter.blockedUsersDidLoad);
            schedule(account, 3000);
        });
    }

    private static void schedule(int account, long delay) {
        AndroidUtilities.cancelRunOnUIThread(reloads[account]);
        AndroidUtilities.runOnUIThread(reloads[account], delay);
    }

    private static void reload(int account) {
        final int turn = ++turns[account];
        if (GhostSettings.hideBlocked.get(account) && UserConfig.getInstance(account).isClientActivated()) {
            load(account, turn, UserConfig.getInstance(account).getClientUserId(), 0, new HashSet<>());
        }
    }

    private static void load(int account, int turn, long owner, int offset, Set<Long> found) {
        final TLRPC.TL_contacts_getBlocked request = new TLRPC.TL_contacts_getBlocked();
        request.offset = offset;
        request.limit = PAGE;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (turn != turns[account] || UserConfig.getInstance(account).getClientUserId() != owner || !(response instanceof TLRPC.contacts_Blocked)) {
                return;
            }
            final TLRPC.contacts_Blocked page = (TLRPC.contacts_Blocked) response;
            for (TLRPC.TL_peerBlocked blocked : page.blocked) {
                found.add(MessageObject.getPeerId(blocked.peer_id));
            }
            final int next = offset + page.blocked.size();
            if (!page.blocked.isEmpty() && next < page.count) {
                load(account, turn, owner, next, found);
            } else if (!found.equals(known.get(account))) {
                known.set(account, Collections.unmodifiableSet(found));
                refreshList(account);
            }
        }));
    }

    private static void refreshList(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload);
    }

    public static boolean hides(MessageObject message) {
        if (message == null || message.messageOwner == null || message.messageOwner.out || message.isSponsored()
            || !GhostSettings.hideBlocked.get(message.currentAccount) || !DialogObject.isChatDialog(message.getDialogId())) {
            return false;
        }
        final long author = MessageObject.getPeerId(message.messageOwner.from_id);
        return author != 0 && author != message.getDialogId()
            && (MessagesController.getInstance(message.currentAccount).blockePeers.indexOfKey(author) >= 0 || known.contains(message.currentAccount, author));
    }
}
