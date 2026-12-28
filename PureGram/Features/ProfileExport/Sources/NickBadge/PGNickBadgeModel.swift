import Foundation

/// Who wears a badge, and which of the two pictures.
enum PGNickBadge: Equatable {
    /// The plain letter: a PureGram user (the accounts of this device, the list's friends).
    case user
    /// The letter cut out of a seal: PureGram's team and official channels.
    case team
}

/// The badge list: `badges.json` in PureGram's repository.
///
///     { "version": 1,
///       "team":    { "users": [], "channels": [6052960112] },
///       "friends": { "users": [], "channels": [] } }
///
/// Numbers are Telegram's own ids of people and channels (without the Bot API's `-100`).
struct PGNickBadgeTable: Equatable {
    private(set) var users: [Int64: PGNickBadge]
    private(set) var channels: [Int64: PGNickBadge]

    /// What is known without the list: PureGram's own channel (t.me/PureGramChannel).
    static let builtIn = PGNickBadgeTable(users: [:], channels: [6052960112: .team])

    /// The list on top of what is built in; nil when `data` is not such a list.
    static func parse(_ data: Data) -> PGNickBadgeTable? {
        guard let file = try? JSONDecoder().decode(File.self, from: data), file.version == 1 else {
            return nil
        }
        var table = PGNickBadgeTable.builtIn
        for (group, badge) in [(file.friends, PGNickBadge.user), (file.team, PGNickBadge.team)] {
            for id in group?.users ?? [] {
                table.users[id] = badge
            }
            for id in group?.channels ?? [] {
                table.channels[id] = badge
            }
        }
        return table
    }

    private struct File: Decodable {
        struct Group: Decodable {
            let users: [Int64]?
            let channels: [Int64]?
        }

        let version: Int
        let team: Group?
        let friends: Group?
    }
}
