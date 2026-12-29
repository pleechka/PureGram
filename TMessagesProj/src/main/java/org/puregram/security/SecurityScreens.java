package org.puregram.security;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.view.ViewGroup;

import org.puregram.extras.Extras;
import org.puregram.core.Setting;
import org.puregram.ui.PeerPicker;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.PasscodeActivity;

import java.util.ArrayList;

public final class SecurityScreens {

    private static final int[] TIMEOUTS = {0, 15, 30, 60, 300};
    private static final int[] AUTOLOCKS = {0, 60, 120, 300, 600, 900, 1800, 3600, 7200, 18000, 28800, 86400};

    private SecurityScreens() {
    }

    private abstract static class Guarded extends PureScreen {

        private LockCover cover;

        @Override
        public boolean onFragmentCreate() {
            SettingsGate.enter();
            return super.onFragmentCreate();
        }

        @Override
        public void onFragmentDestroy() {
            super.onFragmentDestroy();
            SettingsGate.leave();
        }

        @Override
        public void onResume() {
            super.onResume();
            if (SettingsGate.isOpen()) {
                uncover();
                return;
            }
            if (cover == null && fragmentView instanceof SizeNotifierFrameLayout) {
                final SizeNotifierFrameLayout parent = (SizeNotifierFrameLayout) fragmentView;
                cover = new LockCover(parent.getContext(), getResourceProvider(), get("security.auth.reasonSettings"), this::ask, get("security.chatLock.coverClose"), this::finishFragment);
                parent.addView(cover, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
                parent.setPureCover(cover);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (cover != null && !isPaused && !SharedConfig.isWaitingForPasscodeEnter) {
                    ask();
                }
            }, 350);
        }

        private void ask() {
            SettingsGate.run(this, this::uncover);
        }

        private void uncover() {
            if (cover == null) {
                return;
            }
            final ViewGroup parent = (ViewGroup) cover.getParent();
            if (parent instanceof SizeNotifierFrameLayout) {
                ((SizeNotifierFrameLayout) parent).setPureCover(null);
            }
            AndroidUtilities.removeFromParent(cover);
            cover = null;
        }
    }

    public static class Main extends Guarded {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.security");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("menu.tab.security.chatProtection"), get("menu.tab.security.chatProtectionInfo"), Chats::new).icon(R.drawable.msg_secret);
            rows.link(get("menu.tab.security.passcode"), get("menu.tab.security.passcodeInfo"), Passcode::new).icon(R.drawable.msg_permissions);
            rows.link(get("menu.tab.security.accounts"), get("menu.tab.security.accountsInfo"), Accounts::new).icon(R.drawable.msg_groups);
        }
    }

    public static class Chats extends Guarded {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.security.chatProtection");
        }

        @Override
        public void build(Rows rows) {
            final int account = rows.account;
            rows.toggle(SecuritySettings.chatLock, get("security.chatLock.toggle"), get("security.chatLock.toggleInfo")).keywords(get("security.chatLock.keywords"));
            if (SecuritySettings.chatLock.get()) {
                rows.toggle(SecuritySettings.allChats, get("security.chatLock.allChats"), get("security.chatLock.allChatsInfo"));
                rows.toggle(SecuritySettings.autolock, get("security.chatLock.autolock"), get("security.chatLock.autolockInfo"));
                if (SecuritySettings.autolock.get()) {
                    final String[] values = new String[TIMEOUTS.length];
                    final String[] titles = new String[TIMEOUTS.length];
                    for (int i = 0; i < TIMEOUTS.length; i++) {
                        values[i] = String.valueOf(TIMEOUTS[i]);
                        titles[i] = TIMEOUTS[i] == 0 ? get("security.chatLock.timeoutImmediately") : TIMEOUTS[i] < 60 ? plural("security.chatLock.timeoutSeconds", TIMEOUTS[i]) : plural("security.chatLock.timeoutMinutes", TIMEOUTS[i] / 60);
                    }
                    rows.choice(SecuritySettings.autolockTimeout, get("security.chatLock.timeout"), null, values, titles);
                }
                if (!SecuritySettings.allChats.get()) {
                    PeerPicker.addRows(this, rows, SecuritySettings.lockedChats, get("security.chatLock.choose"), get("security.chatLock.choose"));
                }
            }
            rows.footer(get("security.chatLock.footer"));

            final ArrayList<MessagesController.DialogFilter> filters = new ArrayList<>();
            for (MessagesController.DialogFilter filter : MessagesController.getInstance(account).getDialogFilters()) {
                if (!filter.isDefault()) {
                    filters.add(filter);
                }
            }
            final int chosen = SecuritySettings.folder.get(account);
            rows.header(get("security.folder.header"));
            if (chosen != 0) {
                rows.action(get("security.folder.open"), null, () -> SecretFolder.open(this)).icon(R.drawable.msg_folders).keywords(get("security.folder.keywords"));
                rows.toggle(SecuritySettings.protectFolderChats, get("security.folder.protectChats"), get("security.folder.protectChatsInfo"));
            }
            if (filters.isEmpty() && chosen == 0) {
                rows.footer(get("security.folder.noFolders"));
            } else {
                final String[] titles = new String[filters.size() + 1];
                titles[0] = get("security.folder.none");
                int selected = 0;
                for (int i = 0; i < filters.size(); i++) {
                    titles[i + 1] = filters.get(i).name;
                    if (filters.get(i).id == chosen) {
                        selected = i + 1;
                    }
                }
                rows.choice(get("security.folder.chooseHeader"), null, titles, selected, which -> SecretFolder.choose(account, which == 0 ? 0 : filters.get(which - 1).id)).keywords(get("security.folder.keywords"));
                rows.footer(get("security.folder.footer"));
            }

            rows.toggle(SecuritySettings.accountSwitch, get("security.accounts.switchAuth"), get("security.accounts.switchAuthInfo"));
            rows.toggle(SecuritySettings.hideChat, get("security.screenshot.toggle"), get("security.screenshot.toggleInfo")).keywords(get("security.screenshot.keywords"));
            if (SecuritySettings.hideChat.get()) {
                rows.toggle(SecuritySettings.hideChatList, get("security.screenshot.chatList"), null);
            }
            rows.toggle(SecuritySettings.streamer, get("security.streamer.toggle"), get("security.streamer.toggleInfo")).keywords(get("security.streamer.keywords"));
            rows.footer(get("security.screenshot.footer"));
        }
    }

    public static class Passcode extends Guarded {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.security.passcode");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("security.passcode.open"), null, PasscodeActivity::determineOpenFragment).keywords(get("security.passcode.keywords"));
            rows.action(get("security.passcode.lockNow"), get("security.passcode.lockNowInfo"), this::lockNow);
            rows.toggle(SecuritySettings.lockOnLaunch, get("security.passcode.lockOnLaunch"), get("security.passcode.lockOnLaunchInfo"));
            rows.toggle(SecuritySettings.moreAutolock, get("security.passcode.moreAutolock"), get("security.passcode.moreAutolockInfo"));
            rows.footer(get("security.passcode.footer"));
        }

        private void lockNow() {
            if (SharedConfig.passcodeHash.isEmpty()) {
                toast(get("security.passcode.lockNeedsPasscode"));
                return;
            }
            if (getParentActivity() instanceof LaunchActivity) {
                SharedConfig.appLocked = true;
                SharedConfig.saveConfig();
                ((LaunchActivity) getParentActivity()).showPasscodeActivity(false, true, -1, -1, null, null);
                NotificationsController.getInstance(currentAccount).showNotifications();
            }
        }
    }

    public static class Accounts extends Guarded {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.security.accounts");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(SecuritySettings.headerButton, get("security.accounts.headerButton"), get("security.accounts.headerButtonInfo"));
            rows.gap();
            rows.header(get("security.accountSettings.header"));
            rows.action(get("security.accountSettings.copy"), null, this::chooseSource).icon(R.drawable.msg_copy).keywords(get("security.accountSettings.keywords"));
            rows.footer(get("security.accountSettings.footer"));
            rows.header(get("extras.menu.sessionsHeader"));
            rows.toggle(Extras.sessionDetails, get("extras.menu.sessionDetails"), get("extras.menu.sessionDetailsInfo"));
            rows.toggle(Extras.qrLoginAlways, get("extras.menu.qrLoginAlways"), get("extras.menu.qrLoginAlwaysInfo"));
            rows.toggle(Extras.logoutReason, get("extras.menu.logoutReason"), get("extras.menu.logoutReasonInfo"));
            rows.footer(get("extras.menu.sessionsFooter"));
        }

        private void chooseSource() {
            final ArrayList<Integer> accounts = AccountButton.accounts();
            accounts.remove((Integer) currentAccount);
            if (accounts.isEmpty()) {
                toast(get("security.accountSettings.noOtherAccounts"));
                return;
            }
            final String[] names = new String[accounts.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = UserObject.getUserName(UserConfig.getInstance(accounts.get(i)).getCurrentUser());
            }
            showDialog(AlertsCreator.createSingleChoiceDialog(getParentActivity(), names, get("security.accountSettings.copyPickerTitle"), -1, (dialog, which) ->
                AndroidUtilities.runOnUIThread(() -> confirm(get("security.accountSettings.copyConfirmTitle"), get("security.accountSettings.copyConfirmText", "name", names[which]), get("security.accountSettings.copyConfirmAction"), false, () ->
                    toast(plural("security.accountSettings.copied", copy(accounts.get(which), currentAccount)))), 200)));
        }

        private static int copy(int from, int to) {
            org.puregram.PureGram.loadSettings();
            final long source = UserConfig.getInstance(from).getClientUserId();
            final long target = UserConfig.getInstance(to).getClientUserId();
            int count = 0;
            for (Setting<?> setting : Setting.all()) {
                if (setting.perAccount && setting.exported && !setting.key.toLowerCase(java.util.Locale.ROOT).contains("folder") && Setting.setJson(setting, target, setting.jsonFor(source), true)) {
                    count++;
                }
            }
            return count;
        }
    }

    private static String autolockTitle(int seconds) {
        return seconds == 0 ? LocaleController.getString(R.string.AutoLockDisabled) : seconds < 3600 ? plural("security.passcode.autolockMinutes", seconds / 60) : plural("security.passcode.autolockHours", seconds / 3600);
    }

    public static boolean chooseAutolock(BaseFragment fragment, Runnable onChanged) {
        final int current = SharedConfig.autoLockIn;
        final boolean usual = current == 0 || current == 60 || current == 300 || current == 3600 || current == 18000;
        if (!SecuritySettings.moreAutolock.get() && usual || fragment.getParentActivity() == null) {
            return false;
        }
        final String[] titles = new String[AUTOLOCKS.length];
        int selected = -1;
        for (int i = 0; i < titles.length; i++) {
            titles[i] = autolockTitle(AUTOLOCKS[i]);
            if (AUTOLOCKS[i] == current) {
                selected = i;
            }
        }
        fragment.showDialog(AlertsCreator.createSingleChoiceDialog(fragment.getParentActivity(), titles, LocaleController.getString(R.string.AutoLock), selected, (dialog, which) -> {
            SharedConfig.autoLockIn = AUTOLOCKS[which];
            UserConfig.getInstance(fragment.getCurrentAccount()).saveConfig(false);
            onChanged.run();
        }));
        return true;
    }

    public static void buildChat(PureScreen screen, Rows rows, long dialogId) {
        final int account = rows.account;
        final long peer = org.puregram.core.Peers.base(account, dialogId);
        if (peer == 0 || peer == 777000 || SecuritySettings.chatLock.get() && SecuritySettings.allChats.get()) {
            return;
        }
        final boolean locked = ChatLock.isLocked(account, peer);
        rows.header(get("menu.category.security"));
        rows.action(get(locked ? "security.chatLock.unprotectChat" : "security.chatLock.protectChat"), null, () -> ChatLock.setLocked(screen.getParentActivity(), account, peer, !locked)).icon(R.drawable.msg_secret);
        rows.gap();
    }
}
