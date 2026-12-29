import Darwin
import Foundation

// The share extension passes what is shared to the app through 127.0.0.1: a copy signed again by its user often has no App Group.

public struct PGShareHandoffItem: Codable, Equatable {
    public enum Kind: String, Codable {
        case audio
        case video
        case gif
        case image
        case file
        case contact
        case text
        case link
    }

    public let kind: Kind
    public let name: String
    public let size: Int64

    public init(kind: Kind, name: String, size: Int64) {
        self.kind = kind
        self.name = name
        self.size = size
    }
}

public struct PGShareHandoffFile: Equatable {
    public let item: PGShareHandoffItem
    public let url: URL

    public init(item: PGShareHandoffItem, url: URL) {
        self.item = item
        self.url = url
    }
}

public struct PGShareHandoffLink: Equatable {
    static let portCount: UInt16 = 4
    static let keyLength = 32
    private static let firstPort: UInt16 = 49152

    let port: UInt16
    let key: Data

    init(port: UInt16, key: Data) {
        self.port = port
        self.key = key
    }

    public static func make() -> PGShareHandoffLink {
        let key = Data((0 ..< PGShareHandoffLink.keyLength).map { _ in UInt8.random(in: UInt8.min ... UInt8.max) })
        return PGShareHandoffLink(port: UInt16.random(in: PGShareHandoffLink.firstPort ... UInt16.max - PGShareHandoffLink.portCount), key: key)
    }

    public init?(url: URL) {
        guard let scheme = url.scheme?.lowercased(), scheme == "puregram" || scheme == "pg", url.host?.lowercased() == "share" else {
            return nil
        }
        let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        guard let port = items.first(where: { $0.name == "port" })?.value.flatMap({ UInt16($0) }), port >= PGShareHandoffLink.firstPort, port <= UInt16.max - PGShareHandoffLink.portCount else {
            return nil
        }
        guard let key = items.first(where: { $0.name == "key" })?.value.flatMap(PGShareHandoffLink.data(hex:)), key.count == PGShareHandoffLink.keyLength else {
            return nil
        }
        self.init(port: port, key: key)
    }

    public var url: URL {
        let hex = self.key.map { String(format: "%02x", $0) }.joined()
        return URL(string: "puregram://share?port=\(self.port)&key=\(hex)")!
    }

    var ports: [UInt16] {
        return (0 ..< PGShareHandoffLink.portCount).map { self.port + $0 }
    }

    var appProof: Data {
        return Data(self.key.prefix(PGShareHandoffLink.keyLength / 2))
    }

    var extensionProof: Data {
        return Data(self.key.suffix(PGShareHandoffLink.keyLength / 2))
    }

    private static func data(hex: String) -> Data? {
        let digits = hex.utf8.map { character -> UInt8? in
            switch character {
            case 48 ... 57:
                return character - 48
            case 97 ... 102:
                return character - 87
            case 65 ... 70:
                return character - 55
            default:
                return nil
            }
        }
        guard digits.count % 2 == 0 else {
            return nil
        }
        var result = Data(capacity: digits.count / 2)
        for index in stride(from: 0, to: digits.count, by: 2) {
            guard let high = digits[index], let low = digits[index + 1] else {
                return nil
            }
            result.append(high << 4 | low)
        }
        return result
    }
}

public enum PGShareHandoffError: Error, Equatable {
    case noAnswer
    case cancelled
    case interrupted
    case storage
}

/// Both calls block until the files are through: call them off the main thread.
public enum PGShareHandoff {
    static let maximumItemCount = 256
    static let maximumTotalSize: Int64 = 8 * 1024 * 1024 * 1024
    private static let maximumManifestSize = 1024 * 1024
    private static let chunkSize = 256 * 1024

    public static func send(_ files: [PGShareHandoffFile], link: PGShareHandoffLink, timeout: Double, isCancelled: () -> Bool) throws {
        guard let manifest = try? JSONEncoder().encode(files.map { $0.item }), manifest.count <= PGShareHandoff.maximumManifestSize else {
            throw PGShareHandoffError.interrupted
        }
        let socket = try PGShareHandoff.connect(link: link, timeout: timeout, isCancelled: isCancelled)
        try socket.write(link.extensionProof)
        try socket.write(PGShareHandoff.encoded(length: UInt32(manifest.count)))
        try socket.write(manifest)
        for file in files {
            guard let handle = try? FileHandle(forReadingFrom: file.url) else {
                throw PGShareHandoffError.storage
            }
            defer {
                try? handle.close()
            }
            var left = file.item.size
            while left > 0 {
                if isCancelled() {
                    throw PGShareHandoffError.cancelled
                }
                let count = Int(min(left, Int64(PGShareHandoff.chunkSize)))
                try autoreleasepool {
                    guard let chunk = (try? handle.read(upToCount: count)) ?? nil, !chunk.isEmpty else {
                        throw PGShareHandoffError.storage
                    }
                    try socket.write(chunk)
                    left -= Int64(chunk.count)
                }
            }
        }
        guard try socket.read(1) == Data([1]) else {
            throw PGShareHandoffError.interrupted
        }
    }

    /// The app's side. The files are written into `directory`, which is created; when the call throws, it is
    /// removed again.
    public static func receive(link: PGShareHandoffLink, directory: URL, timeout: Double, isCancelled: () -> Bool) throws -> [PGShareHandoffFile] {
        let listener = try PGShareHandoff.listen(link: link)
        let socket = try PGShareHandoff.accept(listener, link: link, timeout: timeout, isCancelled: isCancelled)
        do {
            return try PGShareHandoff.readFiles(socket, directory: directory, isCancelled: isCancelled)
        } catch {
            try? FileManager.default.removeItem(at: directory)
            throw error
        }
    }

    private static func readFiles(_ socket: PGLoopbackSocket, directory: URL, isCancelled: () -> Bool) throws -> [PGShareHandoffFile] {
        let length = try socket.read(4).reduce(0) { $0 << 8 | Int($1) }
        guard length > 0, length <= PGShareHandoff.maximumManifestSize else {
            throw PGShareHandoffError.interrupted
        }
        guard let items = try? JSONDecoder().decode([PGShareHandoffItem].self, from: try socket.read(length)), !items.isEmpty, items.count <= PGShareHandoff.maximumItemCount else {
            throw PGShareHandoffError.interrupted
        }
        var totalSize: Int64 = 0
        for item in items {
            guard item.size >= 0, item.size <= PGShareHandoff.maximumTotalSize else {
                throw PGShareHandoffError.interrupted
            }
            totalSize += item.size
        }
        guard totalSize <= PGShareHandoff.maximumTotalSize else {
            throw PGShareHandoffError.interrupted
        }

        var result: [PGShareHandoffFile] = []
        for (index, item) in items.enumerated() {
            let folder = directory.appendingPathComponent("\(index)", isDirectory: true)
            let url = folder.appendingPathComponent(PGShareHandoff.fileName(item.name), isDirectory: false)
            guard (try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)) != nil, FileManager.default.createFile(atPath: url.path, contents: nil), let handle = try? FileHandle(forWritingTo: url) else {
                throw PGShareHandoffError.storage
            }
            defer {
                try? handle.close()
            }
            var left = item.size
            while left > 0 {
                if isCancelled() {
                    throw PGShareHandoffError.cancelled
                }
                try autoreleasepool {
                    let chunk = try socket.readSome(Int(min(left, Int64(PGShareHandoff.chunkSize))))
                    guard (try? handle.write(contentsOf: chunk)) != nil else {
                        throw PGShareHandoffError.storage
                    }
                    left -= Int64(chunk.count)
                }
            }
            result.append(PGShareHandoffFile(item: item, url: url))
        }
        try socket.write(Data([1]))
        return result
    }

    /// The name as a single path component: it comes from another program.
    static func fileName(_ name: String) -> String {
        let forbidden = CharacterSet(charactersIn: "/\\:").union(.controlCharacters).union(.newlines)
        var result = name.components(separatedBy: forbidden).joined(separator: "_")
        while result.hasPrefix(".") {
            result.removeFirst()
        }
        let pathExtension = (result as NSString).pathExtension
        while result.utf8.count > 200 {
            let base = (result as NSString).deletingPathExtension
            if base.count <= 1 || pathExtension.utf8.count > 100 {
                return "file"
            }
            result = String(base.dropLast()) + (pathExtension.isEmpty ? "" : ".\(pathExtension)")
        }
        return result.isEmpty ? "file" : result
    }

    private static func encoded(length: UInt32) -> Data {
        return Data([UInt8(truncatingIfNeeded: length >> 24), UInt8(truncatingIfNeeded: length >> 16), UInt8(truncatingIfNeeded: length >> 8), UInt8(truncatingIfNeeded: length)])
    }

    // MARK: - Meeting

    private static func connect(link: PGShareHandoffLink, timeout: Double, isCancelled: () -> Bool) throws -> PGLoopbackSocket {
        let deadline = ProcessInfo.processInfo.systemUptime + timeout
        repeat {
            for port in link.ports {
                if isCancelled() {
                    throw PGShareHandoffError.cancelled
                }
                guard let socket = PGLoopbackSocket(), socket.connect(port: port) else {
                    continue
                }
                socket.setTimeout(2.0)
                guard (try? socket.read(link.appProof.count)) == link.appProof else {
                    continue
                }
                socket.setTimeout(30.0)
                return socket
            }
            usleep(100_000)
        } while ProcessInfo.processInfo.systemUptime < deadline
        throw PGShareHandoffError.noAnswer
    }

    private static func listen(link: PGShareHandoffLink) throws -> PGLoopbackSocket {
        for port in link.ports {
            if let socket = PGLoopbackSocket(), socket.listen(port: port) {
                return socket
            }
        }
        throw PGShareHandoffError.noAnswer
    }

    private static func accept(_ listener: PGLoopbackSocket, link: PGShareHandoffLink, timeout: Double, isCancelled: () -> Bool) throws -> PGLoopbackSocket {
        let deadline = ProcessInfo.processInfo.systemUptime + timeout
        while ProcessInfo.processInfo.systemUptime < deadline {
            if isCancelled() {
                throw PGShareHandoffError.cancelled
            }
            guard let socket = listener.accept(milliseconds: 200) else {
                continue
            }
            socket.setTimeout(2.0)
            guard (try? socket.write(link.appProof)) != nil, (try? socket.read(link.extensionProof.count)) == link.extensionProof else {
                continue
            }
            socket.setTimeout(30.0)
            return socket
        }
        throw PGShareHandoffError.noAnswer
    }
}

private final class PGLoopbackSocket {
    private let descriptor: Int32

    init?() {
        let descriptor = Darwin.socket(AF_INET, SOCK_STREAM, 0)
        if descriptor < 0 {
            return nil
        }
        self.descriptor = descriptor
        self.prepare()
    }

    private init(accepted descriptor: Int32) {
        self.descriptor = descriptor
        self.prepare()
    }

    deinit {
        Darwin.close(self.descriptor)
    }

    private func prepare() {
        // A broken connection is an error of `write`, not a signal that ends the process.
        var enabled: Int32 = 1
        setsockopt(self.descriptor, SOL_SOCKET, SO_NOSIGPIPE, &enabled, socklen_t(MemoryLayout<Int32>.size))
        let _ = fcntl(self.descriptor, F_SETFD, FD_CLOEXEC)
    }

    func setTimeout(_ seconds: Double) {
        var value = timeval(tv_sec: Int(seconds), tv_usec: 0)
        setsockopt(self.descriptor, SOL_SOCKET, SO_RCVTIMEO, &value, socklen_t(MemoryLayout<timeval>.size))
        setsockopt(self.descriptor, SOL_SOCKET, SO_SNDTIMEO, &value, socklen_t(MemoryLayout<timeval>.size))
    }

    private static func withAddress(port: UInt16, _ body: (UnsafePointer<sockaddr>, socklen_t) -> Int32) -> Int32 {
        var address = sockaddr_in()
        address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        address.sin_family = sa_family_t(AF_INET)
        address.sin_port = port.bigEndian
        address.sin_addr = in_addr(s_addr: UInt32(0x7f000001).bigEndian)
        return withUnsafePointer(to: &address) { pointer in
            return pointer.withMemoryRebound(to: sockaddr.self, capacity: 1) { pointer in
                return body(pointer, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
    }

    func connect(port: UInt16) -> Bool {
        return PGLoopbackSocket.withAddress(port: port) { Darwin.connect(self.descriptor, $0, $1) } == 0
    }

    func listen(port: UInt16) -> Bool {
        guard PGLoopbackSocket.withAddress(port: port, { Darwin.bind(self.descriptor, $0, $1) }) == 0 else {
            return false
        }
        return Darwin.listen(self.descriptor, 4) == 0
    }

    func accept(milliseconds: Int32) -> PGLoopbackSocket? {
        var request = pollfd(fd: self.descriptor, events: Int16(POLLIN), revents: 0)
        guard poll(&request, 1, milliseconds) > 0 else {
            return nil
        }
        let accepted = Darwin.accept(self.descriptor, nil, nil)
        return accepted < 0 ? nil : PGLoopbackSocket(accepted: accepted)
    }

    func write(_ data: Data) throws {
        try data.withUnsafeBytes { (buffer: UnsafeRawBufferPointer) in
            guard let base = buffer.baseAddress else {
                return
            }
            var offset = 0
            while offset < buffer.count {
                let count = Darwin.write(self.descriptor, base + offset, buffer.count - offset)
                if count < 0 && errno == EINTR {
                    continue
                }
                if count <= 0 {
                    throw PGShareHandoffError.interrupted
                }
                offset += count
            }
        }
    }

    func readSome(_ count: Int) throws -> Data {
        var data = Data(count: count)
        while true {
            let result = data.withUnsafeMutableBytes { (buffer: UnsafeMutableRawBufferPointer) -> Int in
                return Darwin.read(self.descriptor, buffer.baseAddress, buffer.count)
            }
            if result < 0 && errno == EINTR {
                continue
            }
            if result <= 0 {
                throw PGShareHandoffError.interrupted
            }
            return data.prefix(result)
        }
    }

    func read(_ count: Int) throws -> Data {
        var data = Data(capacity: count)
        while data.count < count {
            data.append(try self.readSome(count - data.count))
        }
        return data
    }
}
