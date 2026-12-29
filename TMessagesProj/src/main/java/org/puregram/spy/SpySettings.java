package org.puregram.spy;

import org.puregram.core.Setting;

public final class SpySettings {

    public static final Setting.Bool enabled = new Setting.Bool("antiDelete.enabled", false, true);
    public static final Setting.Bool keepOwn = new Setting.Bool("antiDelete.keepOwn", false, true);
    public static final Setting.Bool keepSelfDestructing = new Setting.Bool("antiDelete.keepSelfDestructing", false, true);
    public static final Setting.Bool secretChats = new Setting.Bool("antiDelete.secretChats", false, true);
    public static final Setting.Bool editHistory = new Setting.Bool("antiDelete.editHistory", false, true);
    public static final Setting.Bool excludeGroups = new Setting.Bool("antiDelete.excludeGroups", false, true);
    public static final Setting.Bool excludeBots = new Setting.Bool("antiDelete.excludeBots", false, true);
    public static final Setting.Bool excludeChannels = new Setting.Bool("antiDelete.excludeChannels", false, true);
    public static final Setting.Bool editsInExclusions = new Setting.Bool("antiDelete.editsInExclusions", false, true);
    public static final Setting.LongSet excludedPeers = new Setting.LongSet("antiDelete.excludedPeers", true);
    public static final Setting.LongSet excludedFolders = new Setting.LongSet("antiDelete.excludedFolders", true);

    public static final Setting.Bool keepMedia = new Setting.Bool("antiDelete.keepMedia", false);
    public static final Setting.Int transparency = new Setting.Int("antiDelete.transparency", 45);
    public static final Setting.Bool editHistoryInline = new Setting.Bool("antiDelete.editHistoryInline", false);
    public static final Setting.Int versionsTransparency = new Setting.Int("antiDelete.versionsTransparency", 45);
    public static final Setting.Bool localEdit = new Setting.Bool("antiDelete.localEdit", false);

    public static final String[] AUTO_CLEAR = {"never", "day", "week", "month", "quarter", "year"};
    private static final int[] AUTO_CLEAR_DAYS = {0, 1, 7, 30, 91, 365};
    public static final Setting.Str autoClear = new Setting.Str("antiDelete.autoClear", "never", true);

    public static final Setting.Bool feedInSettings = new Setting.Bool("antiDelete.showsFeedInSettings", true, true);
    public static final Setting.Bool feedPrivate = new Setting.Bool("antiDelete.feedShowsPrivate", true, true);
    public static final Setting.Bool feedGroups = new Setting.Bool("antiDelete.feedShowsGroups", true, true);
    public static final Setting.Bool feedChannels = new Setting.Bool("antiDelete.feedShowsChannels", true, true);
    public static final Setting.Bool feedBots = new Setting.Bool("antiDelete.feedShowsBots", true, true);
    public static final Setting.Bool feedSecret = new Setting.Bool("antiDelete.feedShowsSecret", true, true);
    public static final Setting.Bool feedMuted = new Setting.Bool("antiDelete.feedShowsMuted", true, true);
    public static final Setting.Bool feedArchived = new Setting.Bool("antiDelete.feedShowsArchived", true, true);
    public static final Setting.Bool feedNonContacts = new Setting.Bool("antiDelete.feedShowsNonContacts", true, true);
    public static final Setting.LongSet feedOnly = new Setting.LongSet("antiDelete.feedOnlyPeers", true);
    public static final Setting.LongSet feedHidden = new Setting.LongSet("antiDelete.feedHiddenPeers", true);
    public static final String[] SENDERS = {"everyone", "others", "own"};
    public static final Setting.Str feedSender = new Setting.Str("antiDelete.feedSender", "everyone", true);
    public static final String[] PERIODS = {"all", "day", "week", "month"};
    public static final Setting.Str feedPeriod = new Setting.Str("antiDelete.feedPeriod", "all", true);
    public static final String[] SORTS = {"deletion", "sent", "chat"};
    public static final Setting.Str feedSort = new Setting.Str("antiDelete.feedSort", "deletion", true);
    public static final Setting.Bool feedNewestFirst = new Setting.Bool("antiDelete.feedNewestFirst", true, true);

    public static final String[] KIND_NAMES = {"text", "photo", "video", "round", "voice", "file", "sticker", "service", "other"};
    public static final Setting.Bool[] feedKinds = {
        new Setting.Bool("antiDelete.feedShowsText", true, true),
        new Setting.Bool("antiDelete.feedShowsPhotos", true, true),
        new Setting.Bool("antiDelete.feedShowsVideos", true, true),
        new Setting.Bool("antiDelete.feedShowsRounds", true, true),
        new Setting.Bool("antiDelete.feedShowsVoice", true, true),
        new Setting.Bool("antiDelete.feedShowsFiles", true, true),
        new Setting.Bool("antiDelete.feedShowsStickers", true, true),
        new Setting.Bool("antiDelete.feedShowsService", true, true),
        new Setting.Bool("antiDelete.feedShowsOther", true, true)
    };

    public static final Setting.Bool bookmarks = new Setting.Bool("bookmarks.enabled", false);

    private SpySettings() {
    }

    public static int autoClearDays(int account) {
        final String value = autoClear.get(account);
        for (int i = 0; i < AUTO_CLEAR.length; i++) {
            if (AUTO_CLEAR[i].equals(value)) {
                return AUTO_CLEAR_DAYS[i];
            }
        }
        return 0;
    }

    public static void resetFilters(int account) {
        final org.puregram.core.Setting<?>[] list = {feedPrivate, feedGroups, feedChannels, feedBots, feedSecret, feedMuted, feedArchived, feedNonContacts,
            feedOnly, feedHidden, feedSender, feedPeriod, feedSort, feedNewestFirst};
        for (org.puregram.core.Setting<?> setting : list) {
            setting.reset(account);
        }
        for (Setting.Bool setting : feedKinds) {
            setting.reset(account);
        }
    }
}
