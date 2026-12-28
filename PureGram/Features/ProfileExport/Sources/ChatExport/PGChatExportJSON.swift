import Foundation
import Postbox
import TelegramCore

// `result.json` in Telegram Desktop's format, written as a stream: the file only ever grows by
// committed pages, and a resumed job first cuts it back to the last committed length. Nothing of
// the history is held in memory beyond one page.

/// Appends to one file; can cut it back to a committed length.
final class PGChatExportStream {
    private let handle: FileHandle

    /// Opens (creating if needed) and truncates the file to `length`.
    init(url: URL, length: UInt64) throws {
        if !FileManager.default.fileExists(atPath: url.path) {
            FileManager.default.createFile(atPath: url.path, contents: nil, attributes: nil)
        }
        self.handle = try FileHandle(forWritingTo: url)
        try self.handle.truncate(atOffset: length)
        try self.handle.seekToEnd()
    }

    func append(_ text: String) throws {
        try self.handle.write(contentsOf: Data(text.utf8))
    }

    /// Flushes to disk and returns the length now committed.
    func commit() throws -> UInt64 {
        try self.handle.synchronize()
        return try self.handle.offset()
    }

    func close() {
        try? self.handle.close()
    }
}

enum PGChatExportJSON {
    /// Telegram Desktop's placeholders for files that are not in the export.
    static let notIncluded = "(File not included. Change data exporting settings to download.)"
    static let tooLarge = "(File exceeds maximum size. Change data exporting settings to download.)"
    static let unavailable = "(File unavailable, please try again later)"

    static func string(_ value: String) -> String {
        return PGChatExportEscape.json(value)
    }

    /// `{"name":…,"type":…,"id":…,"messages":[` — the start of a chat object.
    static func chatHeader(name: String, type: String, peerId: PeerId) -> String {
        return "{\"name\":\(PGChatExportJSON.string(name)),\"type\":\(PGChatExportJSON.string(type)),\"id\":\(peerId.id._internalGetInt64Value()),\"messages\":["
    }

    static let chatFooter = "\n]}"

    private static func mediaPath(_ media: PGChatExportMedia, chatDirectory: String) -> String {
        switch media.state {
        case let .saved(path):
            return chatDirectory.isEmpty ? path : chatDirectory + "/" + path
        case .notIncluded:
            return PGChatExportJSON.notIncluded
        case .tooLarge:
            return PGChatExportJSON.tooLarge
        case .unavailable, .pending:
            return PGChatExportJSON.unavailable
        }
    }

    /// One message object. `chatDirectory` prefixes file paths (paths are relative to the export root).
    static func message(_ item: PGChatExportItem, chatDirectory: String, format: PGChatExportFormat) -> String {
        var fields: [String] = []
        fields.append("\"id\":\(item.index.id.id)")
        fields.append("\"type\":\(item.isService ? "\"service\"" : "\"message\"")")
        fields.append("\"date\":\(PGChatExportJSON.string(format.iso(item.timestamp)))")
        fields.append("\"date_unixtime\":\(PGChatExportJSON.string("\(item.timestamp)"))")
        if let edited = item.editedTimestamp {
            fields.append("\"edited\":\(PGChatExportJSON.string(format.iso(edited)))")
            fields.append("\"edited_unixtime\":\(PGChatExportJSON.string("\(edited)"))")
        }
        if item.isService {
            fields.append("\"actor\":\(PGChatExportJSON.string(item.authorName))")
            if let authorId = item.authorId {
                fields.append("\"actor_id\":\(PGChatExportJSON.string(authorId))")
            }
            fields.append("\"action\":\"other\"")
            fields.append(PGChatExportText.jsonFields(text: item.serviceText ?? "", entities: []))
            return "{" + fields.joined(separator: ",") + "}"
        }
        fields.append("\"from\":\(PGChatExportJSON.string(item.authorName))")
        if let authorId = item.authorId {
            fields.append("\"from_id\":\(PGChatExportJSON.string(authorId))")
        }
        if let forwardedFrom = item.forwardedFrom {
            fields.append("\"forwarded_from\":\(PGChatExportJSON.string(forwardedFrom))")
        }
        if let replyToId = item.replyToId {
            fields.append("\"reply_to_message_id\":\(replyToId)")
        }
        if let media = item.media {
            let path = PGChatExportJSON.mediaPath(media, chatDirectory: chatDirectory)
            if media.kind == .photo {
                fields.append("\"photo\":\(PGChatExportJSON.string(path))")
                if let size = media.size {
                    fields.append("\"photo_file_size\":\(size)")
                }
            } else {
                fields.append("\"file\":\(PGChatExportJSON.string(path))")
                if let fileName = media.fileName {
                    fields.append("\"file_name\":\(PGChatExportJSON.string(fileName))")
                }
                if let size = media.size {
                    fields.append("\"file_size\":\(size)")
                }
                if let mediaType = media.kind.jsonMediaType {
                    fields.append("\"media_type\":\(PGChatExportJSON.string(mediaType))")
                }
                if let stickerEmoji = media.stickerEmoji {
                    fields.append("\"sticker_emoji\":\(PGChatExportJSON.string(stickerEmoji))")
                }
                if let mimeType = media.mimeType {
                    fields.append("\"mime_type\":\(PGChatExportJSON.string(mimeType))")
                }
                if let duration = media.duration {
                    fields.append("\"duration_seconds\":\(duration)")
                }
            }
            if let width = media.width, let height = media.height {
                fields.append("\"width\":\(width)")
                fields.append("\"height\":\(height)")
            }
        }
        if let contact = item.contact {
            fields.append("\"contact_information\":{\"first_name\":\(PGChatExportJSON.string(contact.firstName)),\"last_name\":\(PGChatExportJSON.string(contact.lastName)),\"phone_number\":\(PGChatExportJSON.string(contact.phone))}")
        }
        if let location = item.location {
            fields.append("\"location_information\":{\"latitude\":\(location.latitude),\"longitude\":\(location.longitude)}")
            if let title = location.title {
                fields.append("\"place_name\":\(PGChatExportJSON.string(title))")
            }
        }
        if let poll = item.poll {
            let answers = poll.answers.map { answer in
                return "{\"text\":\(PGChatExportJSON.string(answer.text)),\"voters\":\(answer.voters),\"chosen\":\(answer.chosen ? "true" : "false")}"
            }
            fields.append("\"poll\":{\"question\":\(PGChatExportJSON.string(poll.question)),\"closed\":\(poll.isClosed ? "true" : "false"),\"total_voters\":\(poll.totalVoters),\"answers\":[\(answers.joined(separator: ","))]}")
        }
        fields.append(PGChatExportText.jsonFields(text: item.text, entities: item.entities))
        return "{" + fields.joined(separator: ",") + "}"
    }

    /// `{"about":…,"list":[…]}` from prepared objects.
    static func section(about: String, objects: [String]) -> String {
        return "{\"about\":\(PGChatExportJSON.string(about)),\"list\":[" + objects.joined(separator: ",\n") + "]}"
    }

    static func object(_ pairs: [(String, String?)]) -> String {
        var fields: [String] = []
        for (key, value) in pairs {
            if let value = value {
                fields.append("\(PGChatExportJSON.string(key)):\(value)")
            }
        }
        return "{" + fields.joined(separator: ",") + "}"
    }
}
