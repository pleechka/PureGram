package org.puregram.security;

import android.app.Activity;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import org.puregram.core.Peers;
import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SizeNotifierFrameLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class ChatLock {

    private static final class Screen {
        int account;
        long dialogId;
        boolean resumed;
        LockCover cover;
    }

    private static final HashMap<String, Set<BaseFragment>> grants = new HashMap<>();
    private static final Set<Integer> unlockedAccounts = new HashSet<>();
    private static final WeakHashMap<BaseFragment, Screen> screens = new WeakHashMap<>();
    private static final ArrayList<BaseFragment> closing = new ArrayList<>();
    private static long backgroundedAt;
    private static boolean skippedBackground;

    private ChatLock() {
    }

    private static boolean lockable(long dialogId) {
        return dialogId != 0 && dialogId != 777000;
    }

    public static boolean isLocked(int account, long dialogId) {
        if (!SecuritySettings.chatLock.get() || !lockable(dialogId)) {
            return false;
        }
        if (SecuritySettings.allChats.get()) {
            return true;
        }
        final Set<Long> chats = SecuritySettings.lockedChats.get(account);
        return !chats.isEmpty() && (chats.contains(dialogId) || DialogObject.isEncryptedDialog(dialogId) && chats.contains(Peers.secretUser(account, dialogId)));
    }

    public static boolean hides(int account, long dialogId) {
        return isLocked(account, dialogId) || SecretFolder.protects(account, dialogId);
    }

    public static boolean hides(MessageObject message) {
        return message != null && message.messageOwner != null && hides(message.currentAccount, message.getDialogId());
    }

    public static String notification(int account, MessageObject message, boolean[] preview) {
        if (message.isStoryPush || message.isStoryMentionPush || !hides(account, message.getDialogId())) {
            return null;
        }
        if (preview != null) {
            preview[0] = false;
        }
        return PureStrings.get("security.notifications.hiddenText");
    }

    public static CharSequence preview(int account, long dialogId) {
        return hides(account, dialogId) ? PureStrings.get("security.chatLock.previewText") : null;
    }

    private static String key(int account, long dialogId) {
        return account + "_" + dialogId;
    }

    private static boolean needsUnlock(int account, long dialogId, BaseFragment fragment) {
        final boolean folder = SecretFolder.protects(account, dialogId);
        if (!folder && !isLocked(account, dialogId)) {
            return false;
        }
        final Set<BaseFragment> owners = grants.get(key(account, dialogId));
        if (owners != null && !owners.isEmpty()) {
            owners.add(fragment);
            return false;
        }
        return folder || !SecuritySettings.autolock.get() || !unlockedAccounts.contains(account);
    }

    private static void grant(int account, long dialogId, BaseFragment fragment) {
        Set<BaseFragment> owners = grants.get(key(account, dialogId));
        if (owners == null) {
            grants.put(key(account, dialogId), owners = new HashSet<>());
        }
        owners.add(fragment);
        if (SecuritySettings.autolock.get() && isLocked(account, dialogId)) {
            unlockedAccounts.add(account);
        }
    }

    public static void onDestroyed(BaseFragment fragment) {
        screens.remove(fragment);
        for (Iterator<Map.Entry<String, Set<BaseFragment>>> i = grants.entrySet().iterator(); i.hasNext(); ) {
            final Set<BaseFragment> owners = i.next().getValue();
            owners.remove(fragment);
            if (owners.isEmpty()) {
                i.remove();
            }
        }
    }

    public static boolean covers(BaseFragment fragment) {
        final Screen screen = screens.get(fragment);
        return screen != null && screen.cover != null;
    }

    public static void onResume(BaseFragment fragment, long dialogId) {
        final int account = fragment.getCurrentAccount();
        final boolean secret = hides(account, dialogId);
        setRecents(fragment, !secret);
        Screen screen = screens.get(fragment);
        if (!secret && screen == null) {
            return;
        }
        if (screen == null) {
            screens.put(fragment, screen = new Screen());
        }
        screen.account = account;
        screen.dialogId = dialogId;
        screen.resumed = true;
        if (fragment.isInPreviewMode()) {
            if (secret) {
                cover(fragment, screen, true);
            }
        } else if (needsUnlock(account, dialogId, fragment)) {
            cover(fragment, screen, false);
            AndroidUtilities.runOnUIThread(() -> ask(fragment, false), 350);
        } else {
            uncover(fragment, screen);
        }
    }

    public static void onPause(BaseFragment fragment) {
        final Screen screen = screens.get(fragment);
        if (screen != null) {
            screen.resumed = false;
        }
        setRecents(fragment, true);
    }

    private static void setRecents(BaseFragment fragment, boolean visible) {
        if (Build.VERSION.SDK_INT >= 33 && fragment.getParentActivity() != null && (visible || SecuritySettings.autolock.get())) {
            fragment.getParentActivity().setRecentsScreenshotEnabled(visible);
        }
    }

    private static void cover(BaseFragment fragment, Screen screen, boolean preview) {
        if (screen.cover != null || !(fragment.getFragmentView() instanceof SizeNotifierFrameLayout)) {
            return;
        }
        final SizeNotifierFrameLayout parent = (SizeNotifierFrameLayout) fragment.getFragmentView();
        screen.cover = new LockCover(parent.getContext(), fragment.getResourceProvider(), PureStrings.get("security.chatLock.coverTitle"),
            preview ? null : () -> ask(fragment, true), PureStrings.get("security.chatLock.coverClose"), preview ? null : () -> fragment.finishFragment());
        parent.addView(screen.cover, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        parent.setPureCover(screen.cover);
        AndroidUtilities.hideKeyboard(parent);
    }

    private static void uncover(BaseFragment fragment, Screen screen) {
        if (screen.cover == null) {
            return;
        }
        final ViewGroup parent = (ViewGroup) screen.cover.getParent();
        if (parent instanceof SizeNotifierFrameLayout) {
            ((SizeNotifierFrameLayout) parent).setPureCover(null);
        }
        AndroidUtilities.removeFromParent(screen.cover);
        screen.cover = null;
        if (parent != null) {
            parent.invalidate();
            parent.requestLayout();
        }
    }

    private static void ask(BaseFragment fragment, boolean byUser) {
        final Screen screen = screens.get(fragment);
        if (screen == null || screen.cover == null || !screen.resumed || SharedConfig.isWaitingForPasscodeEnter || !byUser && AccountGuard.isCovered()) {
            return;
        }
        final int account = screen.account;
        final long dialogId = screen.dialogId;
        Auth.ask(fragment.getParentActivity(), PureStrings.get("security.auth.reasonChat"), granted -> {
            if (granted && screens.get(fragment) == screen) {
                grant(account, dialogId, fragment);
                uncover(fragment, screen);
            }
        });
    }

    public static View mediaCover(BaseFragment fragment, long dialogId, Runnable onUnlocked) {
        if (fragment == null || fragment.getContext() == null) {
            return null;
        }
        final int account = fragment.getCurrentAccount();
        if (dialogId == UserConfig.getInstance(account).getClientUserId() || !needsUnlock(account, dialogId, fragment)) {
            return null;
        }
        return new LockCover(fragment.getContext(), fragment.getResourceProvider(), PureStrings.get("security.chatLock.mediaCoverTitle"), () -> Auth.ask(fragment.getParentActivity(), PureStrings.get("security.auth.reasonChat"), granted -> {
            if (granted) {
                grant(account, dialogId, fragment);
                onUnlocked.run();
            }
        }), null, null);
    }

    static void onBackground() {
        if (Auth.isRunning()) {
            skippedBackground = true;
            return;
        }
        lock();
    }

    static void onAuthFinished(boolean granted) {
        final boolean skipped = skippedBackground;
        skippedBackground = false;
        if (skipped && !granted) {
            lock();
            onForeground();
        }
    }

    private static void lock() {
        SettingsGate.close();
        backgroundedAt = SystemClock.elapsedRealtime();
        SecretFolder.lock();
        final boolean immediately = SecuritySettings.autolock.get() && SecuritySettings.timeout() <= 0;
        if (immediately) {
            unlockedAccounts.clear();
            grants.clear();
        } else {
            for (String key : new ArrayList<>(grants.keySet())) {
                final int split = key.indexOf('_');
                if (SecretFolder.protects(Integer.parseInt(key.substring(0, split)), Long.parseLong(key.substring(split + 1)))) {
                    grants.remove(key);
                }
            }
        }
        for (BaseFragment fragment : new ArrayList<>(screens.keySet())) {
            final Screen screen = screens.get(fragment);
            if (screen == null || fragment.isInPreviewMode()) {
                continue;
            }
            final boolean chat = isLocked(screen.account, screen.dialogId);
            if (SecretFolder.protects(screen.account, screen.dialogId) || chat && SecuritySettings.autolock.get()) {
                cover(fragment, screen, false);
            }
            if (chat && immediately && fragment.getParentLayout() != null && fragment.getParentLayout().getLastFragment() == fragment) {
                closing.add(fragment);
            }
        }
    }

    static void onForeground() {
        if (backgroundedAt == 0) {
            return;
        }
        final long elapsed = SystemClock.elapsedRealtime() - backgroundedAt;
        backgroundedAt = 0;
        if (SecuritySettings.autolock.get() && elapsed >= SecuritySettings.timeout() * 1000L) {
            unlockedAccounts.clear();
            grants.clear();
        }
        final ArrayList<BaseFragment> list = new ArrayList<>(closing);
        closing.clear();
        for (BaseFragment fragment : list) {
            AndroidUtilities.runOnUIThread(() -> {
                if (fragment.getParentLayout() != null) {
                    fragment.finishFragment(false);
                }
            });
        }
    }

    public static void setLocked(Activity activity, int account, long dialogId, boolean locked) {
        if (locked) {
            SecuritySettings.lockedChats.put(account, dialogId, true);
            SecuritySettings.chatLock.set(true);
            return;
        }
        Auth.ask(activity, PureStrings.get("security.auth.reasonSettings"), granted -> {
            if (granted) {
                SecuritySettings.lockedChats.put(account, dialogId, false);
            }
        });
    }
}
