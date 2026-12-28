import Foundation
import Postbox
import TelegramCore
import PGCore

/// One "what the other side sees you doing" status, one case per `PeerInputActivity` the client
/// actually sends. Raw values are stored in the per-chat lists.
public enum PGGhostActivityKind: String, CaseIterable, Codable {
    case typingText
    case recordingVoice
    case recordingInstantVideo
    case uploadingInstantVideo
    case uploadingVideo
    case uploadingPhoto
    case uploadingFile
    case choosingSticker
    case playingGame
    case speakingInGroupCall
    case interactingWithEmoji
    case seeingEmojiInteraction

    public init(_ activity: PeerInputActivity) {
        switch activity {
        case .typingText:
            self = .typingText
        case .recordingVoice:
            self = .recordingVoice
        case .recordingInstantVideo:
            self = .recordingInstantVideo
        case .uploadingInstantVideo:
            self = .uploadingInstantVideo
        case .uploadingVideo:
            self = .uploadingVideo
        case .uploadingPhoto:
            self = .uploadingPhoto
        case .uploadingFile:
            self = .uploadingFile
        case .choosingSticker:
            self = .choosingSticker
        case .playingGame:
            self = .playingGame
        case .speakingInGroupCall:
            self = .speakingInGroupCall
        case .interactingWithEmoji:
            self = .interactingWithEmoji
        case .seeingEmojiInteraction:
            self = .seeingEmojiInteraction
        }
    }
}

/// Per-chat exception from ghost mode. A `true` field means "this part of ghost mode does not apply
/// in this chat" (the chat sees it as from a normal client).
public struct PGGhostException: PGSettingValue {
    public enum Kind: String, Codable {
        /// The chat is an exception: the fields below say what it sees.
        case exclude
        /// The chat is pulled back into ghost mode although its type or folder is an exception.
        case include
    }

    public var kind: Kind
    public var readMessages: Bool
    public var readStories: Bool
    /// Online while this chat is open on screen.
    public var showOnline: Bool
    /// Every activity status is sent in this chat.
    public var showTyping: Bool
    /// Own list of statuses shown in this chat when `showTyping` is off. nil = the global list.
    public var ownShownActivities: [PGGhostActivityKind]?
    /// nil = as in the global «Читать при действиях».
    public var readOnAction: Bool?

    public init(kind: Kind = .exclude, readMessages: Bool = true, readStories: Bool = true, showOnline: Bool = true, showTyping: Bool = true, ownShownActivities: [PGGhostActivityKind]? = nil, readOnAction: Bool? = nil) {
        self.kind = kind
        self.readMessages = readMessages
        self.readStories = readStories
        self.showOnline = showOnline
        self.showTyping = showTyping
        self.ownShownActivities = ownShownActivities
        self.readOnAction = readOnAction
    }

    /// A chat that is excluded completely (type and folder exceptions behave like this).
    public static let fullExclusion = PGGhostException()

    /// Pulled back into ghost mode.
    public static let forcedGhost = PGGhostException(kind: .include, readMessages: false, readStories: false, showOnline: false, showTyping: false)

    private enum CodingKeys: String, CodingKey {
        case kind = "k"
        case readMessages = "rm"
        case readStories = "rs"
        case showOnline = "on"
        case showTyping = "ty"
        case ownShownActivities = "act"
        case readOnAction = "roa"
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        self.kind = (try? container.decodeIfPresent(Kind.self, forKey: .kind)) ?? .exclude
        self.readMessages = (try? container.decodeIfPresent(Bool.self, forKey: .readMessages)) ?? true
        self.readStories = (try? container.decodeIfPresent(Bool.self, forKey: .readStories)) ?? true
        self.showOnline = (try? container.decodeIfPresent(Bool.self, forKey: .showOnline)) ?? true
        self.showTyping = (try? container.decodeIfPresent(Bool.self, forKey: .showTyping)) ?? true
        if let raw = try? container.decodeIfPresent([String].self, forKey: .ownShownActivities) {
            self.ownShownActivities = raw.compactMap(PGGhostActivityKind.init(rawValue:))
        } else {
            self.ownShownActivities = nil
        }
        self.readOnAction = try? container.decodeIfPresent(Bool.self, forKey: .readOnAction)
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(self.kind, forKey: .kind)
        try container.encode(self.readMessages, forKey: .readMessages)
        try container.encode(self.readStories, forKey: .readStories)
        try container.encode(self.showOnline, forKey: .showOnline)
        try container.encode(self.showTyping, forKey: .showTyping)
        try container.encodeIfPresent(self.ownShownActivities?.map { $0.rawValue }, forKey: .ownShownActivities)
        try container.encodeIfPresent(self.readOnAction, forKey: .readOnAction)
    }
}

/// A read the server has not been told about: the chat (or forum topic) was read on the device up to
/// `maxId` while ghost mode kept the receipt. `date` lets old entries expire.
public struct PGGhostKeptRead: PGSettingValue {
    public var maxId: Int32
    /// Secret chats are read by date (`messages.readEncryptedHistory`), not by id.
    public var maxTimestamp: Int32
    public var date: Int32

    public init(maxId: Int32, maxTimestamp: Int32, date: Int32) {
        self.maxId = maxId
        self.maxTimestamp = maxTimestamp
        self.date = date
    }

    private enum CodingKeys: String, CodingKey {
        case maxId = "m"
        case maxTimestamp = "t"
        case date = "d"
    }
}

/// Undo record of «Подглядеть онлайн»: what was changed in the "Last seen" privacy rule, written
/// before the change and removed after the rule is restored (survives a killed process).
public struct PGGhostPeekRestore: PGSettingValue {
    public var peer: PGPeerKey
    /// The peer was added to the "always share" list by peek.
    public var addedToAllowed: Bool
    /// The peer was taken out of the "never share" list by peek.
    public var removedFromDisallowed: Bool
    public var date: Int32

    public init(peer: PGPeerKey, addedToAllowed: Bool, removedFromDisallowed: Bool, date: Int32) {
        self.peer = peer
        self.addedToAllowed = addedToAllowed
        self.removedFromDisallowed = removedFromDisallowed
        self.date = date
    }
}

/// Every setting of the ghost-mode zone (W2-1), declared once. Account scope: ghost mode, exceptions,
/// send delay and "always online" belong to an account; the traces are global.
public enum PGGhostSettings {
    // MARK: Ghost mode (read by the policy, also in the extensions)

    public static let isEnabled = PGAccountSetting<Bool>("ghostMode.isEnabled", default: false, flags: [.extensions])
    public static let hideReadReceipts = PGAccountSetting<Bool>("ghostMode.hideReadReceipts", default: false, flags: [.extensions])
    public static let hideStoryViews = PGAccountSetting<Bool>("ghostMode.hideStoryViews", default: false, flags: [.extensions])
    public static let hideOnline = PGAccountSetting<Bool>("ghostMode.hideOnline", default: false, flags: [.extensions])
    public static let hideTyping = PGAccountSetting<Bool>("ghostMode.hideTyping", default: false, flags: [.extensions])
    public static let readOnAction = PGAccountSetting<Bool>("ghostMode.readOnAction", default: false, flags: [.extensions])

    /// Statuses still sent while «Не отправлять «печатает»» is on. One switch per status.
    public static let shownActivities: [PGGhostActivityKind: PGAccountSetting<Bool>] = {
        var result: [PGGhostActivityKind: PGAccountSetting<Bool>] = [:]
        for kind in PGGhostActivityKind.allCases {
            result[kind] = PGAccountSetting<Bool>("ghostMode.activityShown.\(kind.rawValue)", default: false, flags: [.extensions])
        }
        return result
    }()

    // MARK: Exceptions

    /// `PGPeerKey.stringValue` → exception.
    public static let exceptions = PGAccountSetting<[String: PGGhostException]>("ghostMode.exceptions", default: [:], flags: [.extensions])
    public static let exceptAllChannels = PGAccountSetting<Bool>("ghostMode.exceptAllChannels", default: false, flags: [.extensions])
    public static let exceptAllGroups = PGAccountSetting<Bool>("ghostMode.exceptAllGroups", default: false, flags: [.extensions])
    public static let exceptFolders = PGAccountSetting<Set<Int32>>("ghostMode.exceptFolders", default: [], flags: [.extensions])

    /// «Всегда призрак»: chats ghost mode applies to even while it is off.
    public static let alwaysChats = PGAccountSetting<Set<PGPeerKey>>("ghostMode.alwaysChats", default: [], flags: [.extensions])

    // MARK: Schedule

    public static let scheduleByTime = PGAccountSetting<Bool>("ghostMode.scheduleByTime", default: false, flags: [.extensions])
    /// Minutes after midnight.
    public static let scheduleFrom = PGAccountSetting<Int>("ghostMode.scheduleFrom", default: PGGhostScheduleWindow.defaultFrom, flags: [.extensions])
    public static let scheduleTo = PGAccountSetting<Int>("ghostMode.scheduleTo", default: PGGhostScheduleWindow.defaultTo, flags: [.extensions])
    /// The weekdays the time starts on, one switch per day (1 = Sunday … 7 = Saturday).
    private static let scheduleDays: [Int: PGAccountSetting<Bool>] = {
        let names = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"]
        var result: [Int: PGAccountSetting<Bool>] = [:]
        for day in PGGhostScheduleWindow.weekdays {
            result[day] = PGAccountSetting<Bool>("ghostMode.scheduleDay.\(names[day - 1])", default: true, flags: [.extensions])
        }
        return result
    }()
    /// The account follows the Focus filter (iOS Settings ▸ Focus ▸ a Focus ▸ Focus Filters ▸ PureGram).
    public static let scheduleByFocus = PGAccountSetting<Bool>("ghostMode.scheduleByFocus", default: true, flags: [.extensions])
    /// Reasons the schedule has already acted on, and whether it is what turned ghost mode on.
    static let scheduleApplied = PGAccountSetting<Set<String>>("ghostMode.scheduleApplied", default: [], flags: [.extensions, .noExport])
    static let scheduleTurnedOn = PGAccountSetting<Bool>("ghostMode.scheduleTurnedOn", default: false, flags: [.extensions, .noExport])
    /// When a Focus with the PureGram filter came on (unix time), 0 = none is on.
    public static let focusSince = PGSetting<Double>("ghostMode.focusSince", default: 0.0, scope: .appGroup, flags: [.extensions, .noExport])

    // MARK: Service state (not exported, not reset)

    /// Reads kept on the device: `<peer>` or `<peer>#<thread>` → entry.
    public static let keptReads = PGAccountSetting<[String: PGGhostKeptRead]>("ghostMode.keptReads", default: [:], flags: [.extensions, .noExport])
    /// What the server is known to have read: same keys → max id.
    public static let serverReads = PGAccountSetting<[String: Int32]>("ghostMode.serverReads", default: [:], flags: [.extensions, .noExport])
    /// «Прочитать локально»: chat → max id read on the device only. A later read past it goes out normally.
    public static let localReads = PGAccountSetting<[String: Int32]>("ghostMode.localReads", default: [:], flags: [.extensions, .noExport])
    public static let peekRestore = PGAccountSetting<PGGhostPeekRestore?>("ghostMode.peekRestore", default: nil, flags: [.noExport])

    // MARK: Other functions of the zone

    public static let alwaysOnline = PGAccountSetting<Bool>("alwaysOnline.isEnabled", default: false)
    public static let hideBlockedMessages = PGAccountSetting<Bool>("ghostMode.hideBlockedMessages", default: false)

    public static let sendDelayEnabled = PGAccountSetting<Bool>("sendDelay.isEnabled", default: false, flags: [.extensions])
    /// One delay for every message (since 2026-10-27; replaced the text and media delays), seconds,
    /// `PGSendDelaySeconds.range`.
    public static let sendDelaySeconds = PGAccountSetting<Double>("sendDelay.seconds", default: PGSendDelaySeconds.defaultValue, flags: [.extensions])

    // MARK: Traces (global)

    /// On by default, as Swiftgram's `confirmCalls` (W6-SGD, owner's decision 2026-10-29).
    public static let confirmCalls = PGSetting<Bool>("ghostMode.confirmCalls", default: true)
    public static let warnBeforeStories = PGSetting<Bool>("ghostMode.warnBeforeStories", default: false)
    /// On by default, as Swiftgram's `hidePhoneInSettings` (W6-SGD).
    public static let hidePhoneInSettings = PGSetting<Bool>("ghostMode.hidePhoneInSettings", default: true)

    /// The ghost-mode switch stands in Telegram's Settings, under the «PureGram» entry.
    public static let showsInSettings = PGSetting<Bool>("ghostMode.showsInSettings", default: true)

    /// Touches every declaration so the registry knows them before export, search and migrations.
    static func declare() {
        let _ = PGGhostSettings.isEnabled
        let _ = PGGhostSettings.hideReadReceipts
        let _ = PGGhostSettings.hideStoryViews
        let _ = PGGhostSettings.hideOnline
        let _ = PGGhostSettings.hideTyping
        let _ = PGGhostSettings.readOnAction
        let _ = PGGhostSettings.shownActivities
        let _ = PGGhostSettings.exceptions
        let _ = PGGhostSettings.exceptAllChannels
        let _ = PGGhostSettings.exceptAllGroups
        let _ = PGGhostSettings.exceptFolders
        let _ = PGGhostSettings.alwaysChats
        let _ = PGGhostSettings.scheduleByTime
        let _ = PGGhostSettings.scheduleFrom
        let _ = PGGhostSettings.scheduleTo
        let _ = PGGhostSettings.scheduleDays
        let _ = PGGhostSettings.scheduleByFocus
        let _ = PGGhostSettings.scheduleApplied
        let _ = PGGhostSettings.scheduleTurnedOn
        let _ = PGGhostSettings.focusSince
        let _ = PGGhostSettings.keptReads
        let _ = PGGhostSettings.serverReads
        let _ = PGGhostSettings.localReads
        let _ = PGGhostSettings.peekRestore
        let _ = PGGhostSettings.alwaysOnline
        let _ = PGGhostSettings.hideBlockedMessages
        let _ = PGGhostSettings.sendDelayEnabled
        let _ = PGGhostSettings.sendDelaySeconds
        let _ = PGGhostSettings.confirmCalls
        let _ = PGGhostSettings.warnBeforeStories
        let _ = PGGhostSettings.hidePhoneInSettings
        let _ = PGGhostSettings.showsInSettings
    }

    /// The switch of one weekday of the schedule (always present: the table holds 1 … 7).
    public static func scheduleDay(_ day: Int) -> PGAccountSetting<Bool> {
        return PGGhostSettings.scheduleDays[day]!
    }

    /// The setting of one status switch (always present: the table holds every case).
    public static func shownActivity(_ kind: PGGhostActivityKind) -> PGAccountSetting<Bool> {
        return PGGhostSettings.shownActivities[kind]!
    }
}

public extension PeerId {
    /// Key of a chat in the ghost-mode tables.
    var pgGhostKey: String {
        return self.pgKey.stringValue
    }

    /// Key of a forum topic / monoforum thread in the read tables.
    func pgGhostReadKey(threadId: Int64?) -> String {
        if let threadId = threadId {
            return "\(self.pgKey.stringValue)#\(threadId)"
        }
        return self.pgKey.stringValue
    }
}
