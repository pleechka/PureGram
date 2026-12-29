package org.puregram.ghost;

import android.os.SystemClock;

import org.puregram.core.Peers;
import org.telegram.messenger.UserConfig;

import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class Ghost {

    public static final int READS = 0;
    public static final int STORIES = 1;
    public static final int ONLINE = 2;
    public static final int TYPING = 3;

    private static final long ONLINE_WINDOW = 6000;

    private static final Map<Integer, HashMap<Long, Integer>> openChats = new HashMap<>();
    private static final long[] scheduleChecked = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] onlineFrom = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long[] onlineUntil = new long[UserConfig.MAX_ACCOUNT_COUNT];

    private Ghost() {
    }

    public static boolean active(int account) {
        followSchedule(account);
        return GhostSettings.enabled.get(account);
    }

    private static void followSchedule(int account) {
        final long now = SystemClock.elapsedRealtime();
        if (scheduleChecked[account] != 0 && now - scheduleChecked[account] < 3000) {
            return;
        }
        scheduleChecked[account] = now;
        final boolean due = scheduleDue(account);
        if (due == GhostSettings.scheduleRunning.get(account)) {
            return;
        }
        GhostSettings.scheduleRunning.set(account, due);
        if (due && !GhostSettings.enabled.get(account)) {
            GhostSettings.setEnabled(account, true);
            GhostSettings.scheduleTurnedOn.set(account, true);
        } else if (!due && GhostSettings.scheduleTurnedOn.get(account)) {
            GhostSettings.setEnabled(account, false);
        }
    }

    private static boolean scheduleDue(int account) {
        if (!GhostSettings.scheduleByTime.get(account)) {
            return false;
        }
        final Calendar now = Calendar.getInstance();
        return inWindow(GhostSettings.scheduleFrom.get(account), GhostSettings.scheduleTo.get(account), GhostSettings.scheduleDays.get(account),
            now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE), (now.get(Calendar.DAY_OF_WEEK) + 5) % 7);
    }

    static boolean inWindow(int from, int to, int days, int minute, int weekday) {
        final boolean today = (days & (1 << weekday)) != 0;
        final boolean yesterday = (days & (1 << ((weekday + 6) % 7))) != 0;
        if (from == to) {
            return minute >= from ? today : yesterday;
        }
        if (from < to) {
            return today && minute >= from && minute < to;
        }
        return today && minute >= from || yesterday && minute < to;
    }

    private static boolean functionOn(int account, int function) {
        switch (function) {
            case READS:
                return GhostSettings.hideReads.get(account);
            case STORIES:
                return GhostSettings.hideStories.get(account);
            case ONLINE:
                return GhostSettings.hideOnline.get(account);
            default:
                return GhostSettings.hideTyping.get(account);
        }
    }

    public static boolean hides(int account, int function, long dialogId) {
        final long peer = dialogId == 0 ? 0 : Peers.base(account, dialogId);
        if (peer != 0 && GhostSettings.alwaysChats.contains(account, peer)) {
            return true;
        }
        if (!active(account) || !functionOn(account, function)) {
            return false;
        }
        if (peer == 0) {
            return true;
        }
        final GhostExceptions.Item item = GhostExceptions.find(account, peer);
        if (item != null) {
            if (item.forced) {
                return true;
            }
            switch (function) {
                case READS:
                    return !item.reads;
                case STORIES:
                    return !item.stories;
                case ONLINE:
                    return !item.online;
                default:
                    return !item.typing;
            }
        }
        return !excludedByKind(account, peer);
    }

    public static boolean excludedByKind(int account, long peer) {
        final int kind = Peers.kind(account, peer);
        if (kind == Peers.CHANNEL && GhostSettings.exceptChannels.get(account) || kind == Peers.GROUP && GhostSettings.exceptGroups.get(account)) {
            return true;
        }
        return Peers.inFolders(account, GhostSettings.exceptFolders.get(account), peer);
    }

    static boolean hidesActivity(int account, long dialogId, String activity) {
        if (!hides(account, TYPING, dialogId)) {
            return false;
        }
        final long peer = Peers.base(account, dialogId);
        if (GhostSettings.alwaysChats.contains(account, peer)) {
            return true;
        }
        final GhostExceptions.Item item = GhostExceptions.find(account, peer);
        if (item != null && !item.forced && item.activities != null) {
            return !item.activities.contains(activity);
        }
        for (int i = 0; i < GhostSettings.ACTIVITIES.length; i++) {
            if (GhostSettings.ACTIVITIES[i].equals(activity)) {
                return !GhostSettings.activityShown[i].get(account);
            }
        }
        return true;
    }

    public static boolean readsOnAction(int account, long dialogId) {
        final long peer = Peers.base(account, dialogId);
        final GhostExceptions.Item item = GhostExceptions.find(account, peer);
        if (item != null && item.readOnAction != null) {
            return item.readOnAction;
        }
        return GhostSettings.readOnAction.get(account);
    }

    public static void chatOpened(int account, long dialogId) {
        synchronized (openChats) {
            HashMap<Long, Integer> chats = openChats.get(account);
            if (chats == null) {
                openChats.put(account, chats = new HashMap<>());
            }
            final Integer count = chats.get(dialogId);
            chats.put(dialogId, count == null ? 1 : count + 1);
        }
        GhostReads.onChatOpened(account, dialogId);
    }

    public static void chatClosed(int account, long dialogId) {
        synchronized (openChats) {
            final HashMap<Long, Integer> chats = openChats.get(account);
            final Integer count = chats == null ? null : chats.get(dialogId);
            if (count == null) {
                return;
            }
            if (count <= 1) {
                chats.remove(dialogId);
            } else {
                chats.put(dialogId, count - 1);
            }
        }
    }

    public static boolean isOpen(int account, long dialogId) {
        synchronized (openChats) {
            final HashMap<Long, Integer> chats = openChats.get(account);
            return chats != null && chats.containsKey(dialogId);
        }
    }

    private static Set<Long> openChats(int account) {
        synchronized (openChats) {
            final HashMap<Long, Integer> chats = openChats.get(account);
            return chats == null ? new HashSet<>() : new HashSet<>(chats.keySet());
        }
    }

    public static boolean hidesOnline(int account) {
        boolean exception = false;
        for (long dialogId : openChats(account)) {
            final long peer = Peers.base(account, dialogId);
            if (GhostSettings.alwaysChats.contains(account, peer)) {
                return true;
            }
            exception |= !hides(account, ONLINE, dialogId);
        }
        return active(account) && GhostSettings.hideOnline.get(account) && !exception;
    }

    public static boolean resolveOnline(int account, boolean online) {
        final long now = SystemClock.elapsedRealtime();
        if (hidesOnline(account)) {
            return online && now < onlineUntil[account];
        }
        return online || GhostSettings.alwaysOnline.get(account);
    }

    public static boolean forcesOnline(int account) {
        return GhostSettings.alwaysOnline.get(account) || SystemClock.elapsedRealtime() < onlineUntil[account];
    }

    static boolean opensOnlineWindow(int account) {
        final long now = SystemClock.elapsedRealtime();
        final boolean opened = now < onlineUntil[account];
        if (!opened) {
            onlineFrom[account] = now;
        }
        onlineUntil[account] = now + ONLINE_WINDOW;
        return !opened || now - onlineFrom[account] < 1500;
    }
}
