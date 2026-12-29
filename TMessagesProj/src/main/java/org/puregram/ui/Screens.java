package org.puregram.ui;

import static org.puregram.core.PureStrings.get;

import org.puregram.gifts.GiftScreens;
import org.puregram.calls.CallScreens;
import org.puregram.camera.CameraScreens;
import org.puregram.camera.MaskStudio;
import org.puregram.export.ExportScreens;
import org.puregram.ghost.GhostScreens;
import org.puregram.icons.IconPackScreens;
import org.puregram.media.MediaScreens;
import org.puregram.look.LookScreens;
import org.puregram.messages.MessagesScreens;
import org.puregram.people.PeopleScreens;
import org.puregram.profile.Spoof;
import org.puregram.proxy.ProxyScreens;
import org.puregram.security.SecurityScreens;
import org.puregram.shell.ShellScreens;
import org.puregram.spy.SpyScreens;
import org.puregram.voice.VoiceScreens;
import org.telegram.messenger.R;

import java.util.ArrayList;

public final class Screens {

    public interface Factory {
        PureScreen create();
    }

    public static final class Entry {
        public final String path;
        public final Factory factory;

        Entry(String path, Factory factory) {
            this.path = path;
            this.factory = factory;
        }
    }

    private Screens() {
    }

    public static ArrayList<Entry> index() {
        final ArrayList<Entry> list = new ArrayList<>();
        final String privacy = get("menu.category.privacy");
        list.add(new Entry(privacy, Privacy::new));
        list.add(new Entry(privacy + " › " + get("ghostMode.menu.activities"), GhostScreens.Activities::new));
        list.add(new Entry(privacy + " › " + get("menu.tab.privacy.ghostExceptions"), GhostScreens.Exceptions::new));
        list.add(new Entry(privacy + " › " + get("ghostMode.schedule.title"), GhostScreens.Schedule::new));
        list.add(new Entry(privacy + " › " + get("menu.tab.privacy.sendDelay"), GhostScreens.Delay::new));
        list.add(new Entry(privacy + " › " + get("menu.tab.privacy.anonymousMode"), CameraScreens.Anonymous::new));
        final String spoofing = privacy + " › " + get("menu.tab.privacy.spoofing");
        list.add(new Entry(spoofing, Spoof.Main::new));
        list.add(new Entry(spoofing + " › " + get("networkSpoof.phone.title"), Spoof.Phone::new));
        list.add(new Entry(spoofing + " › " + get("networkSpoof.profiles.title"), Spoof.Profiles::new));
        final String messages = get("menu.category.messages");
        list.add(new Entry(messages, Messages::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.antiDelete"), SpyScreens.Main::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.antiDelete") + " › " + get("antiDelete.feedMenu.title"), SpyScreens.Filters::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.restrictions"), MessagesScreens.Restrictions::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.sending"), MessagesScreens.Sending::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.translation"), MessagesScreens.Translations::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.menuGestures"), MessagesScreens.MenuAndGestures::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.export"), ExportScreens.Main::new));
        list.add(new Entry(messages + " › " + get("away.title"), PeopleScreens.AwayMain::new));
        list.add(new Entry(messages + " › " + get("people.card.title"), PeopleScreens.Main::new));
        final String appearance = get("menu.category.appearance");
        list.add(new Entry(appearance, LookScreens.Main::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.messages"), LookScreens.Messages::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.messages") + " › " + get("appearance.bubbles.title"), LookScreens.BubblesScreen::new));
        final String chats = appearance + " › " + get("menu.tab.appearance.chatList");
        list.add(new Entry(chats, ShellScreens.Chats::new));
        list.add(new Entry(chats + " › " + get("interface.folderIcons.title"), ShellScreens.FolderIcons::new));
        final String panels = appearance + " › " + get("menu.tab.appearance.panels");
        list.add(new Entry(panels, ShellScreens.Panels::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.panels") + " › " + get("appearance.liquidGlass.title"), LookScreens.GlassScreen::new));
        list.add(new Entry(panels + " › " + get("interface.tabBar.organizerTitle"), ShellScreens.TabsScreen::new));
        list.add(new Entry(panels + " › " + get("interface.menu.inputEditor"), ShellScreens.InputPlace::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.icons"), ShellScreens.Icons::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.icons") + " › " + get("interface.iconPacks.title"), IconPackScreens.Packs::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.themeBackground"), LookScreens.Background::new));
        list.add(new Entry(appearance + " › " + get("menu.tab.appearance.profileSettings"), LookScreens.Profile::new));
        final String media = get("menu.category.media");
        list.add(new Entry(media, Media::new));
        final String voice = media + " › " + get("menu.tab.media.voice");
        list.add(new Entry(voice, VoiceScreens.Main::new));
        list.add(new Entry(voice + " › " + get("voice.custom.title"), VoiceScreens.Custom::new));
        list.add(new Entry(voice + " › " + get("voice.eq.bandsTitle"), VoiceScreens.Bands::new));
        final String camera = media + " › " + get("menu.tab.media.cameraVideoMessages");
        list.add(new Entry(camera, CameraScreens.Main::new));
        list.add(new Entry(camera + " › " + get("cameraMasks.masks.title"), CameraScreens.Library::new));
        list.add(new Entry(camera + " › " + get("cameraMasks.studio.title"), MaskStudio.Home::new));
        list.add(new Entry(media + " › " + get("menu.tab.media.calls"), CallScreens.Main::new));
        list.add(new Entry(media + " › " + get("menu.tab.media.calls") + " › " + get("cameraMasks.virtualCamera.library"), CameraScreens.VirtualLibrary::new));
        list.add(new Entry(media + " › " + get("menu.tab.media.downloads"), MediaScreens.Downloads::new));
        final String security = get("menu.category.security");
        list.add(new Entry(security, SecurityScreens.Main::new));
        list.add(new Entry(security + " › " + get("menu.tab.security.chatProtection"), SecurityScreens.Chats::new));
        list.add(new Entry(security + " › " + get("menu.tab.security.passcode"), SecurityScreens.Passcode::new));
        list.add(new Entry(security + " › " + get("menu.tab.security.accounts"), SecurityScreens.Accounts::new));
        final String more = get("menu.category.more");
        list.add(new Entry(more, More::new));
        list.add(new Entry(more + " › " + get("menu.tab.more.vpn"), ProxyScreens.Main::new));
        list.add(new Entry(more + " › " + get("menu.tab.more.vpn") + " › " + get("vless.servers.title"), ProxyScreens.Servers::new));
        list.add(new Entry(more + " › " + get("menu.tab.more.fakeGifts"), GiftScreens.Main::new));
        list.add(new Entry(more + " › " + get("menu.tab.more.puregramSettings"), DataScreen::new));
        list.add(new Entry(more + " › " + get("menu.tab.more.puregramSettings") + " › " + get("smoothness.menu.title"), org.puregram.smoothness.SmoothnessScreen::new));
        return list;
    }

    public static class Privacy extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.privacy");
        }

        @Override
        public void build(Rows rows) {
            GhostScreens.buildMain(this, rows);
        }
    }

    public static class Messages extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.messages");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("menu.tab.messages.antiDelete"), get("menu.tab.messages.antiDeleteInfo"), SpyScreens.Main::new).icon(R.drawable.msg_delete);
            rows.link(get("menu.tab.messages.restrictions"), get("menu.tab.messages.restrictionsInfo"), MessagesScreens.Restrictions::new).icon(R.drawable.msg_block2);
            rows.link(get("menu.tab.messages.sending"), get("menu.tab.messages.sendingInfo"), MessagesScreens.Sending::new).icon(R.drawable.msg_send);
            rows.link(get("menu.tab.messages.translation"), get("menu.tab.messages.translationInfo"), MessagesScreens.Translations::new).icon(R.drawable.msg_translate);
            rows.link(get("menu.tab.messages.menuGestures"), get("menu.tab.messages.menuGesturesInfo"), MessagesScreens.MenuAndGestures::new).icon(R.drawable.msg_list);
            rows.link(get("menu.tab.messages.export"), get("menu.tab.messages.exportInfo"), ExportScreens.Main::new).icon(R.drawable.msg_download);
            rows.link(get("away.title"), get("away.info"), PeopleScreens.AwayMain::new).icon(R.drawable.msg_recent);
            rows.link(get("people.card.title"), get("people.menu.info"), PeopleScreens.Main::new).icon(R.drawable.msg_contacts);
            rows.gap();
            MessagesScreens.buildChats(this, rows);
            SpyScreens.buildBookmarks(this, rows);
        }
    }

    public static class Media extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.media");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("menu.tab.media.voice"), get("menu.tab.media.voiceInfo"), VoiceScreens.Main::new).icon(R.drawable.msg_voicechat);
            rows.link(get("menu.tab.media.cameraVideoMessages"), get("menu.tab.media.cameraVideoMessagesInfo"), CameraScreens.Main::new).icon(R.drawable.msg_mask);
            rows.link(get("menu.tab.media.calls"), get("menu.tab.media.callsInfo"), CallScreens.Main::new).icon(R.drawable.msg_calls);
            rows.link(get("menu.tab.media.downloads"), get("menu.tab.media.downloadsInfo"), MediaScreens.Downloads::new).icon(R.drawable.msg_download);
        }
    }

    public static class More extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.more");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("menu.tab.more.vpn"), get("menu.tab.more.vpnInfo"), ProxyScreens.Main::new).icon(R.drawable.msg_language);
            rows.link(get("menu.tab.more.fakeGifts"), get("menu.tab.more.fakeGiftsInfo"), GiftScreens.Main::new).icon(R.drawable.menu_gift);
            rows.link(get("menu.tab.more.puregramSettings"), get("menu.tab.more.puregramSettingsInfo"), DataScreen::new).icon(R.drawable.msg_settings);
            rows.link(get("menu.tab.more.about"), get("menu.tab.more.aboutInfo"), AboutScreen::new).icon(R.drawable.msg_info);
        }
    }
}
