package org.puregram.security;

import android.view.Gravity;
import android.view.View;

import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.Collections;

public final class AccountButton {

    private static final int ID = 7130;

    private AccountButton() {
    }

    public static boolean isShown() {
        return SecuritySettings.headerButton.get() && UserConfig.getActivatedAccountsCount() > 1;
    }

    static ArrayList<Integer> accounts() {
        final ArrayList<Integer> result = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                result.add(a);
            }
        }
        Collections.sort(result, (a, b) -> Long.compare(UserConfig.getInstance(a).loginTime, UserConfig.getInstance(b).loginTime));
        return result;
    }

    private static int next(int account) {
        final ArrayList<Integer> accounts = accounts();
        return accounts.isEmpty() ? account : accounts.get((accounts.indexOf(account) + 1) % accounts.size());
    }

    public static ActionBarMenuItem create(DialogsActivity fragment, ActionBarMenu menu) {
        final ActionBarMenuItem item = menu.addItemWithWidth(ID, 0, AndroidUtilities.dp(48));
        final BackupImageView avatar = new BackupImageView(menu.getContext());
        avatar.setRoundRadius(AndroidUtilities.dp(15));
        item.addView(avatar, LayoutHelper.createFrame(30, 30, Gravity.CENTER));
        item.setTag(avatar);
        item.setContentDescription(PureStrings.get("security.accounts.headerButton"));
        item.setOnClickListener(v -> open(fragment, next(fragment.getCurrentAccount())));
        item.setOnLongClickListener(v -> {
            choose(fragment, item);
            return true;
        });
        item.setVisibility(View.GONE);
        update(fragment, item);
        return item;
    }

    public static void update(DialogsActivity fragment, ActionBarMenuItem item) {
        if (item == null || !isShown() || !(item.getTag() instanceof BackupImageView)) {
            return;
        }
        final int account = next(fragment.getCurrentAccount());
        final TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null) {
            return;
        }
        final BackupImageView avatar = (BackupImageView) item.getTag();
        avatar.getImageReceiver().setCurrentAccount(account);
        avatar.setForUserOrChat(user, new AvatarDrawable(user));
    }

    private static void open(DialogsActivity fragment, int account) {
        if (account != fragment.getCurrentAccount() && fragment.getParentActivity() instanceof LaunchActivity) {
            ((LaunchActivity) fragment.getParentActivity()).switchToAccount(account, true);
        }
    }

    private static void choose(DialogsActivity fragment, View anchor) {
        final ItemOptions options = ItemOptions.makeOptions(fragment, anchor);
        for (int account : accounts()) {
            final View row = fragment.accountView(account, account == fragment.getCurrentAccount());
            row.setOnClickListener(v -> {
                options.dismiss();
                open(fragment, account);
            });
            options.addView(row, LayoutHelper.createLinear(230, 48));
        }
        options.setGravity(Gravity.RIGHT);
        options.show();
    }
}
