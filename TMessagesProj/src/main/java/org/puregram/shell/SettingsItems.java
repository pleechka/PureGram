package org.puregram.shell;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class SettingsItems {

    public static final int[][] BLOCKS = {{1, 2, 3, 5, 6, 7, 8, 9, 10}, {11, 12, 13, 15, 16}, {17, 18, 23, 19}};
    public static final Map<Integer, String> KEYS = new LinkedHashMap<>();
    private static final Map<Integer, Integer> TITLES = new LinkedHashMap<>();
    private static final int SHORTCUT = 0x50470000;

    static {
        item(1, "account", R.string.SettingsAccount);
        item(2, "chat", R.string.SettingsChat);
        item(3, "privacy", R.string.SettingsPrivacySecurity);
        item(5, "notifications", R.string.SettingsNotifications);
        item(6, "data", R.string.SettingsData);
        item(7, "folders", R.string.SettingsFolders);
        item(8, "devices", R.string.SettingsDevices);
        item(9, "power", R.string.SettingsPowerSaving);
        item(10, "language", R.string.SettingsLanguage);
        item(11, "premium", R.string.TelegramPremium);
        item(12, "stars", R.string.TelegramStars);
        item(13, "earnings", R.string.GramEarnings);
        item(15, "business", R.string.TelegramBusiness);
        item(16, "gift", R.string.SendAGift);
        item(17, "ask", R.string.AskAQuestion);
        item(18, "faq", R.string.TelegramFAQ);
        item(23, "features", R.string.TelegramFeatures);
        item(19, "policy", R.string.PrivacyPolicy);
    }

    private static void item(int id, String key, int title) {
        KEYS.put(id, key);
        TITLES.put(id, title);
    }

    private SettingsItems() {
    }

    static void onSetting(Setting<?> setting) {
        if (setting != null && !setting.key.startsWith("interface.settingsTab.")) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (UserConfig.getInstance(account).isClientActivated()) {
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
                }
            }
        });
    }

    public static String title(int id) {
        return LocaleController.getString(TITLES.get(id));
    }

    public static boolean isHidden(int id) {
        return Arrays.asList(ShellSettings.hiddenSettings.get().split(",")).contains(KEYS.get(id));
    }

    public static void setHidden(int id, boolean hidden) {
        final ArrayList<String> list = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : KEYS.entrySet()) {
            if (entry.getKey() == id ? hidden : isHidden(entry.getKey())) {
                list.add(entry.getValue());
            }
        }
        ShellSettings.hiddenSettings.set(android.text.TextUtils.join(",", list));
    }

    public static ArrayList<Integer> ordered(int[] block) {
        final ArrayList<Integer> result = new ArrayList<>();
        for (String key : ShellSettings.settingsOrder.get().split(",")) {
            for (int id : block) {
                if (key.equals(KEYS.get(id)) && !result.contains(id)) {
                    result.add(id);
                }
            }
        }
        for (int id : block) {
            if (!result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    public static void move(int id, int by) {
        final ArrayList<String> all = new ArrayList<>();
        for (int[] block : BLOCKS) {
            final ArrayList<Integer> list = ordered(block);
            final int from = list.indexOf(id);
            if (from >= 0 && from + by >= 0 && from + by < list.size()) {
                java.util.Collections.swap(list, from, from + by);
            }
            for (int item : list) {
                all.add(KEYS.get(item));
            }
        }
        ShellSettings.settingsOrder.set(android.text.TextUtils.join(",", all));
    }

    public static void arrange(ArrayList<UItem> items) {
        if (ShellSettings.hiddenSettings.get().isEmpty() && ShellSettings.settingsOrder.get().isEmpty()) {
            return;
        }
        for (int[] block : BLOCKS) {
            final ArrayList<Integer> places = new ArrayList<>();
            final Map<Integer, UItem> found = new LinkedHashMap<>();
            for (int i = 0; i < items.size(); i++) {
                final UItem item = items.get(i);
                if (item.instanceOf(SettingsActivity.SettingCell.Factory.class) && contains(block, item.id)) {
                    places.add(i);
                    found.put(item.id, item);
                }
            }
            int next = 0;
            for (int id : ordered(block)) {
                final UItem item = found.get(id);
                if (item != null) {
                    items.set(places.get(next++), item);
                }
            }
        }
        for (int i = items.size() - 1; i >= 0; i--) {
            final UItem item = items.get(i);
            if (item.instanceOf(SettingsActivity.SettingCell.Factory.class) && KEYS.containsKey(item.id) && isHidden(item.id)) {
                items.remove(i);
            }
        }
        for (int i = items.size() - 1; i > 0; i--) {
            final boolean shadow = items.get(i).viewType == UniversalAdapter.VIEW_TYPE_SHADOW;
            final UItem before = items.get(i - 1);
            if (shadow && before.viewType == UniversalAdapter.VIEW_TYPE_SHADOW) {
                items.remove(i);
            } else if (shadow && before.viewType == UniversalAdapter.VIEW_TYPE_HEADER) {
                items.remove(i);
                items.remove(i - 1);
                i--;
            }
        }
    }

    private static boolean contains(int[] block, int id) {
        for (int item : block) {
            if (item == id) {
                return true;
            }
        }
        return false;
    }

    public static final class Shortcut {
        public String kind;
        public long peer;
        public String url;
        public String title;

        JSONObject json() throws JSONException {
            return new JSONObject().put("kind", kind).put("peer", peer).put("url", url).put("title", title);
        }
    }

    public static ArrayList<Shortcut> shortcuts(int account) {
        final ArrayList<Shortcut> result = new ArrayList<>();
        final JSONArray array = ShellSettings.shortcuts.array(account);
        for (int i = 0; i < array.length(); i++) {
            final JSONObject object = array.optJSONObject(i);
            if (object == null) {
                continue;
            }
            final Shortcut shortcut = new Shortcut();
            shortcut.kind = object.optString("kind");
            shortcut.peer = object.optLong("peer");
            shortcut.url = object.optString("url");
            shortcut.title = object.optString("title");
            result.add(shortcut);
        }
        return result;
    }

    public static void saveShortcuts(int account, ArrayList<Shortcut> list) {
        try {
            final JSONArray array = new JSONArray();
            for (Shortcut shortcut : list) {
                array.put(shortcut.json());
            }
            ShellSettings.shortcuts.put(account, array);
        } catch (JSONException ignore) {
        }
    }

    public static CharSequence title(int account, Shortcut shortcut) {
        return "site".equals(shortcut.kind) ? shortcut.title : Peers.name(account, shortcut.peer);
    }

    public static void addShortcuts(int account, ArrayList<UItem> items) {
        final ArrayList<Shortcut> list = shortcuts(account);
        for (int i = 0; i < list.size(); i++) {
            final Shortcut shortcut = list.get(i);
            final boolean site = "site".equals(shortcut.kind);
            final boolean app = "app".equals(shortcut.kind);
            items.add(SettingsActivity.SettingCell.Factory.of(SHORTCUT + i, site ? 0xFF1BA4ED : app ? 0xFFB659FF : 0xFF55CA47, site ? 0xFF1488E1 : app ? 0xFF617CFF : 0xFF27B434, site ? R.drawable.msg_link : app ? R.drawable.msg_bot : R.drawable.msg_discussion, title(account, shortcut), site ? shortcut.url : null));
        }
        if (!list.isEmpty()) {
            items.add(UItem.asShadow(null));
        }
    }

    public static boolean onClick(BaseFragment fragment, UItem item) {
        final int index = item.id - SHORTCUT;
        final ArrayList<Shortcut> list = shortcuts(fragment.getCurrentAccount());
        if (index < 0 || index >= list.size()) {
            return false;
        }
        open(fragment, list.get(index));
        return true;
    }

    public static void open(BaseFragment fragment, Shortcut shortcut) {
        final int account = fragment.getCurrentAccount();
        if ("site".equals(shortcut.kind)) {
            Browser.openUrl(fragment.getParentActivity(), shortcut.url);
            return;
        }
        final TLRPC.User user = "app".equals(shortcut.kind) ? Peers.user(account, shortcut.peer) : null;
        if (user != null) {
            MessagesController.getInstance(account).openApp(fragment, user, null, fragment.getClassGuid(), null);
            return;
        }
        org.puregram.spy.SpyUi.openChat(fragment, shortcut.peer, 0);
    }
}
