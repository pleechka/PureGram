package org.puregram.badge;

import static org.puregram.core.PureStrings.get;

import android.graphics.Paint;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.net.Http;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

public final class Badges {

    public static final Setting.Bool enabled = new Setting.Bool("nickBadge.puregram", true);

    private static final String LIST = "https://raw.githubusercontent.com/pleechka/PureGram/main/badges.json";
    private static final long INTERVAL = 12 * 60 * 60 * 1000L;
    private static final long DELAY = 8000;
    private static final int LIMIT = 1 << 20;
    private static final long OFFICIAL_CHANNEL = -6052960112L;

    private static volatile HashMap<Long, Integer> table = builtIn();
    private static String etag;
    private static long checked;
    private static Badge pressed;
    private static final Runnable sync = () -> Utilities.globalQueue.postRunnable(Badges::load);

    private Badges() {
    }

    private static HashMap<Long, Integer> builtIn() {
        final HashMap<Long, Integer> result = new HashMap<>();
        result.put(OFFICIAL_CHANNEL, Badge.TEAM);
        return result;
    }

    private static int kind(long dialogId) {
        if (dialogId == 0 || !enabled.get()) {
            return 0;
        }
        final Integer kind = table.get(dialogId);
        if (kind != null) {
            return kind;
        }
        if (dialogId > 0) {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (UserConfig.getInstance(a).getClientUserId() == dialogId) {
                    return Badge.USER;
                }
            }
            return Registry.contains(dialogId) ? Badge.USER : 0;
        }
        return 0;
    }

    private static CharSequence append(CharSequence name, Badge badge) {
        final SpannableStringBuilder result = new SpannableStringBuilder(name).append('\u00A0');
        result.setSpan(badge, result.length() - 1, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    public static CharSequence header(int account, long dialogId, CharSequence name, Theme.ResourcesProvider resources) {
        final int kind = TextUtils.isEmpty(name) ? 0 : kind(dialogId);
        return kind == 0 ? name : append(name, new Badge(kind, account, dialogId, true, Theme.key_profile_verifiedBackground, resources));
    }

    public static CharSequence profile(int account, long dialogId, CharSequence name) {
        final int kind = TextUtils.isEmpty(name) ? 0 : kind(dialogId);
        return kind == 0 ? name : append(name, new Badge(kind, account, dialogId, true, -1, null));
    }

    public static CharSequence row(int account, Object peer, CharSequence name, Theme.ResourcesProvider resources) {
        final long dialogId = id(peer);
        final int kind = TextUtils.isEmpty(name) ? 0 : kind(dialogId);
        return kind == 0 ? name : append(name, new Badge(kind, account, dialogId, false, Theme.key_chats_verifiedBackground, resources));
    }

    public static CharSequence row(int account, long dialogId, CharSequence name, TextPaint paint, int width, Theme.ResourcesProvider resources) {
        final int kind = TextUtils.isEmpty(name) ? 0 : kind(dialogId);
        if (kind == 0) {
            return name;
        }
        final CharSequence cut = TextUtils.ellipsize(name, paint, Math.max(0, width - Badge.width(kind, paint.getTextSize()) - AndroidUtilities.dp(2)), TextUtils.TruncateAt.END);
        return append(cut, new Badge(kind, account, dialogId, false, Theme.key_chats_verifiedBackground, resources));
    }

    public static CharSequence author(int account, TLRPC.User user, TLRPC.Chat chat, CharSequence name, TextPaint paint, int width) {
        final long dialogId = id(user != null ? user : chat);
        final int kind = TextUtils.isEmpty(name) ? 0 : kind(dialogId);
        if (kind == 0) {
            return name;
        }
        final CharSequence cut = TextUtils.ellipsize(name, paint, Math.max(0, width - Badge.width(kind, paint.getTextSize())), TextUtils.TruncateAt.END);
        return append(cut, new Badge(kind, account, dialogId, true, -1, null));
    }

    private static long id(Object peer) {
        if (peer instanceof TLRPC.User) {
            return ((TLRPC.User) peer).id;
        }
        return peer instanceof TLRPC.Chat ? -((TLRPC.Chat) peer).id : 0;
    }

    private static Badge find(CharSequence text) {
        if (!(text instanceof Spanned)) {
            return null;
        }
        final Badge[] found = ((Spanned) text).getSpans(0, text.length(), Badge.class);
        return found.length == 0 ? null : found[0];
    }

    public static float extraWidth(CharSequence text, Paint paint) {
        final Badge badge = find(text);
        return badge == null ? 0 : Badge.width(badge.kind, paint.getTextSize());
    }

    public static boolean onTouch(SimpleTextView view, CharSequence text, MotionEvent event) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            final Badge badge = find(text);
            pressed = badge != null && badge.tappable && badge.contains(event.getX() - view.getTextStartX() + view.getX()) ? badge : null;
            return pressed != null;
        }
        if (pressed == null) {
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            final Badge badge = pressed;
            pressed = null;
            if (action == MotionEvent.ACTION_UP && badge.contains(event.getX() - view.getTextStartX() + view.getX())) {
                show(badge);
            }
        }
        return true;
    }

    public static boolean onTap(CharSequence text, float x) {
        final Badge badge = find(text);
        if (badge == null || !badge.contains(x)) {
            return false;
        }
        show(badge);
        return true;
    }

    private static void show(Badge badge) {
        final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null) {
            return;
        }
        final TLRPC.User self = UserConfig.getInstance(badge.account).getCurrentUser();
        final String found = self != null && self.id == badge.dialogId ? UserObject.getUserName(self) : Peers.name(badge.account, badge.dialogId);
        final String name = TextUtils.isEmpty(found) ? get("nickBadge.bulletin.someone") : found;
        final String key;
        if (badge.kind == Badge.TEAM) {
            key = badge.dialogId < 0 ? "nickBadge.bulletin.channel" : "nickBadge.bulletin.team";
        } else {
            key = badge.dialogId < 0 ? "nickBadge.bulletin.friendChannel" : "nickBadge.bulletin.user";
        }
        BulletinFactory.of(fragment).createSimpleBulletin(new Badge.Picture(badge.kind, AndroidUtilities.dp(28), Theme.getColor(Theme.key_undo_infoColor, fragment.getResourceProvider())), get(key).replace("{name}", name)).show();
    }

    public static void start() {
        Registry.start();
        Setting.observe(setting -> {
            if (setting == null || setting == enabled) {
                AndroidUtilities.runOnUIThread(() -> {
                    changed();
                    schedule();
                });
            }
        });
        Utilities.globalQueue.postRunnable(() -> {
            readCache();
            AndroidUtilities.runOnUIThread(() -> {
                if (ForegroundDetector.getInstance() != null) {
                    ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
                        @Override
                        public void onBecameForeground() {
                            schedule();
                        }

                        @Override
                        public void onBecameBackground() {
                            AndroidUtilities.cancelRunOnUIThread(sync);
                        }
                    });
                }
                schedule();
            });
        });
    }

    private static void schedule() {
        AndroidUtilities.cancelRunOnUIThread(sync);
        if (enabled.get()) {
            AndroidUtilities.runOnUIThread(sync, DELAY);
        }
    }

    private static File cacheFile() {
        return new File(Files.directory("badge"), "badges.json");
    }

    private static void readCache() {
        final byte[] data = Files.read(cacheFile());
        if (data == null) {
            return;
        }
        try {
            final JSONObject cache = new JSONObject(new String(data, StandardCharsets.UTF_8));
            checked = cache.optLong("checked");
            final HashMap<Long, Integer> parsed = parse(cache.getString("body"));
            if (parsed != null) {
                etag = cache.optString("etag", null);
                install(parsed);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void load() {
        final long now = System.currentTimeMillis();
        if (!enabled.get() || checked <= now && now - checked < INTERVAL) {
            return;
        }
        try {
            final Http.Response response = new Http(LIST).etag(etag).limit(LIMIT).get();
            checked = now;
            if (response.code == 200) {
                final String body = new String(response.body, StandardCharsets.UTF_8);
                final HashMap<Long, Integer> parsed = parse(body);
                if (parsed == null) {
                    return;
                }
                etag = response.etag;
                save(body);
                install(parsed);
            } else if (response.code == 304) {
                final byte[] data = Files.read(cacheFile());
                if (data != null) {
                    save(new JSONObject(new String(data, StandardCharsets.UTF_8)).getString("body"));
                }
            }
        } catch (Exception e) {
            checked = now - INTERVAL + 10 * 60 * 1000L;
        }
    }

    private static void save(String body) throws org.json.JSONException {
        Files.write(cacheFile(), new JSONObject().put("checked", checked).put("etag", etag == null ? "" : etag).put("body", body).toString());
    }

    private static HashMap<Long, Integer> parse(String text) {
        try {
            final JSONObject file = new JSONObject(text);
            if (file.optInt("version") != 1) {
                return null;
            }
            final HashMap<Long, Integer> result = builtIn();
            add(result, file.optJSONObject("friends"), Badge.USER);
            add(result, file.optJSONObject("team"), Badge.TEAM);
            return result;
        } catch (Exception e) {
            return null;
        }
    }

    private static void add(HashMap<Long, Integer> result, JSONObject group, int kind) {
        if (group == null) {
            return;
        }
        for (int sign = 1; sign >= -1; sign -= 2) {
            final JSONArray ids = group.optJSONArray(sign > 0 ? "users" : "channels");
            for (int i = 0; ids != null && i < ids.length(); i++) {
                final long id = ids.optLong(i);
                if (id > 0) {
                    result.put(sign * id, kind);
                }
            }
        }
    }

    private static void install(HashMap<Long, Integer> value) {
        if (!value.equals(table)) {
            table = value;
            AndroidUtilities.runOnUIThread(Badges::changed);
        }
    }

    static void changed() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME);
            }
        }
    }
}
