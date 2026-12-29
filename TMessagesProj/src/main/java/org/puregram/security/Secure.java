package org.puregram.security;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import org.telegram.messenger.FlagSecureReason;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.WeakHashMap;

public final class Secure {

    private static final WeakHashMap<Activity, FlagSecureReason> activities = new WeakHashMap<>();
    private static final WeakHashMap<BaseFragment, FlagSecureReason> lists = new WeakHashMap<>();

    private Secure() {
    }

    public static boolean everything() {
        return SecuritySettings.streamer.get();
    }

    public static boolean chat() {
        return SecuritySettings.hideChat.get();
    }

    public static void attach(Activity activity) {
        final FlagSecureReason reason = new FlagSecureReason(activity.getWindow(), Secure::everything);
        activities.put(activity, reason);
        reason.attach();
        AccountGuard.restore(activity);
    }

    static void update() {
        for (FlagSecureReason reason : activities.values()) {
            reason.invalidate();
        }
    }

    public static void chatList(BaseFragment fragment, boolean visible) {
        FlagSecureReason reason = lists.get(fragment);
        if (reason == null) {
            if (!visible || fragment.getParentActivity() == null) {
                return;
            }
            lists.put(fragment, reason = new FlagSecureReason(fragment.getParentActivity().getWindow(), () -> SecuritySettings.hideChat.get() && SecuritySettings.hideChatList.get()));
        }
        if (visible) {
            reason.attach();
            reason.invalidate();
        } else {
            reason.detach();
            lists.remove(fragment);
        }
    }

    public static void window(Window window) {
        if (window != null && everything()) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    public static int flags(int flags) {
        return everything() ? flags | WindowManager.LayoutParams.FLAG_SECURE : flags;
    }

    public static void popup(View content) {
        if (content == null || !everything()) {
            return;
        }
        View root = content;
        while (root.getParent() instanceof View) {
            root = (View) root.getParent();
        }
        final ViewGroup.LayoutParams params = root.getLayoutParams();
        if (params instanceof WindowManager.LayoutParams) {
            ((WindowManager.LayoutParams) params).flags |= WindowManager.LayoutParams.FLAG_SECURE;
            try {
                ((WindowManager) content.getContext().getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(root, params);
            } catch (Exception ignore) {
            }
        }
    }
}
