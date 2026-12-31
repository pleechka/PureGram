package org.puregram.tools;

import static org.puregram.core.PureStrings.get;

import android.app.Activity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.puregram.net.Http;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.LaunchActivity;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

public final class Updates {

    public static final Setting.Bool notify = new Setting.Bool("updates.notify", true);
    private static final Setting.Int checkedAt = new Setting.Int("updates.checkedAt", 0);
    private static final Setting.Int laterBuild = new Setting.Int("updates.laterBuild", 0);
    private static final Setting.Int laterAt = new Setting.Int("updates.laterAt", 0);

    static {
        checkedAt.exported = laterBuild.exported = laterAt.exported = false;
    }

    private static final long DELAY = 3000;
    private static final int HOUR = 3600;
    private static final int ATTEMPTS = 120;
    private static final int MOST_CHANGES = 20;

    private static String address = "https://raw.githubusercontent.com/pleechka/PureGram/main/updates.json";
    private static String certificate;
    private static int installed = BuildConfig.PUREGRAM_BUILD;
    private static Release found;
    private static int attempts;
    private static boolean loading;
    private static final Runnable check = Updates::check;
    private static final Runnable offer = Updates::offer;

    private Updates() {
    }

    static final class Release {
        int build;
        String version;
        String url;
        String text;

        static Release parse(String json, String language) throws JSONException {
            final JSONObject file = new JSONObject(json);
            final JSONObject android = file.getJSONObject("android");
            final Release result = new Release();
            result.build = android.getInt("build");
            result.version = android.getString("version").trim();
            result.url = android.getString("url");
            if (file.getInt("version") != 1 || result.build <= 0 || result.version.isEmpty() || result.version.length() > 20 || host(result.url) == null) {
                throw new JSONException("updates");
            }
            final StringBuilder text = new StringBuilder("PureGram ").append(result.version).append(" (").append(result.build).append(')');
            final JSONObject changes = android.optJSONObject("changes");
            JSONArray list = changes == null ? null : changes.optJSONArray(language);
            if (changes != null && (list == null || list.length() == 0)) {
                list = changes.optJSONArray("en");
            }
            for (int i = 0; list != null && i < Math.min(list.length(), MOST_CHANGES); i++) {
                text.append(i == 0 ? "\n\n• " : "\n• ").append(list.getString(i).trim());
            }
            result.text = text.toString();
            return result;
        }
    }

    static String host(String url) {
        try {
            final URI uri = new URI(url);
            final String host = uri.getHost();
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && uri.getPort() == -1 && ("t.me".equals(host) || "github.com".equals(host)) ? host : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String version() {
        return BuildVars.BUILD_VERSION_STRING + " (" + (BuildConfig.PUREGRAM_BUILD > 0 ? BuildConfig.PUREGRAM_BUILD : SharedConfig.buildVersion() / 10) + ")";
    }

    private static int now() {
        return (int) (System.currentTimeMillis() / 1000);
    }

    private static boolean passed(int since, int seconds) {
        final int now = now();
        return since > now || now - since >= seconds;
    }

    public static void start() {
        AndroidUtilities.runOnUIThread(() -> {
            final ForegroundDetector detector = ForegroundDetector.getInstance();
            if (detector == null) {
                return;
            }
            detector.addListener(new ForegroundDetector.Listener() {
                @Override
                public void onBecameForeground() {
                    schedule();
                }

                @Override
                public void onBecameBackground() {
                    AndroidUtilities.cancelRunOnUIThread(check);
                    AndroidUtilities.cancelRunOnUIThread(offer);
                }
            });
            if (detector.isForeground()) {
                schedule();
            }
        });
    }

    private static void schedule() {
        AndroidUtilities.cancelRunOnUIThread(check);
        AndroidUtilities.runOnUIThread(check, DELAY);
    }

    private static void check() {
        if (!notify.get() || installed <= 0) {
            return;
        }
        attempts = 0;
        if (!passed(checkedAt.get(), HOUR)) {
            offer();
            return;
        }
        load(release -> {
            if (release != null) {
                found = release.build > installed ? release : null;
                offer();
            }
        });
    }

    private static void load(Utilities.Callback<Release> done) {
        if (loading) {
            return;
        }
        loading = true;
        checkedAt.set(now());
        final String language = PureStrings.currentLanguage();
        Utilities.globalQueue.postRunnable(() -> {
            Release release = null;
            try {
                final Http.Response response = new Http(address).certificate(certificate).limit(1 << 16).get();
                if (response.code != 200) {
                    throw new IOException("updates: " + response.code);
                }
                release = Release.parse(new String(response.body, StandardCharsets.UTF_8), language);
            } catch (Exception e) {
                FileLog.e(e);
            }
            final Release result = release;
            AndroidUtilities.runOnUIThread(() -> {
                loading = false;
                done.run(result);
            });
        });
    }

    private static void offer() {
        AndroidUtilities.cancelRunOnUIThread(offer);
        if (found == null || !notify.get()) {
            return;
        }
        if (found.build == laterBuild.get() && !passed(laterAt.get(), 24 * HOUR)) {
            found = null;
            return;
        }
        final ForegroundDetector detector = ForegroundDetector.getInstance();
        if (detector == null || !detector.isForeground()) {
            return;
        }
        final BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null || fragment.getParentActivity() == null || fragment.getVisibleDialog() != null || !UserConfig.getInstance(UserConfig.selectedAccount).isClientActivated()
                || AndroidUtilities.needShowPasscode(false) || SharedConfig.isWaitingForPasscodeEnter) {
            if (++attempts < ATTEMPTS) {
                AndroidUtilities.runOnUIThread(offer, 1000);
            }
            return;
        }
        show(fragment, found);
    }

    private static void show(BaseFragment fragment, Release release) {
        final Activity activity = fragment.getParentActivity();
        final AlertDialog dialog = new AlertDialog.Builder(activity, fragment.getResourceProvider())
                .setTitle(get("android.update.title"))
                .setMessage(release.text)
                .setPositiveButton(get("android.update.open"), (d, which) -> {
                    answered(release);
                    if ("t.me".equals(host(release.url))) {
                        Browser.openUrl(activity, release.url);
                    } else {
                        Browser.openUrlInSystemBrowser(activity, release.url);
                    }
                })
                .setNegativeButton(get("android.update.later"), (d, which) -> answered(release))
                .create();
        dialog.setOnCancelListener(d -> answered(release));
        fragment.showDialog(dialog);
    }

    private static void answered(Release release) {
        laterBuild.set(release.build);
        laterAt.set(now());
        found = null;
    }

    public static void ask(BaseFragment fragment) {
        load(release -> {
            if (fragment.getParentActivity() == null || LaunchActivity.getLastFragment() != fragment) {
                return;
            }
            if (release != null && release.build > installed) {
                show(fragment, release);
            } else if (BulletinFactory.canShowBulletin(fragment)) {
                BulletinFactory.of(fragment).createSimpleBulletin(release == null ? R.raw.error : R.raw.contact_check, get(release == null ? "android.update.failed" : "android.update.latest")).show();
            }
        });
    }

    static void pretend(String server) {
        final String[] parts = new String(Utilities.hexToBytes(server), StandardCharsets.UTF_8).split("\\|", -1);
        address = parts[0] + "/updates.json";
        certificate = parts[1];
        again();
    }

    static void again() {
        checkedAt.set(0);
        schedule();
    }
}
