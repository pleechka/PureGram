package org.puregram.ui;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.puregram.security.SettingsGate;
import org.puregram.smoothness.Recorder;
import org.puregram.smoothness.SmoothnessScreen;
import org.puregram.usage.Usage;
import org.puregram.usage.UsageScreen;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.LanguageSelectActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;

public class DataScreen extends PureScreen {

    private static final String FORMAT = "puregram.settings";
    private static final int VERSION = 1;
    private static final int EXPORT = 7110;
    private static final int IMPORT = 7111;

    private static final class Change {
        Setting<?> setting;
        long userId;
        Object value;
    }

    private static final class Import {
        final ArrayList<Change> changes = new ArrayList<>();
        int unknown;
        int skipped;
        int unmatched;
    }

    public DataScreen() {
        org.puregram.PureGram.loadSettings();
    }

    @Override
    public CharSequence getTitle() {
        return get("menu.tab.more.puregramSettings");
    }

    @Override
    public void build(Rows rows) {
        rows.header(get("menu.settings.languageHeader"));
        rows.choice(PureStrings.language, get("menu.settings.language"), null,
            new String[]{"", "en", "ru", "uk", "ar"},
            new String[]{get("core.language.followTelegram"), "English", "Русский", "Українська", "العربية"}).icon(R.drawable.msg_language);
        rows.link(get("menu.settings.telegramLanguage"), null, LanguageSelectActivity::new).icon(R.drawable.msg_language);
        rows.footer(get("menu.settings.languageFooter"));

        if (Usage.isCreator(currentAccount)) {
            rows.link(get("usage.menu.admin"), get("usage.menu.adminInfo"), UsageScreen::new).icon(R.drawable.msg_stats);
        }
        rows.link(get("smoothness.menu.title"), get("smoothness.menu.info"), SmoothnessScreen::new).icon(R.drawable.msg_speed).keywords(get("smoothness.menu.keywords")).value(Recorder.enabled.get() ? get("smoothness.menu.isOn") : null);
        if (Usage.isAvailable()) {
            rows.toggle(Usage.enabled, get("usage.menu.counter"), get("usage.menu.counterInfo")).icon(R.drawable.msg_groups).keywords(get("usage.menu.counterKeywords"));
        }
        rows.gap();

        rows.header(get("menu.settings.dataHeader"));
        rows.action(get("menu.settings.exportSettings"), get("menu.settings.exportInfo"), () -> SettingsGate.run(this, this::exportFile)).icon(R.drawable.msg_shareout);
        rows.action(get("menu.settings.importSettings"), get("menu.settings.importInfo"), () -> SettingsGate.run(this, this::importFile)).icon(R.drawable.msg_download);
        rows.action(get("menu.settings.reset"), null, () -> SettingsGate.run(this, this::reset)).red().icon(R.drawable.msg_reset);
        rows.footer(get("menu.settings.dataFooter"));
    }

    private static ArrayList<Long> accounts() {
        final ArrayList<Long> result = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                result.add(UserConfig.getInstance(a).getClientUserId());
            }
        }
        return result;
    }

    private void exportFile() {
        final Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "puregram-settings-" + new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".json");
        try {
            startActivityForResult(intent, EXPORT);
        } catch (Exception e) {
            toast(get("menu.settings.exportFailed"));
        }
    }

    private void importFile() {
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, IMPORT);
        } catch (Exception e) {
            toast(get("core.import.invalidFormat"));
        }
    }

    private void reset() {
        confirm(get("menu.settings.resetTitle"), get("menu.settings.resetText"), get("menu.settings.resetConfirm"), true, () -> {
            for (Setting<?> setting : Setting.all()) {
                if (!setting.exported) {
                    continue;
                }
                if (setting.perAccount) {
                    for (long userId : accounts()) {
                        setting.resetFor(userId);
                    }
                } else {
                    setting.resetFor(0);
                }
            }
            toast(get("menu.settings.resetDone"));
        });
    }

    private static String write() throws JSONException {
        final JSONObject global = new JSONObject();
        final JSONObject accounts = new JSONObject();
        for (long userId : accounts()) {
            accounts.put(String.valueOf(userId), new JSONObject());
        }
        for (Setting<?> setting : Setting.all()) {
            if (!setting.exported) {
                continue;
            }
            if (setting.perAccount) {
                for (long userId : accounts()) {
                    accounts.getJSONObject(String.valueOf(userId)).put(setting.key, setting.jsonFor(userId));
                }
            } else {
                global.put(setting.key, setting.jsonFor(0));
            }
        }
        return new JSONObject().put("format", FORMAT).put("version", VERSION).put("global", global).put("accounts", accounts).toString(2);
    }

    private static void collect(Import result, JSONObject values, long userId) {
        if (values == null) {
            return;
        }
        final Iterator<String> keys = values.keys();
        while (keys.hasNext()) {
            final String key = keys.next();
            final Setting<?> setting = Setting.find(key);
            if (setting == null) {
                result.unknown++;
                continue;
            }
            if (!setting.exported || setting.fromJson(values.opt(key)) == null) {
                result.skipped++;
                continue;
            }
            final ArrayList<Long> owners = new ArrayList<>();
            if (setting.perAccount && userId == 0) {
                owners.addAll(accounts());
            } else {
                owners.add(setting.perAccount ? userId : 0L);
            }
            for (long owner : owners) {
                if (Setting.setJson(setting, owner, values.opt(key), false)) {
                    final Change change = new Change();
                    change.setting = setting;
                    change.userId = owner;
                    change.value = values.opt(key);
                    result.changes.add(change);
                }
            }
        }
    }

    private void read(String text) {
        final JSONObject root;
        try {
            root = new JSONObject(text);
        } catch (JSONException e) {
            toast(get("core.import.invalidFormat"));
            return;
        }
        if (!root.optString("format").endsWith(".settings")) {
            toast(get("core.import.invalidFormat"));
            return;
        }
        final int version = root.optInt("version");
        if (version > VERSION) {
            toast(get("core.import.unsupportedVersion", "version", version));
            return;
        }
        final Import result = new Import();
        collect(result, root.optJSONObject("global"), 0);
        final JSONObject accounts = root.optJSONObject("accounts");
        final ArrayList<Long> here = accounts();
        if (accounts != null) {
            final Iterator<String> keys = accounts.keys();
            while (keys.hasNext()) {
                final String key = keys.next();
                long userId = 0;
                try {
                    userId = Long.parseLong(key);
                } catch (NumberFormatException ignore) {
                }
                if (!here.contains(userId)) {
                    if (accounts.length() == 1 && here.size() == 1) {
                        userId = here.get(0);
                    } else {
                        result.unmatched++;
                        continue;
                    }
                }
                collect(result, accounts.optJSONObject(key), userId);
            }
        }
        if (result.changes.isEmpty()) {
            toast(get("menu.settings.importNoChanges"));
            return;
        }
        final StringBuilder info = new StringBuilder(plural("menu.settings.importChanges", result.changes.size()));
        if (result.skipped > 0) {
            info.append("\n").append(plural("menu.settings.importSkipped", result.skipped));
        }
        if (result.unknown > 0) {
            info.append("\n").append(plural("menu.settings.importUnknown", result.unknown));
        }
        if (result.unmatched > 0) {
            info.append("\n").append(plural("menu.settings.importUnmatchedAccounts", result.unmatched));
        }
        confirm(get("menu.settings.importTitle"), info, get("menu.settings.importApply"), false, () -> {
            for (Change change : result.changes) {
                Setting.setJson(change.setting, change.userId, change.value, true);
            }
            toast(get("menu.settings.importDone"));
        });
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        final Uri uri = data == null ? null : data.getData();
        if (resultCode != Activity.RESULT_OK || uri == null) {
            return;
        }
        if (requestCode == EXPORT) {
            try (OutputStream stream = ApplicationLoader.applicationContext.getContentResolver().openOutputStream(uri, "w")) {
                stream.write(write().getBytes(StandardCharsets.UTF_8));
                toast(get("menu.settings.exportSettings"));
            } catch (Exception e) {
                FileLog.e(e);
                toast(get("menu.settings.exportFailed"));
            }
        } else if (requestCode == IMPORT) {
            try (InputStream stream = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                final byte[] buffer = new byte[16384];
                int count;
                while ((count = stream.read(buffer)) > 0 && bytes.size() < 4 * 1024 * 1024) {
                    bytes.write(buffer, 0, count);
                }
                read(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            } catch (Exception e) {
                FileLog.e(e);
                toast(get("core.import.invalidFormat"));
            }
        }
    }
}
