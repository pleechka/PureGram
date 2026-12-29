package org.puregram.ghost;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.app.TimePickerDialog;

import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.ui.PeerPicker;
import org.puregram.ui.PureScreen;

import org.puregram.ui.Rows;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class GhostScreens {

    private GhostScreens() {
    }

    public static void buildMain(PureScreen screen, Rows rows) {
        final int account = rows.account;
        final boolean enabled = GhostSettings.enabled.get(account);
        rows.header(get("menu.section.privacy.ghostMode"));
        rows.toggle(enabled, get("ghostMode.menu.group"), get("ghostMode.menu.groupInfo"), value -> GhostSettings.setEnabled(account, value)).keywords(get("ghostMode.menu.keywordGhost"));
        rows.toggle(GhostSettings.hideReads, get("ghostMode.menu.hideReadReceipts"), get("ghostMode.menu.hideReadReceiptsInfo")).keywords(get("ghostMode.menu.keywordRead"));
        rows.toggle(GhostSettings.hideStories, get("ghostMode.menu.hideStoryViews"), get("ghostMode.menu.hideStoryViewsInfo")).keywords(get("ghostMode.menu.keywordStories"));
        rows.toggle(GhostSettings.hideOnline, get("ghostMode.menu.hideOnline"), get("ghostMode.menu.hideOnlineInfo")).keywords(get("ghostMode.menu.keywordOnline"));
        rows.toggle(GhostSettings.hideTyping, get("ghostMode.menu.hideTyping"), get("ghostMode.menu.hideTypingInfo")).keywords(get("ghostMode.menu.keywordTyping"));
        if (GhostSettings.hideTyping.get(account)) {
            int shown = 0;
            for (Setting.Bool setting : GhostSettings.activityShown) {
                shown += setting.get(account) ? 1 : 0;
            }
            rows.link(get("ghostMode.menu.activities"), get("ghostMode.menu.activitiesInfo"), Activities::new).value(get("ghostMode.menu.activitiesShown", "shown", shown, "total", GhostSettings.activityShown.length));
        }
        if (enabled && GhostSettings.hideOnline.get(account)) {
            rows.action(get("android.ghostMode.lastSeen"), get("android.ghostMode.lastSeenInfo"), () -> GhostLastSeen.ask(screen)).keywords(get("ghostMode.menu.keywordOnline"));
        }
        rows.gap();

        rows.toggle(GhostSettings.showInSettings, get("ghostMode.menu.showInSettings"), get("ghostMode.menu.showInSettingsInfo"));
        rows.toggle(GhostSettings.readOnAction, get("ghostMode.menu.readOnAction"), get("ghostMode.menu.readOnActionInfo")).enabled(enabled);
        rows.toggle(GhostSettings.alwaysOnline, get("ghostMode.menu.alwaysOnline"), get("ghostMode.menu.alwaysOnlineInfo")).keywords(get("ghostMode.menu.keywordOnline")).enabled(!enabled || !GhostSettings.hideOnline.get(account));
        rows.gap();

        final int exceptions = GhostExceptions.all(account).size();
        rows.link(get("menu.tab.privacy.ghostExceptions"), get("menu.tab.privacy.ghostExceptionsInfo"), Exceptions::new).value(exceptions == 0 ? null : String.valueOf(exceptions));
        rows.link(get("ghostMode.schedule.title"), get("android.ghostMode.scheduleInfo"), Schedule::new).keywords(get("ghostMode.schedule.keywords"));
        rows.link(get("menu.tab.privacy.sendDelay"), get("menu.tab.privacy.sendDelayInfo"), Delay::new).value(GhostSettings.sendDelay.get(account) ? plural("ghostMode.sendDelay.seconds", GhostSettings.sendDelaySeconds.get(account)) : null);
        rows.link(get("menu.tab.privacy.anonymousMode"), get("menu.tab.privacy.anonymousModeInfo"), org.puregram.camera.CameraScreens.Anonymous::new).value(org.puregram.camera.Masks.isAnonymous(account) ? org.puregram.camera.Masks.title(org.puregram.camera.CameraSettings.anonymousMask.get()) : null);
        rows.link(get("menu.tab.privacy.spoofing"), get("menu.tab.privacy.spoofingInfo"), org.puregram.profile.Spoof.Main::new);
        rows.gap();

        rows.action(get("ghostMode.menu.readLocally"), get("ghostMode.menu.readLocallyInfo"), () -> screen.confirm(get("ghostMode.menu.readLocallyConfirmTitle"), get("ghostMode.menu.readLocallyConfirmText"), get("ghostMode.menu.readLocally"), false,
            () -> screen.toast(plural("ghostMode.menu.readLocallyDone", GhostReads.readAllLocally(account))))).icon(R.drawable.msg_markread);
        rows.action(get("ghostMode.menu.readOnServer"), get("ghostMode.menu.readOnServerInfo"), () -> screen.confirm(get("ghostMode.menu.readOnServerConfirmTitle"), get("ghostMode.menu.readOnServerConfirmText"), get("ghostMode.menu.readOnServer"), false,
            () -> GhostReads.readAllOnServer(account, count -> screen.toast(plural("ghostMode.menu.readOnServerDone", count))))).icon(R.drawable.msg_markread);
        rows.gap();

        rows.header(get("menu.section.privacy.traces"));
        rows.toggle(GhostSettings.confirmCalls, get("ghostMode.traces.confirmCalls"), get("ghostMode.traces.confirmCallsInfo"));
        rows.toggle(GhostSettings.warnBeforeStories, get("ghostMode.traces.warnBeforeStories"), get("ghostMode.traces.warnBeforeStoriesInfo"));
        rows.toggle(GhostSettings.hidePhone, get("ghostMode.traces.hidePhone"), get("ghostMode.traces.hidePhoneInfo"));
        rows.gap();
    }

    public static class Activities extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("ghostMode.menu.activities");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("ghostMode.menu.activitiesHeader"));
            for (int i = 0; i < GhostSettings.ACTIVITIES.length; i++) {
                rows.toggle(GhostSettings.activityShown[i], get("ghostMode.activity." + GhostSettings.ACTIVITIES[i]), null);
            }
            rows.footer(get("ghostMode.menu.activitiesFooter"));
        }
    }

    static String summary(GhostExceptions.Item item) {
        if (item.forced) {
            return get("ghostMode.exceptions.summaryForced");
        }
        final ArrayList<String> parts = new ArrayList<>();
        if (item.reads) {
            parts.add(get("ghostMode.exceptions.summaryReads"));
        }
        if (item.stories) {
            parts.add(get("ghostMode.exceptions.summaryStories"));
        }
        if (item.online) {
            parts.add(get("ghostMode.exceptions.summaryOnline"));
        }
        if (item.typing && item.activities == null) {
            parts.add(get("ghostMode.exceptions.summaryTyping"));
        } else if (item.activities != null) {
            parts.add(get("ghostMode.exceptions.summaryOwnStatuses"));
        }
        return parts.isEmpty() ? get("ghostMode.exceptions.summaryNone") : android.text.TextUtils.join(" • ", parts);
    }

    public static class Exceptions extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("ghostMode.exceptions.addTitle");
        }

        @Override
        public void build(Rows rows) {
            final int account = rows.account;
            final Map<Long, GhostExceptions.Item> items = GhostExceptions.all(account);
            rows.header(get("ghostMode.exceptions.chats"));
            rows.action(get("ghostMode.exceptions.add"), get("ghostMode.exceptions.chatsInfo"), () -> pick(account)).icon(R.drawable.msg_contact_add);
            for (Map.Entry<Long, GhostExceptions.Item> entry : items.entrySet()) {
                final long peer = entry.getKey();
                rows.peer(peer, summary(entry.getValue()), () -> presentFragment(new ExceptionScreen(peer)));
            }
            rows.footer(items.isEmpty() ? get("ghostMode.exceptions.empty") : null);

            rows.header(get("ghostMode.exceptions.typesHeader"));
            rows.toggle(GhostSettings.exceptChannels, get("ghostMode.exceptions.allChannels"), null);
            rows.toggle(GhostSettings.exceptGroups, get("ghostMode.exceptions.allGroups"), null);
            rows.footer(get("ghostMode.exceptions.typesFooter"));

            rows.header(get("ghostMode.exceptions.foldersInfo"));
            addFolders(rows, GhostSettings.exceptFolders);
            rows.footer(Peers.folders(account).isEmpty() ? get("ghostMode.exceptions.foldersEmpty") : get("ghostMode.exceptions.foldersFooter"));
        }

        private void pick(int account) {
            final Set<Long> selected = new HashSet<>();
            for (Map.Entry<Long, GhostExceptions.Item> entry : GhostExceptions.all(account).entrySet()) {
                if (!entry.getValue().forced) {
                    selected.add(entry.getKey());
                }
            }
            PeerPicker.open(this, get("ghostMode.exceptions.addTitle"), selected, peers -> {
                for (Long peer : selected) {
                    if (!peers.contains(peer)) {
                        GhostExceptions.put(account, peer, null);
                    }
                }
                for (Long peer : peers) {
                    if (!selected.contains(peer)) {
                        GhostExceptions.put(account, peer, new GhostExceptions.Item());
                    }
                }
            });
        }
    }

    public static void addFolders(Rows rows, Setting.LongSet setting) {
        for (MessagesController.DialogFilter folder : Peers.folders(rows.account)) {
            rows.toggle(setting.contains(rows.account, folder.id), folder.name, null, value -> setting.put(rows.account, folder.id, value));
        }
    }

    public static class ExceptionScreen extends PureScreen {
        private final long peer;

        public ExceptionScreen(long peer) {
            this.peer = peer;
        }

        @Override
        public CharSequence getTitle() {
            return Peers.name(currentAccount, peer);
        }

        private void change(Utilities.Callback<GhostExceptions.Item> edit) {
            final GhostExceptions.Item item = GhostExceptions.edit(currentAccount, peer);
            edit.run(item);
            GhostExceptions.put(currentAccount, peer, item);
        }

        @Override
        public void build(Rows rows) {
            final GhostExceptions.Item item = GhostExceptions.edit(rows.account, peer);
            if (item.forced) {
                rows.action(get("ghostMode.exception.restore"), get("ghostMode.exception.forcedInfo"), () -> GhostExceptions.put(currentAccount, peer, new GhostExceptions.Item()));
                rows.gap();
            } else {
                rows.header(get("ghostMode.exception.info"));
                rows.toggle(item.reads, get("ghostMode.exception.readMessages"), null, value -> change(it -> it.reads = value));
                rows.toggle(item.stories, get("ghostMode.exception.readStories"), null, value -> change(it -> it.stories = value));
                rows.toggle(item.online, get("ghostMode.exception.showOnline"), get("ghostMode.exception.showOnlineInfo"), value -> change(it -> it.online = value));
                rows.toggle(item.typing, get("ghostMode.exception.showTyping"), null, value -> change(it -> it.typing = value));
                rows.footer(get("ghostMode.exception.footer"));
            }
            final boolean typingHidden = item.forced || !item.typing;
            if (typingHidden) {
                rows.header(get("ghostMode.exception.statuses"));
                rows.toggle(item.activities != null, get("ghostMode.exception.ownList"), get("ghostMode.exception.ownListInfo"), value -> change(it -> it.activities = value ? new HashSet<>() : null));
                if (item.activities != null) {
                    for (String activity : GhostSettings.ACTIVITIES) {
                        rows.toggle(item.activities.contains(activity), get("ghostMode.activity." + activity), null, value -> change(it -> {
                            if (value) {
                                it.activities.add(activity);
                            } else {
                                it.activities.remove(activity);
                            }
                        }));
                    }
                }
                rows.gap();
            }
            if (item.forced || !item.reads) {
                final String[] options = {get("ghostMode.exception.readOnActionGlobal"), get("ghostMode.exception.readOnActionOn"), get("ghostMode.exception.readOnActionOff")};
                rows.choice(get("ghostMode.exception.readOnAction"), null, options, item.readOnAction == null ? 0 : item.readOnAction ? 1 : 2, value -> change(it -> it.readOnAction = value == 0 ? null : value == 1));
                rows.gap();
            }
            rows.action(get("ghostMode.exception.remove"), null, () -> confirm(get("ghostMode.exception.removeConfirmTitle"), get("ghostMode.exception.removeConfirmText"), get("ghostMode.exceptions.remove"), true, () -> {
                GhostExceptions.put(currentAccount, peer, null);
                finishFragment();
            })).red();
        }
    }

    public static class Schedule extends PureScreen {
        private static final String[] DAYS = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};

        @Override
        public CharSequence getTitle() {
            return get("ghostMode.schedule.title");
        }

        private static String time(int minutes) {
            return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
        }

        private void pick(Setting.Int setting) {
            final int now = setting.get(currentAccount);
            showDialog(new TimePickerDialog(getParentActivity(), (view, hour, minute) -> setting.set(currentAccount, hour * 60 + minute), now / 60, now % 60, true));
        }

        @Override
        public void build(Rows rows) {
            final int account = rows.account;
            rows.header(get("ghostMode.schedule.timeHeader"));
            rows.toggle(GhostSettings.scheduleByTime, get("ghostMode.schedule.byTime"), null);
            if (GhostSettings.scheduleByTime.get(account)) {
                rows.action(get("ghostMode.schedule.from"), null, () -> pick(GhostSettings.scheduleFrom)).value(time(GhostSettings.scheduleFrom.get(account)));
                rows.action(get("ghostMode.schedule.to"), null, () -> pick(GhostSettings.scheduleTo)).value(time(GhostSettings.scheduleTo.get(account)));
            }
            rows.footer(get("ghostMode.schedule.timeFooter"));
            if (GhostSettings.scheduleByTime.get(account)) {
                rows.header(get("ghostMode.schedule.days"));
                final int days = GhostSettings.scheduleDays.get(account);
                for (int i = 0; i < 7; i++) {
                    final int bit = 1 << i;
                    rows.check((days & bit) != 0, get("ghostMode.schedule." + DAYS[i]), null, () -> GhostSettings.scheduleDays.set(account, GhostSettings.scheduleDays.get(account) ^ bit));
                }
                rows.gap();
            }
            rows.header(get("ghostMode.schedule.chatsHeader"));
            PeerPicker.addRows(this, rows, GhostSettings.alwaysChats, get("ghostMode.schedule.chatsHeader"), get("ghostMode.schedule.chooseChats"));
            rows.footer(get("ghostMode.schedule.chatsFooter"));
        }
    }

    public static class Delay extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.privacy.sendDelay");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(GhostSettings.sendDelay, get("ghostMode.sendDelay.toggle"), get("ghostMode.sendDelay.toggleInfo"));
            rows.gap();
            if (GhostSettings.sendDelay.get(rows.account)) {
                rows.slider(GhostSettings.sendDelaySeconds, get("ghostMode.sendDelay.delay"), SendDelay.MIN, SendDelay.MAX, 1, value -> plural("ghostMode.sendDelay.seconds", value));
                rows.gap();
            }
        }
    }

    public static void buildChat(PureScreen screen, Rows rows, long dialogId) {
        final int account = rows.account;
        final long peer = Peers.base(account, dialogId);
        rows.header(get("ghostMode.menu.group"));
        final boolean always = GhostSettings.alwaysChats.contains(account, peer);
        rows.toggle(always, get("ghostMode.profile.addAlways"), get("android.ghostMode.alwaysInfo"), value -> GhostSettings.alwaysChats.put(account, peer, value));
        if (!always) {
            final GhostExceptions.Item item = GhostExceptions.find(account, peer);
            if (item != null) {
                rows.link(get("ghostMode.profile.editException"), summary(item), () -> new ExceptionScreen(peer));
            } else if (Ghost.excludedByKind(account, peer)) {
                rows.action(get("ghostMode.profile.removeException"), null, () -> {
                    final GhostExceptions.Item forced = new GhostExceptions.Item();
                    forced.forced = true;
                    GhostExceptions.put(account, peer, forced);
                    screen.toast(get("ghostMode.profile.forced"));
                });
            } else {
                rows.action(get("ghostMode.profile.addException"), null, () -> {
                    GhostExceptions.put(account, peer, new GhostExceptions.Item());
                    screen.toast(get("ghostMode.profile.added"));
                });
            }
        }
        if (Ghost.hides(account, Ghost.READS, dialogId) || GhostReads.hasKept(account, dialogId)) {
            rows.action(get("ghostMode.menu.readOnServer"), get("android.ghostMode.readChatInfo"), () -> GhostReads.readChat(account, dialogId, success -> screen.toast(get(success ? "ghostMode.action.readDone" : "ghostMode.action.failed"))));
        }
        final org.telegram.tgnet.TLRPC.User user = peer > 0 ? Peers.user(account, peer) : null;
        if (user != null && !user.bot && !user.self && !user.deleted && !user.support) {
            rows.action(get("ghostMode.profile.peek"), get("android.ghostMode.peekInfo"), () -> GhostPeek.peek(account, user, screen::toast));
        }
        rows.gap();
    }
}
