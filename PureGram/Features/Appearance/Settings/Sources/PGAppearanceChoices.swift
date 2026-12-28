import Foundation

// Choices that replaced pairs and groups of switches (owner: «сжать меню»). Foundation only: host-tested.

/// «Скрывать реакции»: nowhere / in chats / in channels / everywhere.
public enum PGHiddenReactions: String, CaseIterable {
    case off
    case chats
    case channels
    case all

    public var inChats: Bool {
        return self == .chats || self == .all
    }

    public var inChannels: Bool {
        return self == .channels || self == .all
    }

    public init(inChats: Bool, inChannels: Bool) {
        switch (inChats, inChannels) {
        case (true, true):
            self = .all
        case (true, false):
            self = .chats
        case (false, true):
            self = .channels
        case (false, false):
            self = .off
        }
    }
}

/// «Без форматирования»: nowhere / in incoming / in own messages / everywhere.
public enum PGHiddenFormatting: String, CaseIterable {
    case off
    case incoming
    case outgoing
    case all

    public var inIncoming: Bool {
        return self == .incoming || self == .all
    }

    public var inOutgoing: Bool {
        return self == .outgoing || self == .all
    }

    public init(inIncoming: Bool, inOutgoing: Bool) {
        switch (inIncoming, inOutgoing) {
        case (true, true):
            self = .all
        case (true, false):
            self = .incoming
        case (false, true):
            self = .outgoing
        case (false, false):
            self = .off
        }
    }
}

/// «Затемнение краёв»: one kind of band at the top and bottom of chats.
public enum PGEdgeStyle: String, CaseIterable {
    case off
    /// Blur under the header and above the input panel, in chats only.
    case blur
    /// A colored band fading towards the middle, in chats and (unless hidden) the chat list.
    case gradient

    /// The band height in pt and its bounds.
    public static let sizeRange: ClosedRange<Double> = 8.0 ... 160.0
    public static let defaultSize: Double = 80.0
    public static let defaultIntensity: Double = 100.0
}
