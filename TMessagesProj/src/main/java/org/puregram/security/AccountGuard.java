package org.puregram.security;

import android.app.Activity;
import android.app.Dialog;
import android.view.Window;
import android.view.WindowManager;

import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.LaunchActivity;

public final class AccountGuard {

    private static Dialog cover;
    private static int returning = -1;

    private AccountGuard() {
    }

    static boolean isCovered() {
        return cover != null && cover.isShowing();
    }

    public static void onSwitched(LaunchActivity activity, int previous, int account) {
        if (returning == account) {
            returning = -1;
            return;
        }
        if (SecuritySettings.accountSwitch.get() && !isCovered()) {
            show(activity, previous);
        }
    }

    static void restore(Activity activity) {
        final int previous = SecuritySettings.guardedFrom.get();
        if (previous < 0 || !(activity instanceof LaunchActivity)) {
            return;
        }
        cover = null;
        AndroidUtilities.runOnUIThread(() -> {
            if (SecuritySettings.accountSwitch.get() && !isCovered()) {
                show((LaunchActivity) activity, previous);
            }
        });
    }

    private static void show(LaunchActivity activity, int previous) {
        if (activity.isFinishing()) {
            return;
        }
        SecuritySettings.guardedFrom.set(previous);
        final Dialog dialog = new Dialog(activity, R.style.TransparentDialogNoAnimation) {
            @Override
            public void onBackPressed() {
                goBack(activity, previous);
            }
        };
        cover = dialog;
        dialog.setCancelable(false);
        dialog.setContentView(new LockCover(activity, null, PureStrings.get("security.accounts.coverTitle"), () -> ask(activity, dialog), LocaleController.getString(R.string.Back), () -> goBack(activity, previous)));
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        }
        dialog.show();
        AndroidUtilities.runOnUIThread(() -> {
            if (dialog.isShowing() && !SharedConfig.isWaitingForPasscodeEnter) {
                ask(activity, dialog);
            }
        }, 300);
    }

    private static void close(Dialog dialog) {
        try {
            dialog.dismiss();
        } catch (Exception ignore) {
        }
        if (cover == dialog) {
            cover = null;
        }
    }

    private static void ask(Activity activity, Dialog dialog) {
        Auth.ask(activity, PureStrings.get("security.auth.reasonAccount"), granted -> {
            if (granted) {
                SecuritySettings.guardedFrom.set(-1);
                close(dialog);
            }
        });
    }

    private static void goBack(LaunchActivity activity, int previous) {
        if (cover == null) {
            return;
        }
        if (previous == UserConfig.selectedAccount || !UserConfig.isValidAccount(previous) || !UserConfig.getInstance(previous).isClientActivated()) {
            activity.moveTaskToBack(true);
            return;
        }
        returning = previous;
        activity.switchToAccount(previous, true);
        SecuritySettings.guardedFrom.set(-1);
        close(cover);
    }
}
