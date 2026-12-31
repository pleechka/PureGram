package org.puregram;

import org.puregram.extras.Extras;
import org.puregram.calls.CallSettings;
import org.puregram.calls.Calls;
import org.puregram.badge.Badges;
import org.puregram.camera.CameraSettings;
import org.puregram.gifts.FakeGifts;
import org.puregram.core.PureStrings;
import org.puregram.media.DownloadStatus;
import org.puregram.media.MediaSettings;
import org.puregram.export.ExportSettings;
import org.puregram.export.Exports;
import org.puregram.ghost.GhostPeek;
import org.puregram.ghost.GhostSettings;
import org.puregram.icons.IconPacks;
import org.puregram.look.Look;
import org.puregram.look.LookSettings;
import org.puregram.messages.ChatHooks;
import org.puregram.messages.MessagesSettings;
import org.puregram.people.Away;
import org.puregram.people.People;
import org.puregram.people.PeopleSettings;
import org.puregram.profile.RegDate;
import org.puregram.profile.Spoof;
import org.puregram.proxy.ProxyOptions;
import org.puregram.security.Security;
import org.puregram.security.SecuritySettings;
import org.puregram.shell.SettingsItems;
import org.puregram.shell.Shell;
import org.puregram.shell.ShellSettings;
import org.puregram.smoothness.Recorder;
import org.puregram.spy.FeedScreen;
import org.puregram.spy.SpyClean;
import org.puregram.spy.SpySettings;
import org.puregram.tiktok.TikTok;
import org.puregram.ui.PureCell;
import org.puregram.ui.RootScreen;
import org.puregram.ui.Row;
import org.puregram.ui.Rows;
import org.puregram.usage.Usage;
import org.puregram.voice.AutoTranscription;
import org.puregram.voice.Voice;
import org.puregram.voice.VoiceSettings;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.UItem;

import java.util.ArrayList;

public final class PureGram {

    public static final int MENU_ID = 7100;
    private static final int SETTINGS_ROW = 7100;
    private static final int GHOST_ROW = 7101;
    private static final int FEED_ROW = 7102;

    private PureGram() {
    }

    public static void addSettingsRows(int account, ArrayList<UItem> items) {
        final Rows rows = new Rows(account);
        final Row main = rows.link("PureGram", PureStrings.get("android.settings.info"), RootScreen::new).icon(R.drawable.settings_features, 0xFF8E7BFF, 0xFF5B48E0);
        items.add(PureCell.Factory.of(SETTINGS_ROW, main));
        if (GhostSettings.showInSettings.get()) {
            final Row ghost = rows.toggle(GhostSettings.enabled.get(account), PureStrings.get("ghostMode.menu.group"), null, value -> GhostSettings.setEnabled(account, value)).icon(R.drawable.settings_privacy, 0xFF7C8899, 0xFF56606E);
            items.add(PureCell.Factory.of(GHOST_ROW, ghost));
        }
        if (SpySettings.enabled.get(account) && SpySettings.feedInSettings.get(account)) {
            final Row feed = rows.link(PureStrings.get("antiDelete.feed.title"), null, FeedScreen::new).icon(R.drawable.settings_chat, 0xFFF45255, 0xFFDF3955);
            items.add(PureCell.Factory.of(FEED_ROW, feed));
        }
        items.add(UItem.asShadow(SETTINGS_ROW, null));
        SettingsItems.addShortcuts(account, items);
    }

    public static boolean onSettingsClick(BaseFragment fragment, UItem item, Utilities.Callback<BaseFragment> present) {
        if (!(item.object instanceof Row)) {
            return SettingsItems.onClick(fragment, item);
        }
        final Row row = (Row) item.object;
        if (row.kind == Row.TOGGLE) {
            row.onToggle.run(!row.checked);
        } else if (row.screen != null) {
            present.run(row.screen.create());
        }
        return true;
    }

    public static void loadSettings() {
        GhostSettings.enabled.get();
        SpySettings.enabled.get();
        MessagesSettings.removeAds.get();
        org.puregram.messages.LocalCreator.channels.get(0);
        SecuritySettings.chatLock.get();
        LookSettings.bubbles.get();
        ShellSettings.compactList.get();
        IconPacks.start();
        VoiceSettings.morph.get();
        CallSettings.record.get();
        CameraSettings.masks.get();
        MediaSettings.weakNetwork.get();
        ProxyOptions.enabled.get();
        Spoof.phoneEnabled.get();
        RegDate.show.get();
        PeopleSettings.records.get();
        Extras.linkMenuShare.get();
        TikTok.enabled.get();
        ExportSettings.photos.get();
        Badges.enabled.get();
        org.puregram.badge.Registry.shared.get();
        FakeGifts.enabled.get();
        Recorder.enabled.get();
        Usage.enabled.get();
        org.puregram.tools.Updates.notify.get();
        PureStrings.language.get();
    }

    private static boolean started;

    public static void onAccountStarted(int account) {
        if (!started) {
            started = true;
            ChatHooks.start();
            Security.start();
            Look.start();
            Shell.start();
            Voice.start();
            Calls.start();
            DownloadStatus.start();
            Away.start();
            Exports.clean();
            Badges.start();
            org.puregram.camera.MaskGuard.start();
            org.puregram.tools.CrashReport.start();
            org.puregram.tools.Updates.start();
            FakeGifts.start();
            Usage.start();
            org.puregram.ghost.BlockedAuthors.start();
        }
        GhostPeek.recover(account);
        org.puregram.ghost.BlockedAuthors.onAccountStarted(account);
        SpyClean.start(account);
        People.onAccountStarted(account);
        Security.onAccountStarted(account);
        AutoTranscription.onAccountStarted(account);
        DownloadStatus.onAccountStarted(account);
    }
}
