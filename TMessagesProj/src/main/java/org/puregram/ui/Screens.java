package org.puregram.ui;

import static org.puregram.core.PureStrings.get;

import org.puregram.ghost.GhostScreens;
import org.puregram.spy.SpyScreens;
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
        final String messages = get("menu.category.messages");
        list.add(new Entry(messages, Messages::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.antiDelete"), SpyScreens.Main::new));
        list.add(new Entry(messages + " › " + get("menu.tab.messages.antiDelete") + " › " + get("antiDelete.feedMenu.title"), SpyScreens.Filters::new));
        final String more = get("menu.category.more");
        list.add(new Entry(more, More::new));
        list.add(new Entry(more + " › " + get("menu.tab.more.puregramSettings"), DataScreen::new));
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
            rows.gap();
            SpyScreens.buildBookmarks(this, rows);
        }
    }

    public static class More extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.more");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("menu.tab.more.puregramSettings"), get("menu.tab.more.puregramSettingsInfo"), DataScreen::new).icon(R.drawable.msg_settings);
            rows.link(get("menu.tab.more.about"), get("menu.tab.more.aboutInfo"), AboutScreen::new).icon(R.drawable.msg_info);
        }
    }
}
