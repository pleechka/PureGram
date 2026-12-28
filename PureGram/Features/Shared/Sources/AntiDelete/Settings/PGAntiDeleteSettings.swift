import Foundation
import PGCore

/// Every setting of anti-delete, edit history, local edits and bookmarks, declared once.
/// What the notification service reads (capture) is `.appGroup` + `.extensions`, or an account
/// setting with `.extensions`; the rest is app-only.
public enum PGAntiDeleteSettings {
    // MARK: Capture (read by the notification service too)

    /// Keep messages other people (or the server) deleted.
    public static let enabled = PGSetting<Bool>("antiDelete.enabled", default: false, scope: .appGroup, flags: [.extensions])
    /// Keep one's own outgoing messages deleted «for everyone» (here or on another device).
    public static let keepOwn = PGSetting<Bool>("antiDelete.keepOwn", default: false, scope: .appGroup, flags: [.extensions])
    /// Keep incoming self-destructing messages (timers, view-once) when the timer fires.
    public static let keepSelfDestructing = PGSetting<Bool>("antiDelete.keepSelfDestructing", default: false, scope: .appGroup, flags: [.extensions])
    /// Apply all of the above to secret chats as well.
    public static let secretChats = PGSetting<Bool>("antiDelete.secretChats", default: false, scope: .appGroup, flags: [.extensions])
    /// Keep previous versions of edited messages.
    public static let editHistory = PGSetting<Bool>("antiDelete.editHistory", default: false, scope: .appGroup, flags: [.extensions])
    public static let excludeGroups = PGSetting<Bool>("antiDelete.excludeGroups", default: false, scope: .appGroup, flags: [.extensions])
    public static let excludeBots = PGSetting<Bool>("antiDelete.excludeBots", default: false, scope: .appGroup, flags: [.extensions])
    public static let excludeChannels = PGSetting<Bool>("antiDelete.excludeChannels", default: false, scope: .appGroup, flags: [.extensions])
    /// Excluded chats still keep previous versions of edited messages.
    public static let editsInExclusions = PGSetting<Bool>("antiDelete.editsInExclusions", default: false, scope: .appGroup, flags: [.extensions])

    /// Chats excluded by hand (the whole PeerId; a secret chat follows its user).
    public static let excludedPeers = PGAccountSetting<Set<PGPeerKey>>("antiDelete.excludedPeers", default: [], flags: [.extensions])
    /// Folders whose chats are excluded (folder ids of this account).
    public static let excludedFolders = PGAccountSetting<Set<Int32>>("antiDelete.excludedFolders", default: [])
    /// The chats of `excludedFolders`, kept up to date by the app while the account runs
    /// (folders change, chats move). Derived data: not exported, recomputed after a reset.
    public static let excludedFolderPeers = PGAccountSetting<Set<PGPeerKey>>("antiDelete.excludedFolderPeers", default: [], flags: [.extensions, .noExport])

    // MARK: App only

    /// Keep a copy of the media of deleted messages (not for secret chats).
    public static let keepMedia = PGSetting<Bool>("antiDelete.keepMedia", default: false)
    /// Transparency of deleted messages, percent 0…80.
    public static let transparency = PGSetting<Double>("antiDelete.transparency", default: 45.0)
    /// Previous versions are shown under the text (otherwise only in «История правок»).
    public static let editHistoryInline = PGSetting<Bool>("antiDelete.editHistoryInline", default: false)
    /// Transparency of the previous versions shown under the text, percent 0…80.
    public static let versionsTransparency = PGSetting<Double>("antiDelete.versionsTransparency", default: 45.0)
    /// «Изменить локально» in the message menu.
    public static let localEdit = PGSetting<Bool>("antiDelete.localEdit", default: false)
    /// `PGAntiDeleteRetention` raw value.
    public static let autoClear = PGSetting<String>("antiDelete.autoClear", default: PGAntiDeleteRetention.never.rawValue)

    /// «Удалённые сообщения» stands in Telegram's Settings, under the «PureGram» entry.
    public static let showsFeedInSettings = PGSetting<Bool>("antiDelete.showsFeedInSettings", default: true)

    // MARK: What «Удалённые сообщения» shows (PGDeletedFeedFilter). It only hides: nothing is deleted.

    public static let feedShowsPrivate = PGSetting<Bool>("antiDelete.feedShowsPrivate", default: true)
    public static let feedShowsGroups = PGSetting<Bool>("antiDelete.feedShowsGroups", default: true)
    public static let feedShowsChannels = PGSetting<Bool>("antiDelete.feedShowsChannels", default: true)
    public static let feedShowsBots = PGSetting<Bool>("antiDelete.feedShowsBots", default: true)
    public static let feedShowsSecret = PGSetting<Bool>("antiDelete.feedShowsSecret", default: true)
    public static let feedShowsMuted = PGSetting<Bool>("antiDelete.feedShowsMuted", default: true)
    public static let feedShowsArchived = PGSetting<Bool>("antiDelete.feedShowsArchived", default: true)
    /// Private and secret chats with people who are not in the contacts.
    public static let feedShowsNonContacts = PGSetting<Bool>("antiDelete.feedShowsNonContacts", default: true)
    /// When not empty, only these chats are shown.
    public static let feedOnlyPeers = PGAccountSetting<Set<PGPeerKey>>("antiDelete.feedOnlyPeers", default: [])
    public static let feedHiddenPeers = PGAccountSetting<Set<PGPeerKey>>("antiDelete.feedHiddenPeers", default: [])
    /// `PGDeletedFeedSender` raw value.
    public static let feedSender = PGSetting<String>("antiDelete.feedSender", default: PGDeletedFeedSender.everyone.rawValue)
    /// `PGDeletedFeedPeriod` raw value.
    public static let feedPeriod = PGSetting<String>("antiDelete.feedPeriod", default: PGDeletedFeedPeriod.all.rawValue)
    /// `PGDeletedFeedSort` raw value.
    public static let feedSort = PGSetting<String>("antiDelete.feedSort", default: PGDeletedFeedSort.deletion.rawValue)
    /// The newest at the bottom, where the screen opens.
    public static let feedNewestFirst = PGSetting<Bool>("antiDelete.feedNewestFirst", default: true)

    private static let feedShowsText = PGSetting<Bool>("antiDelete.feedShowsText", default: true)
    private static let feedShowsPhotos = PGSetting<Bool>("antiDelete.feedShowsPhotos", default: true)
    private static let feedShowsVideos = PGSetting<Bool>("antiDelete.feedShowsVideos", default: true)
    private static let feedShowsRounds = PGSetting<Bool>("antiDelete.feedShowsRounds", default: true)
    private static let feedShowsVoice = PGSetting<Bool>("antiDelete.feedShowsVoice", default: true)
    private static let feedShowsFiles = PGSetting<Bool>("antiDelete.feedShowsFiles", default: true)
    private static let feedShowsStickers = PGSetting<Bool>("antiDelete.feedShowsStickers", default: true)
    private static let feedShowsService = PGSetting<Bool>("antiDelete.feedShowsService", default: true)
    private static let feedShowsOther = PGSetting<Bool>("antiDelete.feedShowsOther", default: true)

    public static func feedShows(_ kind: PGDeletedFeedChatKind) -> PGSetting<Bool> {
        switch kind {
        case .privateChat:
            return PGAntiDeleteSettings.feedShowsPrivate
        case .group:
            return PGAntiDeleteSettings.feedShowsGroups
        case .channel:
            return PGAntiDeleteSettings.feedShowsChannels
        case .bot:
            return PGAntiDeleteSettings.feedShowsBots
        case .secretChat:
            return PGAntiDeleteSettings.feedShowsSecret
        }
    }

    public static func feedShows(_ kind: PGDeletedFeedMessageKind) -> PGSetting<Bool> {
        switch kind {
        case .text:
            return PGAntiDeleteSettings.feedShowsText
        case .photo:
            return PGAntiDeleteSettings.feedShowsPhotos
        case .video:
            return PGAntiDeleteSettings.feedShowsVideos
        case .round:
            return PGAntiDeleteSettings.feedShowsRounds
        case .voice:
            return PGAntiDeleteSettings.feedShowsVoice
        case .file:
            return PGAntiDeleteSettings.feedShowsFiles
        case .sticker:
            return PGAntiDeleteSettings.feedShowsStickers
        case .service:
            return PGAntiDeleteSettings.feedShowsService
        case .other:
            return PGAntiDeleteSettings.feedShowsOther
        }
    }

    /// The filters and the order as they are set now.
    public static func feedFilter(account: PGAccountID) -> PGDeletedFeedFilter {
        return PGDeletedFeedFilter(
            chatKinds: Set(PGDeletedFeedChatKind.allCases.filter { PGAntiDeleteSettings.feedShows($0).value }),
            showsMuted: PGAntiDeleteSettings.feedShowsMuted.value,
            showsArchived: PGAntiDeleteSettings.feedShowsArchived.value,
            showsNonContacts: PGAntiDeleteSettings.feedShowsNonContacts.value,
            onlyPeers: PGAntiDeleteSettings.feedOnlyPeers.value(for: account),
            hiddenPeers: PGAntiDeleteSettings.feedHiddenPeers.value(for: account),
            sender: PGDeletedFeedSender(rawValue: PGAntiDeleteSettings.feedSender.value) ?? .everyone,
            period: PGDeletedFeedPeriod(rawValue: PGAntiDeleteSettings.feedPeriod.value) ?? .all,
            messageKinds: Set(PGDeletedFeedMessageKind.allCases.filter { PGAntiDeleteSettings.feedShows($0).value }),
            sort: PGDeletedFeedSort(rawValue: PGAntiDeleteSettings.feedSort.value) ?? .deletion,
            newestFirst: PGAntiDeleteSettings.feedNewestFirst.value
        )
    }

    /// Everything is shown again; the order stays.
    public static func resetFeedFilter(account: PGAccountID) {
        for kind in PGDeletedFeedChatKind.allCases {
            PGAntiDeleteSettings.feedShows(kind).set(true)
        }
        for kind in PGDeletedFeedMessageKind.allCases {
            PGAntiDeleteSettings.feedShows(kind).set(true)
        }
        PGAntiDeleteSettings.feedShowsMuted.set(true)
        PGAntiDeleteSettings.feedShowsArchived.set(true)
        PGAntiDeleteSettings.feedShowsNonContacts.set(true)
        PGAntiDeleteSettings.feedSender.set(PGDeletedFeedSender.everyone.rawValue)
        PGAntiDeleteSettings.feedPeriod.set(PGDeletedFeedPeriod.all.rawValue)
        PGAntiDeleteSettings.feedOnlyPeers.set([], for: account)
        PGAntiDeleteSettings.feedHiddenPeers.set([], for: account)
    }

    public static let transparencyRange: ClosedRange<Double> = 0.0 ... 80.0

    static func declare() {
        let _ = PGAntiDeleteSettings.enabled
        let _ = PGAntiDeleteSettings.keepOwn
        let _ = PGAntiDeleteSettings.keepSelfDestructing
        let _ = PGAntiDeleteSettings.secretChats
        let _ = PGAntiDeleteSettings.editHistory
        let _ = PGAntiDeleteSettings.excludeGroups
        let _ = PGAntiDeleteSettings.excludeBots
        let _ = PGAntiDeleteSettings.excludeChannels
        let _ = PGAntiDeleteSettings.editsInExclusions
        let _ = PGAntiDeleteSettings.excludedPeers
        let _ = PGAntiDeleteSettings.excludedFolders
        let _ = PGAntiDeleteSettings.excludedFolderPeers
        let _ = PGAntiDeleteSettings.keepMedia
        let _ = PGAntiDeleteSettings.transparency
        let _ = PGAntiDeleteSettings.editHistoryInline
        let _ = PGAntiDeleteSettings.versionsTransparency
        let _ = PGAntiDeleteSettings.localEdit
        let _ = PGAntiDeleteSettings.autoClear
        let _ = PGAntiDeleteSettings.showsFeedInSettings
        for kind in PGDeletedFeedChatKind.allCases {
            let _ = PGAntiDeleteSettings.feedShows(kind)
        }
        for kind in PGDeletedFeedMessageKind.allCases {
            let _ = PGAntiDeleteSettings.feedShows(kind)
        }
        let _ = PGAntiDeleteSettings.feedShowsMuted
        let _ = PGAntiDeleteSettings.feedShowsArchived
        let _ = PGAntiDeleteSettings.feedShowsNonContacts
        let _ = PGAntiDeleteSettings.feedOnlyPeers
        let _ = PGAntiDeleteSettings.feedHiddenPeers
        let _ = PGAntiDeleteSettings.feedSender
        let _ = PGAntiDeleteSettings.feedPeriod
        let _ = PGAntiDeleteSettings.feedSort
        let _ = PGAntiDeleteSettings.feedNewestFirst
        let _ = PGBookmarkSettings.enabled
    }

    /// Alpha of a deleted message from the transparency percent (clamped like the slider).
    public static func alpha(forTransparency value: Double) -> CGFloat {
        let clamped = min(PGAntiDeleteSettings.transparencyRange.upperBound, max(PGAntiDeleteSettings.transparencyRange.lowerBound, value))
        return CGFloat(1.0 - clamped / 100.0)
    }
}

public enum PGBookmarkSettings {
    /// «Закладка» in the message menu, the marker on the bubble and the row under the chat search.
    public static let enabled = PGSetting<Bool>("bookmarks.enabled", default: false)
}
