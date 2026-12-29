package org.puregram.ghost;

import static org.puregram.core.PureStrings.get;

import android.content.Context;
import android.content.Intent;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import org.puregram.ui.PureScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.LaunchActivity;

public final class GhostShortcut {

    public static final String ID = "pure_ghost";
    private static final String ACTION = "org.puregram.GHOST";

    private GhostShortcut() {
    }

    public static void push() {
        final Context context = ApplicationLoader.applicationContext;
        final Intent intent = new Intent(context, LaunchActivity.class);
        intent.setAction(ACTION);
        try {
            ShortcutManagerCompat.pushDynamicShortcut(context, new ShortcutInfoCompat.Builder(context, ID)
                .setShortLabel(get("ghostMode.shortcut.enter"))
                .setLongLabel(get("ghostMode.shortcut.enter"))
                .setIcon(IconCompat.createWithResource(context, R.drawable.pure_shortcut_ghost))
                .setRank(1)
                .setIntent(intent)
                .build());
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static void onIntent(Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) {
            return;
        }
        intent.setAction(Intent.ACTION_MAIN);
        final int account = UserConfig.selectedAccount;
        if (!UserConfig.getInstance(account).isClientActivated()) {
            return;
        }
        GhostSettings.setEnabled(account, true);
        AndroidUtilities.runOnUIThread(() -> PureScreen.toast(LaunchActivity.getSafeLastFragment(), get("android.ghostMode.entered")), 700);
    }
}
