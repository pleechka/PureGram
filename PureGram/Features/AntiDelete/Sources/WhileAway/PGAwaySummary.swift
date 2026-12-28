import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore
import AccountContext
import PGCore
import PGFeaturesShared

/// «Пока вас не было»: what others deleted, edited or changed in their profiles during one absence.
/// Collected from the anti-delete index and the records of people, so it needs no storage of its own.
struct PGAwaySummary {
    struct Chat {
        /// The person of a secret chat.
        let peer: EnginePeer
        let peerId: PeerId
        let count: Int
        /// The latest message.
        let text: String
    }

    struct Person {
        let peer: EnginePeer
        let changes: [PGPersonChange]
    }

    var deleted: [Chat] = []
    var edited: [Chat] = []
    var people: [Person] = []

    var isEmpty: Bool {
        return self.deleted.isEmpty && self.edited.isEmpty && self.people.isEmpty
    }

    /// «Удалено: 5 · Изменено: 2 · Профили: 1»
    var shortText: String {
        var parts: [String] = []
        if !self.deleted.isEmpty {
            parts.append(PGStrings.Away.Toast.deleted(number: "\(self.deleted.reduce(0, { $0 + $1.count }))"))
        }
        if !self.edited.isEmpty {
            parts.append(PGStrings.Away.Toast.edited(number: "\(self.edited.reduce(0, { $0 + $1.count }))"))
        }
        if !self.people.isEmpty {
            parts.append(PGStrings.Away.Toast.people(number: "\(self.people.count)"))
        }
        return parts.joined(separator: " · ")
    }

    static func collect(_ transaction: Transaction, account: PGAccountID, period: PGAwayPeriod) -> PGAwaySummary {
        var result = PGAwaySummary()
        let globalSettings = pgGlobalNotificationSettings(transaction)
        // The same chats as in «Удалённые сообщения»: what the user hid there is noise here too.
        let filter = PGAntiDeleteSettings.feedFilter(account: account)

        func chats(_ kind: PGAntiDeleteLogKind) -> [Chat] {
            var chats: [Chat] = []
            for (key, summary) in PGAntiDeleteIndexStore.readSummary(transaction, kind: kind).sortedPeers {
                // Newest first.
                if summary.lastTime < period.from {
                    break
                }
                let peerId = PeerId(pgKey: key)
                if PGChatProtection.isProtected(account: account, peerId: peerId) {
                    continue
                }
                let chat = pgDeletedFeedChat(transaction, peerId: peerId, globalSettings: globalSettings)
                if !filter.allows(chat) {
                    continue
                }
                // Channels and bots correct their posts all day.
                if kind == .edited && (chat.kind == .channel || chat.kind == .bot) {
                    continue
                }
                guard let peer = transaction.getPeer(chat.person.map(PeerId.init(pgKey:)) ?? peerId) else {
                    continue
                }
                var count = 0
                var text: String?
                for entry in PGAntiDeleteIndexStore.readLog(transaction, kind: kind, peerId: peerId).entries.reversed() where !entry.isArchiveOnly {
                    if entry.time < period.from {
                        break
                    }
                    // Own messages: the user did it, here or on another device.
                    if entry.time > period.to || entry.isOutgoing {
                        continue
                    }
                    count += 1
                    if text == nil, let message = transaction.getMessage(MessageId(peerId: peerId, namespace: entry.namespace, id: entry.id)) {
                        text = String(pgAntiDeleteText(of: message).replacingOccurrences(of: "\n", with: " ").prefix(80))
                    }
                }
                if count > 0 {
                    chats.append(Chat(peer: EnginePeer(peer), peerId: peerId, count: count, text: text ?? ""))
                }
            }
            return chats
        }
        if PGAwaySettings.showsDeleted.value {
            result.deleted = chats(.deleted)
        }
        if PGAwaySettings.showsEdited.value {
            result.edited = chats(.edited)
        }
        if PGAwaySettings.showsPeople.value {
            for (key, item) in PGPeopleStore.readIndex(transaction).sorted {
                if item.lastTime < period.from {
                    break
                }
                let peerId = PeerId(pgKey: key)
                if PGChatProtection.isProtected(account: account, peerId: peerId) {
                    continue
                }
                let changes = PGPeopleStore.readRecord(transaction, peerId: peerId).summary(from: period.from, to: period.to)
                if !changes.isEmpty, let peer = transaction.getPeer(peerId) {
                    result.people.append(Person(peer: EnginePeer(peer), changes: changes))
                }
            }
        }
        return result
    }
}
