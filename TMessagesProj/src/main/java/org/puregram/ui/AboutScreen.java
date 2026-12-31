package org.puregram.ui;

import static org.puregram.core.PureStrings.get;

import org.puregram.core.Files;
import org.puregram.tools.CrashReport;
import org.puregram.tools.Updates;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;

public class AboutScreen extends PureScreen {

    private static final String REPOSITORY = "https://github.com/pleechka/PureGram";

    @Override
    public CharSequence getTitle() {
        return get("menu.tab.more.about");
    }

    @Override
    public void build(Rows rows) {
        final String version = Updates.version();
        rows.action(get("menu.about.version"), null, () -> {
            AndroidUtilities.addToClipboard(version);
            toast(get("menu.about.versionCopied"));
        }).value(version).icon(R.drawable.msg_info);
        rows.action(get("android.update.check"), null, () -> Updates.ask(this)).icon(R.drawable.msg_retry);
        rows.toggle(Updates.notify, get("android.update.notify"), get("android.update.notifyInfo"));
        if (CrashReport.last() != null) {
            rows.action(get("android.crash.row"), get("android.crash.rowInfo"), () -> Files.share(this, CrashReport.last(), "text/plain")).icon(R.drawable.msg_report);
        }
        rows.gap();
        rows.header(get("menu.root.links"));
        rows.action(get("menu.root.channel"), null, () -> Browser.openUrl(getParentActivity(), "https://t.me/PureGramChannel")).value("@PureGramChannel").icon(R.drawable.msg_channel);
        rows.action(get("menu.about.privacyPolicy"), null, () -> Browser.openUrl(getParentActivity(), REPOSITORY + "/blob/main/PRIVACY.md")).icon(R.drawable.msg_policy);
        rows.gap();
        rows.header(get("menu.about.licenseHeader"));
        rows.action(get("menu.about.sourceCode"), null, () -> Browser.openUrl(getParentActivity(), REPOSITORY + "/tree/android")).icon(R.drawable.msg_link2);
        rows.link(get("menu.about.thirdParty"), get("menu.about.thirdPartyInfo"), Components::new).icon(R.drawable.msg_list);
        rows.footer(get("menu.about.licenseFooter"));
    }

    public static class Components extends PureScreen {

        private static final String[][] LIST = {
            {"Telegram for Android", "GPL-2.0", "https://github.com/DrKLO/Telegram"},
            {"Xray-core", "MPL-2.0", "https://github.com/XTLS/Xray-core"},
            {"AndroidX, Media3", "Apache-2.0", "https://github.com/androidx"},
            {"Firebase SDK", "Apache-2.0", "https://github.com/firebase/firebase-android-sdk"},
            {"WebRTC", "BSD-3-Clause", "https://webrtc.googlesource.com/src"},
            {"tgcalls", "LGPL-3.0", "https://github.com/TelegramMessenger/tgcalls"},
            {"TDLib (td, tde2e)", "BSL-1.0", "https://github.com/tdlib/td"},
            {"FFmpeg", "LGPL-2.1", "https://ffmpeg.org/legal.html"},
            {"BoringSSL", "Apache-2.0, ISC, OpenSSL", "https://boringssl.googlesource.com/boringssl"},
            {"SQLite", "Public Domain", "https://www.sqlite.org/copyright.html"},
            {"libvpx", "BSD-3-Clause", "https://chromium.googlesource.com/webm/libvpx"},
            {"dav1d", "BSD-2-Clause", "https://code.videolan.org/videolan/dav1d"},
            {"OpenH264", "BSD-2-Clause", "https://github.com/cisco/openh264"},
            {"Opus, Ogg", "BSD-3-Clause", "https://opus-codec.org/license"},
            {"libyuv", "BSD-3-Clause", "https://chromium.googlesource.com/libyuv/libyuv"},
            {"RNNoise", "BSD-3-Clause", "https://github.com/xiph/rnnoise"},
            {"PFFFT", "BSD-like", "https://bitbucket.org/jpommier/pffft"},
            {"libsrtp", "BSD-3-Clause", "https://github.com/cisco/libsrtp"},
            {"Abseil", "Apache-2.0", "https://github.com/abseil/abseil-cpp"},
            {"Boost.Regex", "BSL-1.0", "https://github.com/boostorg/regex"},
            {"ZXing", "Apache-2.0", "https://github.com/zxing/zxing"},
            {"Gson", "Apache-2.0", "https://github.com/google/gson"},
            {"Guava", "Apache-2.0", "https://github.com/google/guava"},
            {"mp4parser", "Apache-2.0", "https://github.com/sannies/mp4parser"},
            {"Markwon", "Apache-2.0", "https://github.com/noties/Markwon"},
            {"JLaTeXMath", "GPL-2.0", "https://github.com/opencollab/jlatexmath"},
            {"NanoHTTPD", "BSD-3-Clause", "https://github.com/NanoHttpd/nanohttpd"},
            {"nv-websocket-client", "Apache-2.0", "https://github.com/TakahikoKawasaki/nv-websocket-client"},
            {"Stripe Android", "MIT", "https://github.com/stripe/stripe-android"},
            {"Google Play services, ML Kit", "Google APIs Terms", "https://developers.google.com/terms"},
        };

        @Override
        public CharSequence getTitle() {
            return get("menu.about.thirdParty");
        }

        @Override
        public void build(Rows rows) {
            for (String[] item : LIST) {
                rows.action(item[0], item[1], () -> Browser.openUrl(getParentActivity(), item[2]));
            }
            rows.footer(get("menu.about.thirdPartyFooter") + "\n\n" + get("vless.license.note"));
        }
    }
}
