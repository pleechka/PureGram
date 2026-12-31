package org.puregram.tools;

import android.app.Dialog;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import org.puregram.PureGram;
import org.puregram.badge.Registry;
import org.puregram.camera.CameraSettings;
import org.puregram.camera.Mask;
import org.puregram.camera.MaskCheck;
import org.puregram.camera.Masks;
import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.puregram.ghost.GhostCheck;
import org.puregram.gifts.GiftScreens;
import org.puregram.look.LookSettings;
import org.puregram.people.Away;
import org.puregram.people.PeopleScreens;
import org.puregram.shell.ShellScreens;
import org.puregram.spy.FeedScreen;
import org.puregram.spy.SpyScreens;
import org.puregram.spy.SpySettings;
import org.puregram.ui.AboutScreen;
import org.puregram.ui.ChatScreen;
import org.puregram.ui.PureScreen;
import org.puregram.ui.RootScreen;
import org.puregram.ui.Screens;
import org.puregram.usage.Usage;
import org.puregram.voice.VoicePreview;
import org.puregram.voice.VoiceScreens;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_update;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.DialogCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.glass.GlassTabView;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.Callable;

/** Walks through the screens with an invented account. Only adb can ask for it, and only signed out and offline. */
public final class SelfCheck {

    private static final String TAG = "PureCheck";
    private static final String KEY = "puregram_check";
    private static final String SEEN = "puregram_check_seen";
    private static final String PART = "puregram_check_part";
    private static final int PARTS = 3;
    private static final long ME = 5000000001L;
    private static final long FRIEND = 5000000002L;
    private static final long BOT = 5000000003L;
    private static final long GROUP = 5000000010L;
    private static final long CHANNEL = 5000000011L;
    private static final String[] KEPT = {"security.", "vless.", "usage.", "networkSpoof.", "smoothness.", "antiDelete.exclude", "ghostMode.warn", "appearance.chatTopBar.", "interface.chatList.hidePreview", "interface.tabBar.hide"};

    private static boolean started;

    private interface Action {
        void run() throws Exception;
    }

    private static final class Step {
        final String name;
        final long wait;
        final Action action;

        Step(String name, long wait, Action action) {
            this.name = name;
            this.wait = wait;
            this.action = action;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private LaunchActivity activity;
    private final int mode;
    private int lastId = 100;
    private int asked;
    private boolean touched;
    private long deadline;
    private final int now = ConnectionsManager.getInstance(0).getCurrentTime();
    private String current = "start";

    private SelfCheck(LaunchActivity activity, int mode) {
        this.activity = activity;
        this.mode = mode;
    }

    public static void start(LaunchActivity activity) {
        final int mode;
        try {
            mode = Settings.Global.getInt(activity.getContentResolver(), KEY, 0);
        } catch (Exception e) {
            return;
        }
        if (mode == 0 || started || SharedConfig.passcodeHash.length() > 0 || ApplicationLoader.isNetworkOnline()) {
            return;
        }
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            if (UserConfig.getInstance(i).isClientActivated()) {
                return;
            }
        }
        started = true;
        final SelfCheck check = new SelfCheck(activity, mode);
        check.handler.postDelayed(check::guard, 5000);
    }

    private void guard() {
        handler.post(this::begin);
        while (true) {
            try {
                Looper.loop();
            } catch (Throwable e) {
                Log.e(TAG, "FAIL " + current, e);
            }
        }
    }

    private void begin() {
        BuildVars.LOGS_ENABLED = true;
        if (mode == 2) {
            PureGram.loadSettings();
            for (Setting<?> setting : Setting.all()) {
                boolean kept = !(setting instanceof Setting.Bool);
                for (String prefix : KEPT) {
                    kept |= setting.key.startsWith(prefix);
                }
                if (!kept) {
                    current = "setting " + setting.key;
                    try {
                        ((Setting.Bool) setting).setFor(ME, true);
                    } catch (Throwable e) {
                        Log.e(TAG, "FAIL " + current, e);
                    }
                }
            }
            PureStrings.language.set("ru");
            LookSettings.bubbleStyle.set("glass");
            LookSettings.bubblePadding.set(18);
            LookSettings.tripleTap.set("local");
            step("settings are on", 3000, () -> {
            });
            step("settings are on", 50, () -> Log.i(TAG, "DONE"));
        } else {
            add();
        }
        next();
    }

    private String server() {
        return Settings.Global.getString(activity.getContentResolver(), "puregram_server");
    }

    private int seen() {
        return Settings.Global.getInt(activity.getContentResolver(), SEEN, 0);
    }

    private void ask(String what) {
        Log.i(TAG, "ASK " + ++asked + " " + what);
        deadline = SystemClock.elapsedRealtime() + 15000;
    }

    private LaunchActivity window() {
        final LaunchActivity now = LaunchActivity.instance;
        if (now != null && now != activity) {
            Log.i(TAG, "SKIP the window was made anew before " + current);
            activity = now;
        }
        return activity;
    }

    private void next() {
        if (asked > seen() && SystemClock.elapsedRealtime() < deadline) {
            handler.postDelayed(this::next, 100);
            return;
        }
        final Step step = steps.poll();
        if (step == null) {
            return;
        }
        current = step.name;
        handler.postDelayed(this::next, step.wait);
        try {
            step.action.run();
        } catch (Throwable e) {
            Log.e(TAG, "FAIL " + current, e);
        }
    }

    private void step(String name, long wait, Action action) {
        steps.add(new Step(name, wait, action));
    }

    private void shot(String name) {
        step(name, 800, () -> {
        });
        step(name, 50, () -> ask("SHOT " + name));
    }

    private void open(String name, Callable<BaseFragment> factory, Runnable inside) {
        step(name, 1200, () -> window().presentFragment(factory.call(), false, true));
        shot(name);
        if (inside != null) {
            inside.run();
        }
        step(name + " close", 400, () -> {
            final BaseFragment fragment = LaunchActivity.getLastFragment();
            if (fragment != null && !(fragment instanceof MainTabsActivity)) {
                fragment.finishFragment(false);
            }
        });
    }

    private void touch(String name, String how, Callable<View> target) {
        step(name, 50, () -> {
            touched = false;
            final View view = target.call();
            if (view == null || view.getWidth() == 0) {
                Log.i(TAG, "SKIP " + name);
                return;
            }
            final int[] place = new int[2];
            view.getLocationOnScreen(place);
            int x = place[0] + view.getWidth() / 2;
            if (view instanceof ChatMessageCell) {
                x = place[0] + (((ChatMessageCell) view).getBackgroundDrawableLeft() + ((ChatMessageCell) view).getBackgroundDrawableRight()) / 2;
            }
            if (name.equals("sent")) {
                x = Math.min(place[0] + view.getWidth(), AndroidUtilities.displaySize.x) - AndroidUtilities.dp(28);
            }
            touched = true;
            ask(how + " " + x + " " + (place[1] + (name.equals("feed reply") ? AndroidUtilities.dp(24) : view.getHeight() / 2)));
        });
        shot(name);
    }

    private void back() {
        step("back", 50, () -> {
            if (touched) {
                ask("BACK");
            }
        });
        step("back", 700, () -> {
        });
    }

    private static <T> ArrayList<T> all(View view, Class<T> type, ArrayList<T> found) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return found;
        }
        if (type.isInstance(view)) {
            found.add(type.cast(view));
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                all(((ViewGroup) view).getChildAt(i), type, found);
            }
        }
        return found;
    }

    private static <T> ArrayList<T> all(Class<T> type) {
        final BaseFragment fragment = LaunchActivity.getLastFragment();
        return all(fragment == null ? null : fragment.getFragmentView(), type, new ArrayList<>());
    }

    private static View described(String text) {
        for (View view : all(View.class)) {
            if (text.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) {
                return view;
            }
        }
        return null;
    }

    private static View message(int index) {
        final ArrayList<View> shown = new ArrayList<>();
        for (ChatMessageCell cell : all(ChatMessageCell.class)) {
            final int[] place = new int[2];
            cell.getLocationOnScreen(place);
            final int center = place[1] + cell.getHeight() / 2;
            final int height = cell.getRootView().getHeight();
            if (cell.getMessageObject() != null && cell.getMessageObject().type == MessageObject.TYPE_TEXT && !cell.getMessageObject().isReply() && !String.valueOf(cell.getMessageObject().messageText).contains("http") && center > height / 7 && center < height - AndroidUtilities.dp(70)) {
                shown.add(cell);
            }
        }
        return index < shown.size() ? shown.get(index) : null;
    }

    private static void scrollToEnd() {
        for (RecyclerListView list : all(RecyclerListView.class)) {
            if (list.getAdapter() != null && list.getAdapter().getItemCount() > 0) {
                list.scrollToPosition(list.getAdapter().getItemCount() - 1);
            }
        }
    }

    private static View menuButton() {
        final BaseFragment fragment = LaunchActivity.getLastFragment();
        final ArrayList<ActionBarMenuItem> items = all(fragment == null ? null : fragment.getSimpleActionBar() != null ? fragment.getSimpleActionBar() : fragment.getActionBar(), ActionBarMenuItem.class, new ArrayList<>());
        return items.isEmpty() ? null : items.get(items.size() - 1);
    }

    private static void tab(int index) {
        final ArrayList<GlassTabView> tabs = all(GlassTabView.class);
        if (index < tabs.size()) {
            tabs.get(index).performClick();
        } else {
            Log.i(TAG, "SKIP tab " + index);
        }
    }

    private static ChatActivity chat() {
        return (ChatActivity) LaunchActivity.getLastFragment();
    }

    private void add() {
        step("account", 4000, this::invent);
        if (server() != null) {
            step("badges", 8000, () -> {
                Usage.use(server());
                Registry.again();
            });
            step("badges", 50, () -> {
                if (!Registry.contains(FRIEND)) {
                    Log.e(TAG, "FAIL badge list");
                }
            });
        }
        step("chats", 3000, () -> window().presentFragment(new MainTabsActivity(), true, true));
        shot("chats");
        if (server() != null) {
            addUpdate();
        }
        final int part = Settings.Global.getInt(activity.getContentResolver(), PART, 0);
        if (part == 0) {
            step("changes", 2000, this::change);
            addChats();
        } else if (part > PARTS) {
            addMasks();
        } else {
            addScreens(part);
        }
        if (server() != null) {
            step("own badge is off", 6000, () -> Registry.shared.set(false));
        }
        step("end", 1000, () -> Log.i(TAG, "DONE"));
    }

    private void addChats() {
        touch("chat list menu", "HOLD", () -> all(DialogCell.class).get(0));
        back();
        for (int i = 1; i < 4; i++) {
            final int index = i;
            step("tab " + index, 2000, () -> tab(index));
            shot("tab " + index);
            step("tab end " + index, 1000, SelfCheck::scrollToEnd);
            shot("tab end " + index);
        }
        step("first tab", 1500, () -> tab(0));
        step("first tab", 1500, () -> {
            if (all(DialogCell.class).isEmpty()) {
                tab(1);
            }
        });
        step("away", 1500, Away::pretend);
        touch("away and a chat", "TAP", () -> all(DialogCell.class).get(0));
        step("away", 50, () -> {
            if (!touched || !Away.isShown() || LaunchActivity.getLastFragment() instanceof MainTabsActivity) {
                Log.e(TAG, "FAIL away notice: tapped " + touched + ", shown " + Away.isShown());
            }
            if (!Away.isKeptWhenLeft()) {
                Log.e(TAG, "FAIL away is lost");
            }
            if (!(LaunchActivity.getLastFragment() instanceof MainTabsActivity)) {
                LaunchActivity.getLastFragment().finishFragment(false);
            }
        });
        step("away", 1200, () -> {
        });

        open("private chat", () -> ChatActivity.of(FRIEND), () -> {
            for (int i = 0; i < 5; i++) {
                final int index = i;
                touch("message menu " + index, "TAP", () -> message(index));
                back();
            }
            touch("chat menu", "TAP", SelfCheck::menuButton);
            back();
            touch("attach", "TAP", () -> chat().getChatActivityEnterView().getAttachButton());
            shot("attach later");
            back();
            step("typing", 1500, () -> chat().getChatActivityEnterView().setFieldText("Hello, **this** is a check"));
            shot("typing");
            touch("sent", "TAP", () -> chat().getChatActivityEnterView().getSendButton());
            shot("sent later");
            back();
        });
        open("group", () -> ChatActivity.of(-GROUP), () -> {
            step("reactions", 50, () -> hearts(1));
            touch("reaction button", "TAP", () -> described(LocaleController.getString(R.string.AccDescrReactionMentionDown)));
            shot("reaction button later");
            step("reactions", 1500, () -> {
            });
            step("reactions", 50, () -> hearts(0));
            touch("group message menu", "TAP", () -> message(0));
            back();
            touch("group menu", "TAP", SelfCheck::menuButton);
            back();
        });
        open("channel", () -> ChatActivity.of(-CHANNEL), () -> {
            touch("channel selection", "HOLD", () -> message(0));
            back();
        });
        open("bot", () -> ChatActivity.of(BOT), null);
        open("saved messages", () -> ChatActivity.of(ME), null);
        open("friend profile", () -> profile(FRIEND, false), () -> {
            touch("friend profile menu", "TAP", SelfCheck::menuButton);
            back();
        });
        open("group profile", () -> profile(-GROUP, false), null);
        open("channel profile", () -> profile(-CHANNEL, false), null);
        open("own profile", () -> profile(ME, true), null);

        open("feed", FeedScreen::new, () -> {
            touch("feed reply", "TAP", () -> {
                for (ChatMessageCell cell : all(ChatMessageCell.class)) {
                    if (cell.getMessageObject().isReply()) {
                        return cell;
                    }
                }
                return null;
            });
            step("feed reply", 500, () -> {
                if (!SpySettings.enabled.get(0)) {
                    return;
                }
                final BaseFragment fragment = LaunchActivity.getLastFragment();
                expect("a reply in the feed opens its chat", fragment instanceof ChatActivity);
                if (fragment instanceof ChatActivity) {
                    fragment.finishFragment(false);
                }
            });
        });
        open("in chat", () -> new ChatScreen(FRIEND), null);
        open("chat tools", () -> new ChatTools.Screen(-GROUP), null);
        open("statistics", () -> new StatisticsScreen(FRIEND), null);
        open("duplicates", () -> new DuplicatesScreen(FRIEND), null);
        open("card", () -> new PeopleScreens.Card(FRIEND, FRIEND), null);
        open("bookmarks", () -> new SpyScreens.AllBookmarks(FRIEND), null);
        open("deleted", () -> new SpyScreens.ChatHistory(FRIEND, false), null);
        open("folder symbols", () -> new ShellScreens.FolderSymbols(0), null);
    }

    private void addMasks() {
        step("masks on", 500, () -> CameraSettings.masks.set(true));
        open("round chat", () -> ChatActivity.of(FRIEND), () -> {
            for (int i = 1; i < 4; i++) {
                final String name = "round " + i;
                final boolean face = i < 3;
                step(name, 6000, () -> {
                    MaskCheck.invent(face);
                    chat().getChatActivityEnterView().pureRecordRound(0);
                });
                shot(name);
                if (i == 1) {
                    touch("mask button", "TAP", () -> described(PureStrings.get("cameraMasks.masks.title")));
                    for (String id : new String[]{"pixelate", "backgroundBlur", "emojiGhost", "emojiRobot", "autoBlur", "emojiRobot"}) {
                        step("mask row", 400, () -> {
                            final View chip = described(Masks.title("builtin:" + id));
                            if (chip != null) {
                                chip.requestRectangleOnScreen(new Rect(0, 0, chip.getWidth(), chip.getHeight()), true);
                            }
                        });
                        touch("mask chip " + id, "TAP", () -> described(Masks.title("builtin:" + id)));
                        step("mask chip " + id, 1500, () -> {
                            if (!CameraSettings.selection.get().equals("builtin:" + id)) {
                                Log.i(TAG, "SKIP mask chip " + id + " is not chosen: " + CameraSettings.selection.get());
                            }
                        });
                        shot("mask chip later " + id);
                    }
                }
                for (String id : Mask.BUILT_IN.subList(0, i == 1 ? 0 : i == 2 ? Mask.BUILT_IN.size() : 4)) {
                    step(name + " " + id, 1000, () -> {
                        Log.i(TAG, "NAME " + name + " " + id);
                        Masks.select(0, "builtin:" + id);
                    });
                    shot(name + " " + id);
                }
                step(name + " end", 2500, () -> chat().getChatActivityEnterView().pureRecordRound(2));
                shot(name + " end");
            }
        });
        final boolean[] ready = new boolean[1];
        step("masks", 1000, () -> MaskCheck.start(TAG, () -> ready[0] = true));
        for (int i = 0; i < 200; i++) {
            step("masks", 1000, () -> {
                Log.i(TAG, "WAIT");
                while (ready[0] && !steps.isEmpty() && steps.peek().name.equals("masks")) {
                    steps.poll();
                }
            });
        }
        step("masks end", 50, () -> {
            if (!ready[0]) {
                Log.e(TAG, "FAIL masks are not ready");
            }
        });
    }

    private void addScreens(int part) {
        if (part == 1) {
            final boolean[] ready = new boolean[1];
            step("ghost", 15000, () -> GhostCheck.start(TAG, () -> ready[0] = true));
            step("ghost", 50, () -> {
                if (!ready[0]) {
                    Log.e(TAG, "FAIL ghost is not ready");
                }
            });
            open("puregram", RootScreen::new, () -> {
                step("search", 1500, () -> {
                    final ActionBarMenuItem search = (ActionBarMenuItem) menuButton();
                    search.openSearch(false);
                    search.getSearchField().setText("e");
                });
                shot("search");
            });
            open("about", AboutScreen::new, () -> {
                step("no updates offline", 2500, () -> Updates.ask(LaunchActivity.getLastFragment()));
                shot("no updates offline");
            });
            open("voice", VoiceScreens.Main::new, () -> {
                step("voice", 1500, () -> all(VoicePreview.class).get(0).press(true));
                step("voice", 16000, () -> all(VoicePreview.class).get(0).press(true));
                step("voice again", 2500, () -> {
                    if (VoicePreview.played() != 1) {
                        Log.e(TAG, "FAIL voice preview: played " + VoicePreview.played());
                    }
                    Log.i(TAG, VoicePreview.isSpoken() ? "NAME the voice speaks" : "SKIP no speech on this phone");
                    all(VoicePreview.class).get(0).press(false);
                });
                step("voice again", 50, () -> {
                    if (VoicePreview.played() != 2) {
                        Log.e(TAG, "FAIL voice preview again: played " + VoicePreview.played());
                    }
                });
            });
            open("gifts", GiftScreens.Mine::new, null);
            open("gift catalog", GiftScreens.Catalog::new, null);
        }
        final ArrayList<Screens.Entry> index = Screens.index();
        for (int i = index.size() * (part - 1) / PARTS; i < index.size() * part / PARTS; i++) {
            final Screens.Entry entry = index.get(i);
            final PureScreen[] shown = new PureScreen[1];
            final String name = "screen " + i;
            open(name, () -> {
                shown[0] = entry.factory.create();
                Log.i(TAG, "NAME " + name + " " + shown[0].getClass().getName());
                return shown[0];
            }, () -> {
                final boolean[] longer = new boolean[1];
                step(name + " end", 500, () -> {
                    longer[0] = shown[0] != null && shown[0].listView != null && shown[0].listView.canScrollVertically(1);
                    if (longer[0]) {
                        scrollToEnd();
                    }
                });
                step(name + " end", 50, () -> {
                    if (longer[0]) {
                        ask("SHOT " + name + " end");
                    }
                });
            });
        }
    }

    private static void expect(String what, boolean right) {
        Log.println(right ? Log.INFO : Log.ERROR, TAG, (right ? "NAME " : "FAIL ") + what);
    }

    private static AlertDialog update() {
        final Dialog dialog = LaunchActivity.getLastFragment().getVisibleDialog();
        return dialog instanceof AlertDialog && dialog.isShowing() ? (AlertDialog) dialog : null;
    }

    private void addUpdate() {
        step("update", 6000, () -> {
            for (String url : new String[]{"http://t.me/a", "https://t.me.example.org/a", "https://t.me@example.org/a", "https://t.me:444/a", "https://example.org/t.me", "tg://resolve?domain=a", "https://github.com\\@example.org/a", ""}) {
                expect("no update from " + url, Updates.host(url) == null);
            }
            expect("updates from both places", "t.me".equals(Updates.host("https://t.me/a")) && "github.com".equals(Updates.host("https://github.com/a/b")));
            Updates.pretend(server());
        });
        shot("update");
        touch("update later", "TAP", () -> update() == null ? null : update().getButton(Dialog.BUTTON_NEGATIVE));
        step("update", 6000, () -> {
            expect("the update was offered", touched && update() == null);
            Updates.again();
        });
        step("update", 3000, () -> {
            expect("the update waits for a day", update() == null);
            Updates.ask(LaunchActivity.getLastFragment());
        });
        step("update", 500, () -> {
            expect("the update is shown when asked for", update() != null);
            if (update() != null) {
                update().dismiss();
            }
        });
    }

    private void hearts(int expected) {
        final int found = MessagesController.getInstance(0).dialogs_dict.get(-GROUP).unread_reactions_count;
        Log.println(found == expected ? Log.INFO : Log.ERROR, TAG, (found == expected ? "NAME" : "FAIL") + " new reactions " + found + " of " + expected);
    }

    private void change() {
        final int last = lastId;
        final TLRPC.Message message = text(new ArrayList<>(), FRIEND, false, "This one is changed");
        lastId = last;
        message.id = last - 1;
        message.date = now - 100000 + message.id * 60;
        message.edit_date = now;
        message.flags |= 32768;
        final TL_update.TL_updateEditMessage edit = new TL_update.TL_updateEditMessage();
        edit.message = message;
        final TL_update.TL_updateDeleteMessages delete = new TL_update.TL_updateDeleteMessages();
        delete.messages.add(last - 3);
        for (TLRPC.Update update : new TLRPC.Update[]{edit, delete}) {
            final TLRPC.TL_updateShort updates = new TLRPC.TL_updateShort();
            updates.update = update;
            updates.date = now;
            Utilities.stageQueue.postRunnable(() -> MessagesController.getInstance(0).processUpdates(updates, false));
        }
    }

    private static BaseFragment profile(long peer, boolean own) {
        final Bundle args = new Bundle();
        args.putLong(peer > 0 ? "user_id" : "chat_id", Math.abs(peer));
        args.putBoolean("my_profile", own);
        return new ProfileActivity(args);
    }

    private void invent() {
        final MessagesController controller = MessagesController.getInstance(0);
        final MessagesStorage storage = MessagesStorage.getInstance(0);
        final ArrayList<TLRPC.User> users = new ArrayList<>();
        final TLRPC.User me = user(ME, "Check");
        me.self = true;
        users.add(me);
        final TLRPC.User friend = user(FRIEND, "Friend");
        friend.contact = friend.mutual_contact = true;
        friend.username = "friend_check";
        friend.flags |= 8;
        users.add(friend);
        final TLRPC.User bot = user(BOT, "Helper");
        bot.phone = friend.phone = null;
        bot.flags &= ~16;
        friend.flags &= ~16;
        bot.bot = true;
        users.add(bot);
        final ArrayList<TLRPC.Chat> chats = new ArrayList<>();
        final TLRPC.Chat group = channel(GROUP, "Group");
        group.megagroup = group.creator = true;
        group.participants_count = 3;
        chats.add(group);
        final TLRPC.Chat channel = channel(CHANNEL, "Channel");
        channel.broadcast = true;
        chats.add(channel);

        UserConfig.getInstance(0).setCurrentUser(me);
        storage.putUsersAndChats(users, chats, true, true);
        controller.putUsers(users, false);
        if (server() == null) {
            Registry.assume(FRIEND);
        }
        controller.putChats(chats, false);
        controller.putDialogsEndReachedAfterRegistration();

        final ArrayList<TLRPC.Message> messages = new ArrayList<>();
        for (long peer : new long[]{ME, BOT, -CHANNEL, -GROUP, FRIEND}) {
            fill(messages, peer);
        }
        storage.putMessages(messages, true, true, false, 0, 0, 0);
        storage.getStorageQueue().postRunnable(() -> {
            try {
                for (String sql : new String[]{
                    "DELETE FROM messages_holes",
                    "INSERT INTO messages_holes SELECT did, 1, 1 FROM dialogs",
                    "UPDATE dialogs SET unread_reactions = 2 WHERE did = " + -GROUP,
                    "REPLACE INTO reaction_mentions SELECT MIN(mid), 1, uid FROM messages_v2 WHERE uid = " + -GROUP,
                    "UPDATE dialogs SET inbox_max = last_mid, outbox_max = last_mid, unread_count = 0",
                    "UPDATE dialogs SET inbox_max = last_mid - 6, unread_count = (SELECT COUNT(*) FROM messages_v2 WHERE uid = did AND out = 0 AND mid > last_mid - 6) WHERE did = " + BOT,
                    "UPDATE messages_v2 SET read_state = 2 WHERE out = 0 AND mid > (SELECT inbox_max FROM dialogs WHERE did = uid)"
                }) {
                    storage.getDatabase().executeFast(sql).stepThis().dispose();
                }
            } catch (Exception e) {
                Log.e(TAG, "FAIL holes", e);
            }
        });
        controller.loadDialogs(0, 0, 100, true);
    }

    private static TLRPC.User user(long id, String name) {
        final TLRPC.User user = new TLRPC.TL_user();
        user.id = id;
        user.access_hash = id;
        user.first_name = name;
        user.phone = "10000000000";
        user.photo = new TLRPC.TL_userProfilePhotoEmpty();
        user.status = new TLRPC.TL_userStatusRecently();
        user.flags = 1 | 2 | 16 | 32 | 64;
        return user;
    }

    private TLRPC.Chat channel(long id, String title) {
        final TLRPC.Chat chat = new TLRPC.TL_channel();
        chat.id = id;
        chat.access_hash = id;
        chat.title = title;
        chat.photo = new TLRPC.TL_chatPhotoEmpty();
        chat.date = now - 100000;
        chat.flags = 8192;
        return chat;
    }

    private void fill(ArrayList<TLRPC.Message> messages, long peer) {
        for (int i = 0; i < 12; i++) {
            text(messages, peer, i % 2 == 0, "Message number " + i + (i % 5 == 0 ? "\nwith a second line and #colour ff8800" : ""));
        }
        final TLRPC.Message styled = text(messages, peer, false, "Bold, hidden and a link https://example.org");
        styled.entities.addAll(entities());
        styled.flags |= 128;
        answer(text(messages, peer, true, "An answer"), styled.id);
        final TLRPC.Message forward = text(messages, peer, false, "A forwarded message");
        forward.fwd_from = new TLRPC.TL_messageFwdHeader();
        forward.fwd_from.flags = 32;
        forward.fwd_from.from_name = "Somebody";
        forward.fwd_from.date = now - 5000;
        forward.flags |= 4;
        final TLRPC.Message edited = text(messages, peer, false, "An edited message with a reaction");
        edited.edit_date = now - 10;
        edited.flags |= 32768 | 1048576;
        edited.reactions = new TLRPC.TL_messageReactions();
        final TLRPC.TL_reactionCount count = new TLRPC.TL_reactionCount();
        final TLRPC.TL_reactionEmoji thumb = new TLRPC.TL_reactionEmoji();
        thumb.emoticon = "\uD83D\uDC4D";
        count.reaction = thumb;
        count.count = 2;
        edited.reactions.results.add(count);

        final TLRPC.TL_messageMediaPhoto photo = new TLRPC.TL_messageMediaPhoto();
        photo.photo = new TLRPC.TL_photo();
        photo.photo.id = peer * 10;
        photo.photo.file_reference = new byte[0];
        photo.photo.date = now;
        photo.photo.dc_id = 2;
        final TLRPC.TL_photoSize size = new TLRPC.TL_photoSize();
        size.type = "x";
        size.w = 800;
        size.h = 500;
        size.size = 90000;
        size.location = new TLRPC.TL_fileLocationToBeDeprecated();
        photo.photo.sizes.add(size);
        photo.flags = 1;
        media(text(messages, peer, false, "A photo"), photo);

        final TLRPC.TL_documentAttributeAudio voice = new TLRPC.TL_documentAttributeAudio();
        voice.voice = true;
        voice.duration = 12;
        voice.flags = 4;
        voice.waveform = new byte[63];
        for (int i = 0; i < voice.waveform.length; i++) {
            voice.waveform[i] = (byte) (i * 37);
        }
        document(text(messages, peer, false, ""), "audio/ogg", 40000, voice).voice = true;
        final TLRPC.TL_documentAttributeVideo round = new TLRPC.TL_documentAttributeVideo();
        round.round_message = true;
        round.duration = 8;
        round.w = round.h = 384;
        document(text(messages, peer, true, ""), "video/mp4", 700000, round).round = true;
        final TLRPC.TL_documentAttributeFilename file = new TLRPC.TL_documentAttributeFilename();
        file.file_name = "report.pdf";
        document(text(messages, peer, false, "A file"), "application/pdf", 1500000, file);
        if (peer == FRIEND) {
            answer(text(messages, peer, false, "This one is deleted later"), styled.id);
            text(messages, peer, true, "This one is my own");
            text(messages, peer, false, "This one is not changed yet");
        }
        final TLRPC.Message last = text(messages, peer, true, "The last message");
        if (peer == -GROUP) {
            final TLRPC.TL_messagePeerReaction reaction = new TLRPC.TL_messagePeerReaction();
            reaction.unread = true;
            reaction.peer_id = new TLRPC.TL_peerUser();
            reaction.peer_id.user_id = FRIEND;
            reaction.reaction = thumb;
            reaction.date = now;
            last.reactions = new TLRPC.TL_messageReactions();
            last.reactions.results.add(count);
            last.reactions.recent_reactions.add(reaction);
            last.reactions.flags |= 2;
            last.flags |= 1048576;
        }
    }

    private static void answer(TLRPC.Message reply, int id) {
        reply.reply_to = new TLRPC.TL_messageReplyHeader();
        reply.reply_to.flags = 16;
        reply.reply_to.reply_to_msg_id = id;
        reply.flags |= 8;
    }

    private static ArrayList<TLRPC.MessageEntity> entities() {
        final ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        final TLRPC.MessageEntity bold = new TLRPC.TL_messageEntityBold();
        bold.offset = 0;
        bold.length = 4;
        final TLRPC.MessageEntity hidden = new TLRPC.TL_messageEntitySpoiler();
        hidden.offset = 6;
        hidden.length = 6;
        final TLRPC.MessageEntity link = new TLRPC.TL_messageEntityUrl();
        link.offset = 24;
        link.length = 19;
        Collections.addAll(result, bold, hidden, link);
        return result;
    }

    private TLRPC.Message text(ArrayList<TLRPC.Message> messages, long peer, boolean out, String text) {
        final TLRPC.Message message = new TLRPC.TL_message();
        message.id = ++lastId;
        message.date = now - 100000 + message.id * 60;
        message.message = text;
        message.dialog_id = peer;
        if (peer > 0) {
            message.peer_id = new TLRPC.TL_peerUser();
            message.peer_id.user_id = peer;
        } else {
            message.peer_id = new TLRPC.TL_peerChannel();
            message.peer_id.channel_id = -peer;
        }
        if (peer == -CHANNEL) {
            message.post = true;
            message.views = 1234;
            message.forwards = 5;
            message.flags |= 1024;
        } else {
            message.out = out || peer == ME;
            message.from_id = new TLRPC.TL_peerUser();
            message.from_id.user_id = message.out ? ME : peer > 0 ? peer : FRIEND;
            message.flags |= 256;
        }
        messages.add(message);
        return message;
    }

    private static void media(TLRPC.Message message, TLRPC.MessageMedia media) {
        message.media = media;
        message.flags |= 512;
    }

    private TLRPC.MessageMedia document(TLRPC.Message message, String mime, long size, TLRPC.DocumentAttribute attribute) {
        final TLRPC.TL_messageMediaDocument media = new TLRPC.TL_messageMediaDocument();
        media.document = new TLRPC.TL_document();
        media.document.id = 1000 + message.id;
        media.document.file_reference = new byte[0];
        media.document.date = now;
        media.document.mime_type = mime;
        media.document.size = size;
        media.document.dc_id = 2;
        media.document.attributes.add(attribute);
        media.flags = 1;
        media(message, media);
        return media;
    }
}
