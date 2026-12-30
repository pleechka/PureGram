import Foundation

/// Where PureGram's own server is (server/stats) and how it proves itself.
public struct PGUsageServer: Equatable {
    public let url: URL
    public let certificate: String
    public let creators: Set<Int64>

    public init?(setting: String) {
        guard let text = PGUsageServer.text(hex: setting) else {
            return nil
        }
        let parts = text.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 3, let url = URL(string: parts[0]), url.scheme == "https", url.host != nil, parts[1].count == 64 else {
            return nil
        }
        self.url = url
        self.certificate = parts[1].lowercased()
        self.creators = Set(parts[2].split(separator: ",").compactMap { Int64($0) })
    }

    private static func text(hex: String) -> String? {
        let digits = Array(hex.utf8)
        guard !digits.isEmpty, digits.count % 2 == 0 else {
            return nil
        }
        var bytes: [UInt8] = []
        for index in stride(from: 0, to: digits.count, by: 2) {
            guard let byte = UInt8(String(decoding: digits[index ..< index + 2], as: UTF8.self), radix: 16) else {
                return nil
            }
            bytes.append(byte)
        }
        return String(bytes: bytes, encoding: .utf8)
    }
}
