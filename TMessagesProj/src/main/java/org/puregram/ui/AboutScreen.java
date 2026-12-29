package org.puregram.ui;

import static org.puregram.core.PureStrings.get;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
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
        final String version = BuildVars.BUILD_VERSION_STRING + " (" + org.telegram.messenger.SharedConfig.buildVersion() / 10 + ")";
        rows.action(get("menu.about.version"), null, () -> {
            AndroidUtilities.addToClipboard(version);
            toast(get("menu.about.versionCopied"));
        }).value(version).icon(R.drawable.msg_info);
        rows.gap();
        rows.header(get("menu.root.links"));
        rows.action(get("menu.root.channel"), null, () -> Browser.openUrl(getParentActivity(), "https://t.me/PureGramChannel")).value("@PureGramChannel").icon(R.drawable.msg_channel);
        rows.action(get("menu.about.privacyPolicy"), null, () -> Browser.openUrl(getParentActivity(), REPOSITORY + "/blob/main/PRIVACY.md")).icon(R.drawable.msg_policy);
        rows.gap();
        rows.header(get("menu.about.licenseHeader"));
        rows.action(get("menu.about.sourceCode"), null, () -> Browser.openUrl(getParentActivity(), REPOSITORY + "/tree/android")).icon(R.drawable.msg_link2);
        rows.footer(get("menu.about.licenseFooter"));
    }
}
