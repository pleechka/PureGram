import Foundation
import Postbox
import TelegramCore
import PGCore

/// The parts of ghost mode that can be switched per function and per chat.
public enum PGGhostFunction {
    case readReceipts
    case storyViews
    case online
    case typing
}

/// Why a chat is (or is not) an exception.
public enum PGGhostExceptionSource: Equatable {
    case none
    /// An explicit entry in the chat list of exceptions.
    case explicit(PGGhostException)
    /// «Все каналы» / «Все группы».
    case type
    /// A folder chosen as an exception.
    case folder
    /// The chat's type or folder is an exception, but the chat was pulled back into ghost mode.
    case forced
}

/// Ghost mode resolved for one account. Every answer is computed from the settings snapshot of
/// PGCore (no disk, no UserDefaults, no JSON) plus the in-memory peer kinds, so it may be asked on
/// any queue, inside Postbox transactions included.
public enum PGGhostPolicy {
    /// The master switch (or the schedule, which is about to turn it on).
    public static func isEnabled(_ account: PGAccountID) -> Bool {
        return PGGhostSettings.isEnabled.value(for: account) || PGGhostSchedule.isDue(account)
    }

    /// The switches of the four functions, in the order of the menu.
    private static let functionSwitches: [PGAccountSetting<Bool>] = [PGGhostSettings.hideReadReceipts, PGGhostSettings.hideStoryViews, PGGhostSettings.hideOnline, PGGhostSettings.hideTyping]

    /// Turns ghost mode on or off. Turned on for the first time, with none of its functions chosen yet, it
    /// would hide nothing while the switch says it is on: the four functions come on with it. A choice made
    /// in the menu is never touched.
    public static func setEnabled(_ isEnabled: Bool, account: PGAccountID) {
        if isEnabled && !PGGhostPolicy.functionSwitches.contains(where: { $0.value(for: account) }) {
            for function in PGGhostPolicy.functionSwitches {
                function.set(true, for: account)
            }
        }
        PGGhostSettings.isEnabled.set(isEnabled, for: account)
    }

    private static func functionSwitch(_ function: PGGhostFunction) -> PGAccountSetting<Bool> {
        switch function {
        case .readReceipts:
            return PGGhostSettings.hideReadReceipts
        case .storyViews:
            return PGGhostSettings.hideStoryViews
        case .online:
            return PGGhostSettings.hideOnline
        case .typing:
            return PGGhostSettings.hideTyping
        }
    }

    /// Whether ghost mode would hide the function once it is on (see `setEnabled`).
    private static func isFunctionChosen(_ function: PGGhostFunction, account: PGAccountID) -> Bool {
        return PGGhostPolicy.functionSwitch(function).value(for: account) || !PGGhostPolicy.functionSwitches.contains(where: { $0.value(for: account) })
    }

    /// Whether the function is switched on for the account, regardless of chat.
    public static func isFunctionOn(_ function: PGGhostFunction, account: PGAccountID) -> Bool {
        if PGGhostSettings.isEnabled.value(for: account) {
            return PGGhostPolicy.functionSwitch(function).value(for: account)
        }
        return PGGhostSchedule.isDue(account) && PGGhostPolicy.isFunctionChosen(function, account: account)
    }

    /// «Всегда призрак» is on for the chat; a secret chat follows its user.
    public static func isAlwaysGhost(_ peerId: PeerId, account: PGAccountID) -> Bool {
        let chats = PGGhostSettings.alwaysChats.value(for: account)
        if chats.isEmpty {
            return false
        }
        if chats.contains(peerId.pgKey) {
            return true
        }
        if peerId.namespace == Namespaces.Peer.SecretChat, case let .secretChat(user)? = PGGhostPeerTraits.shared.kind(of: peerId, account: account) {
            return chats.contains(user.pgKey)
        }
        return false
    }

    /// Explicit entry of a chat; a secret chat falls back to its user's entry.
    public static func explicitException(for peerId: PeerId, account: PGAccountID) -> PGGhostException? {
        let exceptions = PGGhostSettings.exceptions.value(for: account)
        if exceptions.isEmpty {
            return nil
        }
        if let exception = exceptions[peerId.pgGhostKey] {
            return exception
        }
        if peerId.namespace == Namespaces.Peer.SecretChat, case let .secretChat(user)? = PGGhostPeerTraits.shared.kind(of: peerId, account: account) {
            return exceptions[user.pgGhostKey]
        }
        return nil
    }

    /// Whether the chat's type or one of its folders is an exception.
    public static func isExceptedByTypeOrFolder(_ peerId: PeerId, account: PGAccountID) -> (byType: Bool, byFolder: Bool) {
        let allChannels = PGGhostSettings.exceptAllChannels.value(for: account)
        let allGroups = PGGhostSettings.exceptAllGroups.value(for: account)
        let folders = PGGhostSettings.exceptFolders.value(for: account)
        if !allChannels && !allGroups && folders.isEmpty {
            return (false, false)
        }
        let kind = PGGhostPeerTraits.shared.kind(of: peerId, account: account)
        var byType = false
        if let kind = kind {
            switch kind {
            case .channel:
                byType = allChannels
            case .basicGroup, .supergroup:
                byType = allGroups
            default:
                break
            }
        }
        let byFolder = PGGhostPeerTraits.shared.isInFolders(folders, peerId: peerId, kind: kind, account: account)
        return (byType, byFolder)
    }

    public static func exceptionSource(for peerId: PeerId, account: PGAccountID) -> PGGhostExceptionSource {
        let explicit = PGGhostPolicy.explicitException(for: peerId, account: account)
        if let explicit = explicit, explicit.kind == .exclude {
            return .explicit(explicit)
        }
        let (byType, byFolder) = PGGhostPolicy.isExceptedByTypeOrFolder(peerId, account: account)
        if !byType && !byFolder {
            return .none
        }
        if explicit?.kind == .include {
            return .forced
        }
        return byType ? .type : .folder
    }

    /// The exception that applies to the chat, nil when ghost mode applies in full.
    public static func effectiveException(for peerId: PeerId, account: PGAccountID) -> PGGhostException? {
        switch PGGhostPolicy.exceptionSource(for: peerId, account: account) {
        case .none, .forced:
            return nil
        case let .explicit(exception):
            return exception
        case .type, .folder:
            return .fullExclusion
        }
    }

    /// Whether ghost mode keeps `function` from the chat (`peerId == nil`: "any chat", i.e. the
    /// function itself).
    public static func hides(_ function: PGGhostFunction, peerId: PeerId?, account: PGAccountID) -> Bool {
        if let peerId = peerId, PGGhostPolicy.isAlwaysGhost(peerId, account: account) {
            return PGGhostPolicy.isFunctionChosen(function, account: account)
        }
        if !PGGhostPolicy.isFunctionOn(function, account: account) {
            return false
        }
        guard let peerId = peerId else {
            return true
        }
        guard let exception = PGGhostPolicy.effectiveException(for: peerId, account: account) else {
            return true
        }
        switch function {
        case .readReceipts:
            return !exception.readMessages
        case .storyViews:
            return !exception.readStories
        case .online:
            return !exception.showOnline
        case .typing:
            return !exception.showTyping
        }
    }

    /// Statuses still sent in the chat while «печатает» is hidden there.
    public static func shownActivities(for peerId: PeerId, account: PGAccountID) -> Set<PGGhostActivityKind> {
        if let exception = PGGhostPolicy.effectiveException(for: peerId, account: account), let own = exception.ownShownActivities {
            return Set(own)
        }
        var result = Set<PGGhostActivityKind>()
        for kind in PGGhostActivityKind.allCases where PGGhostSettings.shownActivity(kind).value(for: account) {
            result.insert(kind)
        }
        return result
    }

    /// «Читать при действиях» for the chat: the exception's own value, else the global switch. Only
    /// meaningful while ghost mode keeps read receipts there.
    public static func readsOnAction(in peerId: PeerId, account: PGAccountID) -> Bool {
        if let exception = PGGhostPolicy.effectiveException(for: peerId, account: account), let value = exception.readOnAction {
            return value
        }
        return PGGhostSettings.readOnAction.value(for: account)
    }
}

/// Send delay («Отложенная отправка»): the one decision every path uses — the stored sends and the
/// standalone senders (share extension, quick forward, Siri) ask the same `PGOutgoingHooks.sendDelay`.
public enum PGSendDelayPolicy {
    /// nil = send now. One delay for text and media. `peer` is the chat as stored (asked inside the
    /// transaction); only when Postbox does not know it does the peer kind cache decide «bot».
    public static func scheduleTime(account: PGAccountID, accountPeerId: PeerId, peerId: PeerId, peer: Peer?, serverTime: Double) -> Int32? {
        if !PGGhostSettings.sendDelayEnabled.value(for: account) {
            return nil
        }
        // «Избранное» is a notebook: a scheduled message there is a reminder, not a hidden send.
        if peerId == accountPeerId {
            return nil
        }
        // Secret chats can not schedule; bots refuse scheduled messages (SCHEDULE_BOT_NOT_ALLOWED).
        if peerId.namespace == Namespaces.Peer.SecretChat {
            return nil
        }
        if let peer {
            if let user = peer as? TelegramUser, user.botInfo != nil {
                return nil
            }
        } else if PGGhostPeerTraits.shared.isBot(peerId, account: account) {
            return nil
        }
        // The server sends at once anything scheduled less than ~10 s ahead: the range keeps a margin.
        let delay = PGSendDelaySeconds.clamped(PGGhostSettings.sendDelaySeconds.value(for: account))
        return Int32(serverTime + delay)
    }

    /// Whether a batch must go out as is: already scheduled, paid, or self-destructing. `attributes`
    /// — of every message of the batch.
    public static func mustSendImmediately(_ attributes: [[MessageAttribute]]) -> Bool {
        for messageAttributes in attributes {
            for attribute in messageAttributes {
                if attribute is OutgoingScheduleInfoMessageAttribute {
                    return true
                }
                if attribute is PaidStarsMessageAttribute {
                    return true
                }
                if let attribute = attribute as? AutoremoveTimeoutMessageAttribute, attribute.timeout == viewOnceTimeout {
                    return true
                }
                if let attribute = attribute as? AutoclearTimeoutMessageAttribute, attribute.timeout == viewOnceTimeout {
                    return true
                }
            }
        }
        return false
    }
}
