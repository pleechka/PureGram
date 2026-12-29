package org.puregram.extras;

import static org.puregram.core.PureStrings.get;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.puregram.core.Setting;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

public final class Extras {

    public static final Setting.Bool linkPreviewOpensMedia = new Setting.Bool("extras.linkPreviewOpensMedia", true);
    public static final Setting.Bool linkMenuShare = new Setting.Bool("extras.linkMenuShare", true);
    public static final Setting.Bool bioLinks = new Setting.Bool("extras.bioLinks", true);
    public static final Setting.Bool systemShareSheet = new Setting.Bool("extras.systemShareSheet", false);
    public static final Setting.Bool hideRepostToStory = new Setting.Bool("extras.hideRepostToStory", false);
    public static final Setting.Bool selectionPanelButtons = new Setting.Bool("extras.selectionPanelButtons", true);
    public static final Setting.Bool searchPartialWords = new Setting.Bool("extras.searchPartialWords", true);
    public static final Setting.Bool mentionChain = new Setting.Bool("extras.mentionChain", true);
    public static final Setting.Bool noRecordTooltip = new Setting.Bool("extras.noRecordTooltip", true);
    public static final Setting.Bool extraMuteDurations = new Setting.Bool("extras.extraMuteDurations", true);
    public static final Setting.Bool hideAccountInNotifications = new Setting.Bool("extras.hideAccountInNotifications", false);
    public static final Setting.Bool adminListsForAllAdmins = new Setting.Bool("extras.adminListsForAllAdmins", true);
    public static final Setting.Bool recentActionsShortcut = new Setting.Bool("extras.recentActionsShortcut", true);
    public static final Setting.Bool administratorsMenuItem = new Setting.Bool("extras.administratorsMenuItem", true);
    public static final Setting.Bool hiddenPinnedMenuItem = new Setting.Bool("extras.hiddenPinnedMenuItem", true);
    public static final Setting.Bool restrictionReasonCode = new Setting.Bool("extras.restrictionReasonCode", true);
    public static final Setting.Bool hidePremiumOffers = new Setting.Bool("extras.hidePremiumOffers", true);
    public static final Setting.Bool localPremium = new Setting.Bool("extras.localPremium", false);
    public static final Setting.Bool extraLanguages = new Setting.Bool("extras.extraLanguages", true);
    public static final Setting.Bool youTubePictureInPicture = new Setting.Bool("extras.youTubePictureInPicture", true);
    public static final Setting.Bool extraCacheOptions = new Setting.Bool("extras.extraCacheOptions", true);
    public static final Setting.Bool sessionDetails = new Setting.Bool("extras.sessionDetails", true);
    public static final Setting.Bool qrLoginAlways = new Setting.Bool("extras.qrLoginAlways", true);
    public static final Setting.Bool logoutReason = new Setting.Bool("extras.logoutReason", true);

    public static final Setting.Bool keepsHour = new Setting.Bool("extras.keepsHour", false);

    private static final int[] MUTES = {4 * 3600, 8 * 3600, 24 * 3600};
    private static final int LOGOUT_NOTIFICATION = 7300;

    static {
        keepsHour.exported = false;
    }

    private Extras() {
    }

    public static void setLocalPremium(boolean value) {
        localPremium.set(value);
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.getInstance(account).isClientActivated()) {
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.currentUserPremiumStatusChanged);
            }
        }
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.premiumStatusChangedGlobal);
    }

    public static boolean hidesPremiumOffers() {
        return hidePremiumOffers.get() || org.puregram.messages.Ads.removes();
    }

    public static String youTubePip(String type) {
        return youTubePictureInPicture.get() ? "" : type;
    }

    public static String restriction(TLRPC.RestrictionReason reason) {
        if (!restrictionReasonCode.get() || TextUtils.isEmpty(reason.reason)) {
            return reason.text;
        }
        return reason.text + "\n\n" + reason.reason + "-" + reason.platform;
    }

    public static boolean isLink(String link) {
        return link != null && (link.startsWith("http://") || link.startsWith("https://") || link.startsWith("tg:"));
    }

    public static void addLinkItems(BaseFragment fragment, ItemOptions options, String link) {
        if (!linkMenuShare.get() || !isLink(link)) {
            return;
        }
        options.add(R.drawable.msg_forward, get("extras.link.forward"), () -> {
            if (fragment.getParentActivity() != null) {
                final ShareAlert alert = new ShareAlert(fragment.getParentActivity(), null, link, false, null, false, fragment.getResourceProvider());
                alert.pureInside = true;
                fragment.showDialog(alert);
            }
        });
        options.add(R.drawable.msg_share, get("extras.link.share"), () -> shareText(fragment.getParentActivity(), link));
    }

    public static boolean shareText(Context context, String text) {
        if (context == null || TextUtils.isEmpty(text)) {
            return false;
        }
        try {
            final Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            final Intent chooser = Intent.createChooser(intent, get("extras.link.share"));
            if (!(context instanceof Activity)) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(chooser);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public static int[] mutes() {
        return extraMuteDurations.get() ? MUTES : new int[0];
    }

    public static String muteTitle(int seconds) {
        return LocaleController.formatString(R.string.MuteForButton, seconds < 86400 ? LocaleController.formatPluralString("Hours", seconds / 3600) : LocaleController.formatPluralString("Days", seconds / 86400));
    }

    public static int cacheInterval() {
        return keepsHour.get() ? 3600 : 86400;
    }

    private static final String[][] LANGUAGES = {
        {"zhcncc", "zh_hans_raw", "zh", "Chinese (Simplified)", "简体中文"},
        {"taiwan", "zh_hant_raw", "zh", "Chinese (Taiwan)", "正體中文"},
        {"hongkong", "zh_hant_raw", "zh", "Chinese (Hong Kong)", "中文（香港）"},
        {"ja_raw", "ja_raw", "ja", "Japanese", "日本語 (beta)"},
        {"vi_raw", "vi_raw", "vi", "Vietnamese", "Tiếng Việt (beta)"},
        {"hi_raw", "hi_raw", "hi", "Hindi", "हिन्दी (beta)"},
        {"earmenian", "", "hy", "Armenian", "Հայերեն"},
    };

    public static void addLanguages(ArrayList<LocaleController.LocaleInfo> list) {
        if (!extraLanguages.get()) {
            return;
        }
        final LocaleController controller = LocaleController.getInstance();
        for (String[] language : LANGUAGES) {
            if (controller.getLanguageFromDict("unofficial_" + language[0]) != null || controller.getLanguageFromDict("remote_" + language[0]) != null) {
                continue;
            }
            final LocaleController.LocaleInfo info = new LocaleController.LocaleInfo();
            info.shortName = language[0];
            info.baseLangCode = language[1].equals(language[0]) ? "" : language[1];
            info.pluralLangCode = language[2];
            info.nameEnglish = language[3];
            info.name = language[4];
            info.pathToFile = "unofficial";
            list.add(info);
        }
    }

    public static void onServerLogout(int account) {
        if (!logoutReason.get()) {
            return;
        }
        try {
            final Context context = ApplicationLoader.applicationContext;
            final TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            final String title = user == null ? get("extras.menu.sessionsHeader") : UserObject.getUserName(user);
            final String text = get("extras.logout.reasons");
            NotificationsController.checkOtherNotificationsChannel();
            final Intent intent = new Intent(context, LaunchActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            NotificationManagerCompat.from(context).notify(LOGOUT_NOTIFICATION + account, new NotificationCompat.Builder(context, NotificationsController.OTHER_NOTIFICATIONS_CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build());
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }
}
