import Foundation

// Canonical keys of PureGram. One encoding for the whole project: the account, the whole PeerId
// (namespace + id) and the whole MessageId (peer + namespace + id). Conversions to and from the
// TelegramCore types live in PGCore/Bridge/TelegramCore (`AccountRecordId.pg`, `PeerId.pgKey`,
// `MessageId.pgKey`). `PeerId.toInt64()` is never used as a key.

/// An account, by the raw value of its `AccountRecordId`.
public struct PGAccountID: Hashable, Comparable, Codable, CustomStringConvertible {
    public let rawValue: Int64

    public init(rawValue: Int64) {
        self.rawValue = rawValue
    }

    /// Decimal raw value, the form used as a JSON object key.
    public var stringValue: String {
        return String(self.rawValue)
    }

    public init?(string: String) {
        guard let rawValue = PGKeyParsing.int64(string) else {
            return nil
        }
        self.rawValue = rawValue
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        self.rawValue = try container.decode(Int64.self)
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        try container.encode(self.rawValue)
    }

    public var description: String {
        return "account(\(self.rawValue))"
    }

    public static func <(lhs: PGAccountID, rhs: PGAccountID) -> Bool {
        return lhs.rawValue < rhs.rawValue
    }
}

/// A whole `PeerId`: namespace (0…7, as in Postbox) and id.
public struct PGPeerKey: Hashable, Comparable, Codable, CustomStringConvertible {
    /// `PeerId.Namespace` holds three bits; anything else would crash in Postbox.
    public static let validNamespaces: ClosedRange<Int32> = 0 ... 7

    public let namespace: Int32
    public let id: Int64

    public init?(namespace: Int32, id: Int64) {
        guard PGPeerKey.validNamespaces.contains(namespace) else {
            return nil
        }
        self.namespace = namespace
        self.id = id
    }

    init(uncheckedNamespace namespace: Int32, id: Int64) {
        self.namespace = namespace
        self.id = id
    }

    /// "0:777000" — namespace, colon, id. Canonical: no signs or leading zeros other than "-".
    public var stringValue: String {
        return "\(self.namespace):\(self.id)"
    }

    public init?(string: String) {
        guard let separator = string.firstIndex(of: ":") else {
            return nil
        }
        guard let namespace = PGKeyParsing.int32(string[string.startIndex ..< separator]) else {
            return nil
        }
        guard let id = PGKeyParsing.int64(string[string.index(after: separator)...]) else {
            return nil
        }
        self.init(namespace: namespace, id: id)
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        let string = try container.decode(String.self)
        guard let key = PGPeerKey(string: string) else {
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Invalid peer key")
        }
        self = key
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        try container.encode(self.stringValue)
    }

    public var description: String {
        return self.stringValue
    }

    public static func <(lhs: PGPeerKey, rhs: PGPeerKey) -> Bool {
        if lhs.namespace != rhs.namespace {
            return lhs.namespace < rhs.namespace
        }
        return lhs.id < rhs.id
    }
}

/// A whole `MessageId`: peer, message namespace and id.
public struct PGMessageKey: Hashable, Comparable, Codable, CustomStringConvertible {
    public let peer: PGPeerKey
    public let namespace: Int32
    public let id: Int32

    public init(peer: PGPeerKey, namespace: Int32, id: Int32) {
        self.peer = peer
        self.namespace = namespace
        self.id = id
    }

    /// "0:777000/0:1234" — peer key, slash, message namespace, colon, message id.
    public var stringValue: String {
        return "\(self.peer.stringValue)/\(self.namespace):\(self.id)"
    }

    public init?(string: String) {
        guard let slash = string.firstIndex(of: "/") else {
            return nil
        }
        guard let peer = PGPeerKey(string: String(string[string.startIndex ..< slash])) else {
            return nil
        }
        let message = string[string.index(after: slash)...]
        guard let separator = message.firstIndex(of: ":") else {
            return nil
        }
        guard let namespace = PGKeyParsing.int32(message[message.startIndex ..< separator]) else {
            return nil
        }
        guard let id = PGKeyParsing.int32(message[message.index(after: separator)...]) else {
            return nil
        }
        self.init(peer: peer, namespace: namespace, id: id)
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        let string = try container.decode(String.self)
        guard let key = PGMessageKey(string: string) else {
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Invalid message key")
        }
        self = key
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        try container.encode(self.stringValue)
    }

    public var description: String {
        return self.stringValue
    }

    public static func <(lhs: PGMessageKey, rhs: PGMessageKey) -> Bool {
        if lhs.peer != rhs.peer {
            return lhs.peer < rhs.peer
        }
        if lhs.namespace != rhs.namespace {
            return lhs.namespace < rhs.namespace
        }
        return lhs.id < rhs.id
    }
}

/// Strict decimal parsing: the text must be exactly what `String(value)` prints, so every key has
/// one spelling and string equality is key equality.
enum PGKeyParsing {
    static func int64<S: StringProtocol>(_ text: S) -> Int64? {
        guard let value = Int64(text, radix: 10) else {
            return nil
        }
        guard String(value) == String(text) else {
            return nil
        }
        return value
    }

    static func int32<S: StringProtocol>(_ text: S) -> Int32? {
        guard let value = Int32(text, radix: 10) else {
            return nil
        }
        guard String(value) == String(text) else {
            return nil
        }
        return value
    }
}
