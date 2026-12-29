import Foundation

struct PGUsageServer: Equatable {
    let url: URL
    let certificate: String
    let creators: Set<Int64>

    init?(setting: String) {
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

/// Everything that is sent about a device.
struct PGUsagePing: Encodable, Equatable {
    let id: String
    let platform: String
    let build: String
    let os: String
    let device: String
    let lang: String
    let state: String?

    init(id: String, build: String, system: String, device: String, language: String, isLeaving: Bool) {
        let digits = build.filter { $0.isASCII && $0.isNumber }.prefix(8)
        let version = system.filter { $0 == "." || ($0.isASCII && $0.isNumber) }.prefix(12)
        let model = device.filter { $0 == "," || ($0.isASCII && ($0.isLetter || $0.isNumber)) }.prefix(40)
        let code = language.lowercased().prefix(while: { $0.isASCII && $0.isLetter })
        self.id = id
        self.platform = "ios"
        self.build = digits.isEmpty ? "0" : String(digits)
        self.os = version.isEmpty ? "0" : String(version)
        self.device = model.isEmpty ? "iPhone" : String(model)
        self.lang = (2 ... 3).contains(code.count) ? String(code) : "en"
        self.state = isLeaving ? "left" : nil
    }

    static func makeId() -> String {
        return (0 ..< 16).map { _ in String(format: "%02x", UInt8.random(in: 0 ... 255)) }.joined()
    }
}

struct PGUsageReport: Decodable, Equatable {
    struct Peak: Decodable, Equatable {
        let count: Int
        let date: String
    }

    struct Day: Decodable, Equatable {
        let date: String
        let active: Int
        let new: Int
        let peak: Int
    }

    struct Hour: Decodable, Equatable {
        let time: Double
        let peak: Int
    }

    struct Group: Decodable, Equatable {
        let platform: String
        let name: String
        let count: Int
    }

    struct Server: Decodable, Equatable {
        let uptime: Double
        let bytes: Int64
    }

    let time: Double
    let online: Int
    let peak: Peak
    let today: Int
    let week: Int
    let month: Int
    let total: Int
    let newToday: Int
    let newWeek: Int
    let days: [Day]
    let hours: [Hour]
    let builds: [Group]
    let systems: [Group]
    let devices: [Group]
    let languages: [Group]
    let server: Server

    static func decode(_ data: Data) -> PGUsageReport? {
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try? decoder.decode(PGUsageReport.self, from: data)
    }
}

/// The smallest of 1, 2, 5, 10, 20, 50… that is not less than `value`.
func pgUsageScale(_ value: Int) -> Int {
    var step = 1
    while true {
        for factor in [1, 2, 5] where step * factor >= value {
            return step * factor
        }
        step *= 10
    }
}
