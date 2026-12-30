import CryptoKit
import Foundation

// Who uses PureGram, as `server/stats` keeps it: a user is in the list while at least one of their sessions
// belongs to PureGram. Android's `org.puregram.badge.Registry` does the same.

/// The code that stands for a user in the list.
func pgNickBadgeCode(_ userId: Int64) -> UInt64 {
    return SHA256.hash(data: Data("puregram-user:\(userId)".utf8)).prefix(8).reduce(0) { $0 << 8 | UInt64($1) }
}

/// The codes of `GET /v1/badges`; nil when `data` is not such a list.
func pgParseNickBadgeUsers(_ data: Data) -> Set<UInt64>? {
    struct File: Decodable {
        let version: Int
        let users: String
    }
    guard let file = try? JSONDecoder().decode(File.self, from: data), file.version == 1, let bytes = Data(base64Encoded: file.users), bytes.count % 8 == 0 else {
        return nil
    }
    var codes = Set<UInt64>(minimumCapacity: bytes.count / 8)
    var code: UInt64 = 0
    for (index, byte) in bytes.enumerated() {
        code = code << 8 | UInt64(byte)
        if index % 8 == 7 {
            codes.insert(code)
        }
    }
    return codes
}

/// PureGram's sessions on this device: each account has a random number, which is all that ties its reports together.
struct PGNickBadgeSessions: Codable, Equatable {
    struct Session: Codable, Equatable {
        let id: String
        var sent: Double?
    }

    struct Report: Equatable {
        let userId: String
        let sessionId: String
        let isLeaving: Bool

        var body: Data? {
            guard let id = Int64(self.userId) else {
                return nil
            }
            return try? JSONEncoder().encode(["user": String(format: "%016llx", pgNickBadgeCode(id)), "session": self.sessionId, "state": self.isLeaving ? "left" : "here"])
        }
    }

    enum Answer {
        case accepted
        /// The number belongs to somebody else.
        case taken
    }

    static let renewal: Double = 24.0 * 60.0 * 60.0

    private(set) var sessions: [String: Session] = [:]

    /// What the server does not know yet; nil when it knows everything.
    mutating func next(userIds: Set<Int64>, now: Double) -> Report? {
        for userId in userIds.sorted().map({ String($0) }) {
            let session = self.sessions[userId] ?? Session(id: PGNickBadgeSessions.makeId(), sent: nil)
            if let sent = session.sent, sent <= now, now - sent < PGNickBadgeSessions.renewal {
                continue
            }
            self.sessions[userId] = session
            return Report(userId: userId, sessionId: session.id, isLeaving: false)
        }
        for (userId, session) in self.sessions.sorted(by: { $0.key < $1.key }) where !userIds.contains(Int64(userId) ?? 0) {
            // The answer may get lost: an account that returns has to be told about again.
            self.sessions[userId]?.sent = nil
            return Report(userId: userId, sessionId: session.id, isLeaving: true)
        }
        return nil
    }

    mutating func finish(_ report: Report, answer: Answer, now: Double) {
        if report.isLeaving || answer == .taken {
            self.sessions[report.userId] = nil
        } else {
            self.sessions[report.userId]?.sent = now
        }
    }

    private static func makeId() -> String {
        return (0 ..< 16).map { _ in String(format: "%02x", UInt8.random(in: 0 ... 255)) }.joined()
    }
}
