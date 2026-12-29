package org.puregram.security;

import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class SecretFolder {

    private static final Setting.LongSet members = new Setting.LongSet("security.secretFolder.peers", true);
    private static final Set<Integer> unlocked = Collections.synchronizedSet(new HashSet<>());
    private static final Set<Integer> scheduled = new HashSet<>();

    static {
        members.exported = false;
    }

    private SecretFolder() {
    }

    static boolean isUnlocked(int account) {
        return unlocked.contains(account);
    }

    static boolean protects(int account, long dialogId) {
        return SecuritySettings.folder.get(account) != 0 && SecuritySettings.protectFolderChats.get(account) && !unlocked.contains(account) && members.contains(account, dialogId);
    }

    public static boolean hides(int account, MessagesController.DialogFilter filter) {
        return filter != null && !filter.isDefault() && filter.id == SecuritySettings.folder.get(account) && !unlocked.contains(account);
    }

    public static int visible(int account, List<MessagesController.DialogFilter> filters) {
        int count = 0;
        for (MessagesController.DialogFilter filter : filters) {
            if (!hides(account, filter)) {
                count++;
            }
        }
        return count;
    }

    public static int position(int account, List<MessagesController.DialogFilter> filters, int index) {
        int result = index;
        for (int i = 0; i < index && i < filters.size(); i++) {
            if (hides(account, filters.get(i))) {
                result--;
            }
        }
        return result;
    }

    static void reload(int account) {
        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload, true);
        });
    }

    static void lock() {
        final ArrayList<Integer> accounts = new ArrayList<>(unlocked);
        unlocked.clear();
        for (int account : accounts) {
            reload(account);
        }
    }

    static void choose(int account, int id) {
        SecuritySettings.folder.set(account, id);
        members.set(account, Collections.emptySet());
        unlocked.remove(account);
        refresh(account);
        reload(account);
    }

    static void open(BaseFragment fragment) {
        final int account = fragment.getCurrentAccount();
        final int id = SecuritySettings.folder.get(account);
        SettingsGate.run(fragment, PureStrings.get("security.auth.reasonFolder"), () -> {
            if (MessagesController.getInstance(account).dialogFiltersById.get(id) == null) {
                choose(account, 0);
                PureScreen.toast(fragment, PureStrings.get("security.folder.deleted"));
                return;
            }
            unlocked.add(account);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
            final INavigationLayout layout = fragment.getParentLayout();
            if (layout == null || LaunchActivity.instance == null) {
                return;
            }
            final INavigationLayout main = LaunchActivity.instance.getActionBarLayout();
            final BaseFragment root = main.getFragmentStack().isEmpty() ? null : main.getFragmentStack().get(0);
            while (layout.getFragmentStack().size() > (layout == main ? 2 : 1)) {
                layout.removeFragmentFromStack(layout == main ? 1 : 0);
            }
            fragment.finishFragment();
            if (root instanceof MainTabsActivity) {
                AndroidUtilities.runOnUIThread(() -> ((MainTabsActivity) root).openFolder(id), 400);
            }
        });
    }

    static void scheduleRefresh(int account) {
        if (SecuritySettings.folder.get(account) == 0 || !SecuritySettings.protectFolderChats.get(account) || !scheduled.add(account)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            scheduled.remove(account);
            refresh(account);
        }, 2000);
    }

    static void refresh(int account) {
        final int id = SecuritySettings.folder.get(account);
        final MessagesController controller = MessagesController.getInstance(account);
        final MessagesController.DialogFilter source = controller.dialogFiltersById.get(id);
        if (id == 0 || !SecuritySettings.protectFolderChats.get(account) || !UserConfig.getInstance(account).isClientActivated()) {
            members.set(account, Collections.emptySet());
            return;
        }
        if (source == null) {
            return;
        }
        final MessagesController.DialogFilter filter = new MessagesController.DialogFilter();
        filter.id = source.id;
        filter.flags = source.flags & ~(MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_READ | MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_MUTED);
        filter.alwaysShow = source.alwaysShow;
        filter.neverShow = source.neverShow;
        filter.pinnedDialogs = source.pinnedDialogs;
        final Set<Long> result = new HashSet<>(members.get(account));
        final AccountInstance instance = AccountInstance.getInstance(account);
        for (TLRPC.Dialog dialog : new ArrayList<>(controller.getAllDialogs())) {
            if (filter.includesDialog(instance, dialog.id, dialog)) {
                result.add(dialog.id);
            } else {
                result.remove(dialog.id);
            }
        }
        result.addAll(source.alwaysShow);
        for (int i = 0; i < source.pinnedDialogs.size(); i++) {
            result.add(source.pinnedDialogs.keyAt(i));
        }
        result.removeAll(source.neverShow);
        if (!result.equals(members.get(account))) {
            members.set(account, Collections.unmodifiableSet(result));
        }
    }
}
