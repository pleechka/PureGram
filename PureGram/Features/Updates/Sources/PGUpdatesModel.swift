import Foundation

/// A version of PureGram announced in `updates.json` of its repository.
struct PGUpdate: Equatable {
    let build: Int
    let version: String
    let url: URL
    private let changes: [String: [String]]

    static func parse(_ data: Data, platform: String) -> PGUpdate? {
        guard let file = try? JSONDecoder().decode(File.self, from: data), file.version == 1 else {
            return nil
        }
        guard let entry = platform == "ios" ? file.ios : file.android, let url = URL(string: entry.url), PGUpdate.isAllowed(url) else {
            return nil
        }
        return PGUpdate(build: entry.build, version: entry.version, url: url, changes: entry.changes ?? [:])
    }

    func changes(languageCode: String) -> [String] {
        return self.changes[languageCode] ?? self.changes["en"] ?? []
    }

    /// The list can only lead to PureGram's channel or to GitHub.
    static func isAllowed(_ url: URL) -> Bool {
        return url.scheme == "https" && url.user == nil && ["t.me", "github.com"].contains(url.host ?? "")
    }

    private struct File: Decodable {
        struct Entry: Decodable {
            let build: Int
            let version: String
            let url: String
            let changes: [String: [String]]?
        }

        let version: Int
        let ios: Entry?
        let android: Entry?
    }
}

/// The offer that was put off with «Позже».
struct PGUpdateReminder: Equatable {
    static let interval: Double = 24.0 * 60.0 * 60.0

    let build: Int
    let date: Double

    static func isDue(_ update: PGUpdate, currentBuild: Int, last: PGUpdateReminder?, now: Double) -> Bool {
        guard update.build > currentBuild else {
            return false
        }
        guard let last, last.build >= update.build, last.date <= now else {
            return true
        }
        return now - last.date >= PGUpdateReminder.interval
    }
}
