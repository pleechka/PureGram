package org.puregram.people;

import static org.puregram.core.PureStrings.get;

import android.database.Cursor;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.puregram.core.Peers;
import org.puregram.core.PureDb;
import org.puregram.security.ChatLock;
import org.puregram.shell.Tabs;
import org.puregram.spy.FeedScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

public final class Away {

    static final class Chat {
        final long dialogId;
        final int count;
        final String text;

        Chat(long dialogId, int count, String text) {
            this.dialogId = dialogId;
            this.count = count;
            this.text = text;
        }
    }

    static final class Summary {
        final ArrayList<Chat> deleted = new ArrayList<>();
        final ArrayList<Chat> edited = new ArrayList<>();
        ArrayList<People.Person> people = new ArrayList<>();

        boolean isEmpty() {
            return deleted.isEmpty() && edited.isEmpty() && people.isEmpty();
        }

        String text() {
            final ArrayList<String> parts = new ArrayList<>();
            if (!deleted.isEmpty()) {
                parts.add(get("away.toast.deleted", "number", count(deleted)));
            }
            if (!edited.isEmpty()) {
                parts.add(get("away.toast.edited", "number", count(edited)));
            }
            if (!people.isEmpty()) {
                parts.add(get("away.toast.people", "number", people.size()));
            }
            return TextUtils.join(" · ", parts);
        }

        private static int count(ArrayList<Chat> chats) {
            int result = 0;
            for (Chat chat : chats) {
                result += chat.count;
            }
            return result;
        }
    }

    private static final int ATTEMPTS = 180;
    private static final int DURATION = 10000;

    private static int from;
    private static int calm;
    private static int attempts;
    private static Summary ready;
    private static int readyAccount;
    private static Bulletin notice;
    private static long shownAt;
    private static final Runnable check = Away::check;

    private Away() {
    }

    public static void start() {
        final ForegroundDetector detector = ForegroundDetector.getInstance();
        if (detector == null) {
            return;
        }
        detector.addListener(new ForegroundDetector.Listener() {
            @Override
            public void onBecameForeground() {
                returned();
            }

            @Override
            public void onBecameBackground() {
                left();
            }
        });
        if (detector.isForeground()) {
            returned();
        }
    }

    private static int now() {
        return (int) (System.currentTimeMillis() / 1000);
    }

    private static void left() {
        AndroidUtilities.cancelRunOnUIThread(check);
        PeopleSettings.leftAt.set(from != 0 ? from : now());
        from = 0;
        final Bulletin shown = notice;
        notice = null;
        if (shown != null) {
            shown.hide(false, 0);
        }
    }

    private static void returned() {
        final int leftAt = PeopleSettings.leftAt.get();
        if (leftAt == 0) {
            return;
        }
        PeopleSettings.leftAt.set(0);
        int minimum = 60;
        try {
            minimum = Integer.parseInt(PeopleSettings.awayMinimum.get());
        } catch (NumberFormatException ignore) {
        }
        if (!PeopleSettings.away.get() || now() - leftAt < minimum * 60) {
            return;
        }
        from = leftAt;
        calm = 0;
        attempts = 0;
        ready = null;
        AndroidUtilities.cancelRunOnUIThread(check);
        AndroidUtilities.runOnUIThread(check, 1000);
    }

    private static void check() {
        if (from == 0 || ++attempts > ATTEMPTS) {
            from = 0;
            return;
        }
        final int account = UserConfig.selectedAccount;
        if (ready != null && readyAccount == account) {
            if (!AndroidUtilities.needShowPasscode(false) && !SharedConfig.isWaitingForPasscodeEnter && show(account, ready)) {
                return;
            }
        } else if (ConnectionsManager.getInstance(account).getConnectionState() != ConnectionsManager.ConnectionStateConnected) {
            calm = 0;
        } else if (++calm == 3) {
            collect(account);
        }
        AndroidUtilities.runOnUIThread(check, 1000);
    }

    private static void collect(int current) {
        final int start = from;
        Utilities.globalQueue.postRunnable(() -> {
            final int end = now();
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (!UserConfig.getInstance(account).isClientActivated()) {
                    continue;
                }
                final Summary summary = collect(account, start, end);
                if (!summary.isEmpty()) {
                    PeopleSettings.lastFrom.set(account, start);
                    PeopleSettings.lastTo.set(account, end);
                }
                if (account == current) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (from != start) {
                            return;
                        }
                        if (summary.isEmpty()) {
                            from = 0;
                        } else {
                            ready = summary;
                            readyAccount = current;
                        }
                    });
                }
            }
        });
    }

    private static boolean show(int account, Summary summary) {
        final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null || fragment.getCurrentAccount() != account || !(fragment.getParentActivity() instanceof LaunchActivity) || fragment.getVisibleDialog() != null || Bulletin.getVisibleBulletin() != null) {
            return false;
        }
        final FrameLayout root = ((LaunchActivity) fragment.getParentActivity()).frameLayout;
        final FrameLayout place = new FrameLayout(root.getContext());
        final int lowest = fragment.getBulletinDelegate() == null ? 0 : fragment.getBulletinDelegate().getBottomOffset(0);
        Bulletin.addDelegate(place, new Bulletin.Delegate() {
            @Override
            public int getBottomOffset(int tag) {
                final WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(place);
                final int keyboard = insets == null ? 0 : insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                return Math.max(lowest, Math.max(keyboard, AndroidUtilities.navigationBarHeight) + AndroidUtilities.dp(Math.max(56, Tabs.HEIGHT + Tabs.BOTTOM)));
            }
        });
        ViewCompat.setOnApplyWindowInsetsListener(place, (view, insets) -> {
            view.requestLayout();
            return insets;
        });
        root.addView(place, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final Bulletin bulletin = BulletinFactory.of(place, fragment.getResourceProvider()).createSimpleBulletin(R.raw.chats_infotip, get("away.title"), summary.text(), get("away.toast.open"), () -> {
            final BaseFragment last = LaunchActivity.getSafeLastFragment();
            if (last != null) {
                last.presentFragment(new PeopleScreens.AwayLast());
            }
        });
        bulletin.pureStays = true;
        bulletin.setDuration(DURATION).setOnHideListener(() -> AndroidUtilities.runOnUIThread(() -> {
            root.removeView(place);
            if (notice != bulletin) {
                return;
            }
            notice = null;
            if (Bulletin.getVisibleBulletin() != null && SystemClock.elapsedRealtime() - shownAt < DURATION) {
                AndroidUtilities.runOnUIThread(check, 1000);
            } else {
                from = 0;
                ready = null;
            }
        }));
        notice = bulletin;
        shownAt = SystemClock.elapsedRealtime();
        bulletin.show();
        return true;
    }

    public static boolean isShown() {
        return notice != null;
    }

    public static void pretend() {
        ready = new Summary();
        ready.deleted.add(new Chat(1, 3, ""));
        readyAccount = UserConfig.selectedAccount;
        from = now() - 7200;
        show(UserConfig.selectedAccount, ready);
    }

    public static boolean isKeptWhenLeft() {
        final int start = from;
        left();
        final boolean kept = start != 0 && PeopleSettings.leftAt.get() == start && notice == null;
        PeopleSettings.leftAt.set(0);
        return kept;
    }

    static Summary collect(int account, long from, long to) {
        final Summary result = new Summary();
        if (PeopleSettings.awayDeleted.get()) {
            chats(account, result.deleted, "SELECT dialog_id, COUNT(*), text, MAX(deleted_date) FROM deleted WHERE own = 0 AND deleted_date BETWEEN " + from + " AND " + to + " GROUP BY dialog_id ORDER BY MAX(deleted_date) DESC", false);
        }
        if (PeopleSettings.awayEdited.get()) {
            chats(account, result.edited, "SELECT dialog_id, COUNT(DISTINCT mid), text, MAX(saved_date) FROM edits WHERE own = 0 AND saved_date BETWEEN " + from + " AND " + to + " GROUP BY dialog_id ORDER BY MAX(saved_date) DESC", true);
        }
        if (PeopleSettings.awayPeople.get()) {
            for (People.Person person : People.changed(account, from, to)) {
                if (!ChatLock.hides(account, person.userId) && Peers.user(account, person.userId) != null) {
                    result.people.add(person);
                }
            }
        }
        return result;
    }

    private static void chats(int account, ArrayList<Chat> result, String query, boolean edited) {
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return;
        }
        try (Cursor cursor = pure.getReadableDatabase().rawQuery(query, null)) {
            while (cursor.moveToNext()) {
                final long dialogId = cursor.getLong(0);
                Peers.object(account, dialogId);
                if (!FeedScreen.shows(account, dialogId)) {
                    continue;
                }
                if (edited) {
                    final int kind = Peers.kind(account, dialogId);
                    if (kind == Peers.CHANNEL || kind == Peers.BOT) {
                        continue;
                    }
                }
                final String text = cursor.getString(2);
                final String line = text == null ? "" : text.replace('\n', ' ').trim();
                result.add(new Chat(dialogId, cursor.getInt(1), line.length() > 80 ? line.substring(0, 80) + "…" : line));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
