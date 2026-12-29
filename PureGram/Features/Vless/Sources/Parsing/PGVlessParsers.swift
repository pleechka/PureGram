import Foundation

// Parsers of what users paste and what panels serve: `vless://`, `vmess://`, `trojan://` and `ss://`
// links, plain or base64 lists of them, Xray JSON configs and sing-box JSON configs. Another protocol
// or a malformed entry is counted as skipped and never fails its neighbours.

public enum PGVlessLinkParser {
    public static func parse(_ string: String) -> PGVlessServer? {
        let trimmed = string.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let separator = trimmed.range(of: "://") else {
            return nil
        }
        switch trimmed[..<separator.lowerBound].lowercased() {
        case "vless":
            return PGVlessLinkParser.parseURL(trimmed, kind: .vless)
        case "trojan":
            return PGVlessLinkParser.parseURL(trimmed, kind: .trojan)
        case "vmess":
            let body = String(trimmed[separator.upperBound...])
            if body.contains("@") {
                return PGVlessLinkParser.parseURL(trimmed, kind: .vmess)
            }
            return PGVlessLinkParser.parseVmess(body)
        case "ss":
            return PGVlessLinkParser.parseShadowsocks(String(trimmed[separator.upperBound...]))
        default:
            return nil
        }
    }

    private static func parseVmess(_ body: String) -> PGVlessServer? {
        let encoded = body.prefix(while: { $0 != "#" && $0 != "?" })
        guard let data = pgVlessDecodeBase64(String(encoded))?.data(using: .utf8), let object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            return nil
        }
        func text(_ key: String) -> String {
            return ((object[key] as? String) ?? (object[key] as? NSNumber)?.stringValue ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        }
        let address = text("add")
        guard !address.isEmpty, let port = Int(text("port")), (1 ... 65535).contains(port), !text("id").isEmpty else {
            return nil
        }
        var server = PGVlessServer(name: text("ps").isEmpty ? address : text("ps"), address: address, port: port, uuid: text("id"))
        server.kind = .vmess
        server.method = pgVlessVmessCipher(text("scy"))
        var query: [String: String] = [
            "type": text("net"), "path": text("path"), "host": text("host"), "security": text("tls"), "sni": text("sni"), "alpn": text("alpn"),
            "fp": text("fp"), "pbk": text("pbk"), "sid": text("sid"), "spx": text("spx"), "pcs": text("pcs")
        ]
        switch text("net").lowercased() {
        case "xhttp", "splithttp":
            query["mode"] = text("type")
        case "", "tcp", "raw":
            query["headertype"] = text("type")
        default:
            break
        }
        guard PGVlessLinkParser.applyStream(query, to: &server) else {
            return nil
        }
        server.assignIdentity()
        return server
    }

    private static func parseShadowsocks(_ string: String) -> PGVlessServer? {
        let (link, name) = PGVlessLinkParser.splitName(string)
        let parts = link.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
        var body = parts[0]
        if !body.contains("@") {
            guard let decoded = pgVlessDecodeBase64(body.hasSuffix("/") ? String(body.dropLast()) : body) else {
                return nil
            }
            body = decoded
        }
        guard let at = body.lastIndex(of: "@") else {
            return nil
        }
        let user = String(body[..<at])
        let plain = user.removingPercentEncoding ?? user
        guard let credentials = plain.contains(":") ? plain : pgVlessDecodeBase64(plain), let colon = credentials.firstIndex(of: ":") else {
            return nil
        }
        guard let (address, port) = PGVlessLinkParser.endpoint(String(body[body.index(after: at)...])) else {
            return nil
        }
        let query = parts.count > 1 ? PGVlessLinkParser.query(parts[1]) : [:]
        if let plugin = query["plugin"], !plugin.isEmpty {
            return nil
        }
        guard var server = pgVlessShadowsocksServer(name: name, address: address, port: port, method: String(credentials[..<colon]), password: String(credentials[credentials.index(after: colon)...])) else {
            return nil
        }
        guard PGVlessLinkParser.applyStream(query, to: &server) else {
            return nil
        }
        server.assignIdentity()
        return server
    }

    private static func endpoint(_ string: String) -> (String, Int)? {
        let trimmed = string.hasSuffix("/") ? String(string.dropLast()) : string
        guard let colon = trimmed.lastIndex(of: ":"), let port = Int(trimmed[trimmed.index(after: colon)...]), (1 ... 65535).contains(port) else {
            return nil
        }
        let address = trimmed[..<colon].trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
        return address.isEmpty ? nil : (address, port)
    }

    private static func query(_ string: String) -> [String: String] {
        let link = "ss://server/?" + string
        let components = URLComponents(string: link) ?? link.addingPercentEncoding(withAllowedCharacters: pgVlessLinkAllowedCharacters).flatMap { URLComponents(string: $0) }
        return PGVlessLinkParser.query(components?.queryItems)
    }

    private static func query(_ items: [URLQueryItem]?) -> [String: String] {
        var result: [String: String] = [:]
        for item in items ?? [] {
            if let value = item.value {
                result[item.name.lowercased()] = value
            }
        }
        return result
    }

    private static func splitName(_ string: String) -> (link: String, name: String) {
        guard let hash = string.firstIndex(of: "#") else {
            return (string, "")
        }
        let raw = String(string[string.index(after: hash)...])
        return (String(string[..<hash]), (raw.removingPercentEncoding ?? raw).trimmingCharacters(in: .whitespacesAndNewlines))
    }

    /// `scheme://user@host:port?params#name`.
    private static func parseURL(_ trimmed: String, kind: PGVlessProtocol) -> PGVlessServer? {
        // Panels put raw names (spaces, emoji flags) after `#`; iOS 15/16 refuse such a URL whole.
        // The name is split off by hand, and a body with stray characters is escaped once.
        let (body, name) = PGVlessLinkParser.splitName(trimmed)
        var parsedComponents = URLComponents(string: body)
        if parsedComponents == nil, let escaped = body.addingPercentEncoding(withAllowedCharacters: pgVlessLinkAllowedCharacters) {
            parsedComponents = URLComponents(string: escaped)
        }
        guard let components = parsedComponents else {
            return nil
        }
        guard var user = components.percentEncodedUser?.removingPercentEncoding, !user.isEmpty else {
            return nil
        }
        if kind == .trojan, let rest = components.percentEncodedPassword?.removingPercentEncoding {
            user += ":" + rest
        }
        guard var host = components.host, !host.isEmpty else {
            return nil
        }
        if host.hasPrefix("[") && host.hasSuffix("]") {
            host = String(host.dropFirst().dropLast())
        }
        guard let port = components.port, (1 ... 65535).contains(port) else {
            return nil
        }
        var query = PGVlessLinkParser.query(components.queryItems)
        if kind == .vless, let encryption = query["encryption"], !encryption.isEmpty, encryption != "none" {
            // VLESS encryption other than "none" is not supported by the bundled config.
            return nil
        }
        var server = PGVlessServer(name: name.isEmpty ? host : name, address: host, port: port, uuid: kind == .trojan ? "" : user)
        switch kind {
        case .vless:
            server.flow = query["flow"] ?? ""
        case .trojan:
            server.kind = kind
            server.password = user
            if (query["security"] ?? "").isEmpty {
                query["security"] = "tls"
            }
        case .vmess, .shadowsocks:
            server.kind = kind
            server.method = pgVlessVmessCipher(query["encryption"] ?? "")
        }
        guard PGVlessLinkParser.applyStream(query, to: &server) else {
            return nil
        }
        server.assignIdentity()
        return server
    }

    /// Transport and security. false: not supported.
    private static func applyStream(_ query: [String: String], to server: inout PGVlessServer) -> Bool {
        switch (query["type"] ?? "tcp").lowercased() {
        case "ws", "websocket":
            server.transport = .ws
        case "grpc", "gun":
            server.transport = .grpc
        case "httpupgrade":
            server.transport = .httpUpgrade
        case "xhttp", "splithttp":
            server.transport = .xhttp
        case "tcp", "raw", "":
            server.transport = .tcp
        default:
            return false
        }
        server.path = query["path"] ?? ""
        server.host = query["host"] ?? ""
        if let serviceName = query["servicename"] {
            server.serviceName = serviceName
        } else if server.transport == .grpc {
            // Some panels put the gRPC service name into `path`.
            server.serviceName = server.path
        }
        server.headerType = query["headertype"] == "http" ? "http" : "none"
        server.mode = query["mode"] ?? ""
        switch (query["security"] ?? "none").lowercased() {
        case "tls":
            server.security = .tls
        case "reality":
            server.security = .reality
        case "none", "":
            server.security = .none
        default:
            return false
        }
        server.serverName = query["sni"] ?? query["peer"] ?? ""
        server.fingerprint = query["fp"] ?? ""
        server.alpn = (query["alpn"] ?? "").split(separator: ",").map { String($0).trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        server.allowInsecure = query["allowinsecure"] == "1" || query["allowinsecure"] == "true" || query["insecure"] == "1"
        server.publicKey = query["pbk"] ?? ""
        server.shortId = query["sid"] ?? ""
        server.spiderX = query["spx"] ?? ""
        server.pinnedCertificate = query["pcs"].flatMap { $0.isEmpty ? nil : $0 }
        return server.security != .reality || !server.publicKey.isEmpty
    }
}

private let pgVlessShadowsocksCiphers: Set<String> = [
    "aes-128-gcm", "aes-256-gcm", "chacha20-poly1305", "chacha20-ietf-poly1305", "xchacha20-poly1305", "xchacha20-ietf-poly1305", "none", "plain",
    "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305"
]

private func pgVlessShadowsocksServer(name: String, address: String, port: Int, method: String, password: String) -> PGVlessServer? {
    let method = method.lowercased()
    guard pgVlessShadowsocksCiphers.contains(method), !password.isEmpty else {
        return nil
    }
    var server = PGVlessServer(name: name.isEmpty ? address : name, address: address, port: port, uuid: "")
    server.kind = .shadowsocks
    server.method = method
    server.password = password
    return server
}

private func pgVlessVmessCipher(_ string: String) -> String {
    let value = string.lowercased()
    return ["aes-128-gcm", "chacha20-poly1305", "none", "zero"].contains(value) ? value : "auto"
}

/// What may stay unescaped in a link body: the query set plus IPv6 brackets and existing escapes.
private let pgVlessLinkAllowedCharacters: CharacterSet = CharacterSet.urlQueryAllowed.union(CharacterSet(charactersIn: "[]%"))

public struct PGVlessParseResult {
    public var servers: [PGVlessServer]
    /// Entries of other protocols and those that could not be read.
    public var skipped: Int

    public init(servers: [PGVlessServer], skipped: Int) {
        self.servers = servers
        self.skipped = skipped
    }
}

public enum PGVlessSubscriptionParser {
    public static func parse(_ data: Data) -> PGVlessParseResult {
        guard let text = String(data: data, encoding: .utf8) else {
            return PGVlessParseResult(servers: [], skipped: 0)
        }
        return PGVlessSubscriptionParser.parse(text: text, allowBase64: true)
    }

    public static func parse(text: String, allowBase64: Bool = true) -> PGVlessParseResult {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return PGVlessParseResult(servers: [], skipped: 0)
        }
        var result: PGVlessParseResult
        if trimmed.hasPrefix("{") || trimmed.hasPrefix("[") {
            result = PGVlessSubscriptionParser.parseJSON(trimmed)
        } else if trimmed.contains("://") {
            result = PGVlessSubscriptionParser.parseLines(trimmed)
        } else if allowBase64, let decoded = pgVlessDecodeBase64(trimmed) {
            result = PGVlessSubscriptionParser.parse(text: decoded, allowBase64: false)
        } else {
            result = PGVlessParseResult(servers: [], skipped: 0)
        }
        result.servers = PGVlessSubscriptionParser.deduplicated(result.servers)
        return result
    }

    private static func parseLines(_ text: String) -> PGVlessParseResult {
        var result = PGVlessParseResult(servers: [], skipped: 0)
        for line in text.split(whereSeparator: { $0 == "\n" || $0 == "\r" }) {
            let entry = line.trimmingCharacters(in: .whitespaces)
            if entry.isEmpty || entry.hasPrefix("#") || entry.hasPrefix("//") {
                continue
            }
            if let server = PGVlessLinkParser.parse(entry) {
                result.servers.append(server)
            } else {
                result.skipped += 1
            }
        }
        return result
    }

    private static func parseJSON(_ text: String) -> PGVlessParseResult {
        guard let data = text.data(using: .utf8), let object = try? JSONSerialization.jsonObject(with: data) else {
            return PGVlessParseResult(servers: [], skipped: 0)
        }
        var configs: [[String: Any]] = []
        if let array = object as? [[String: Any]] {
            configs = array
        } else if let dictionary = object as? [String: Any] {
            configs = [dictionary]
        }
        var result = PGVlessParseResult(servers: [], skipped: 0)
        for config in configs {
            let remarks = (config["remarks"] as? String) ?? ""
            guard let outbounds = config["outbounds"] as? [[String: Any]] else {
                continue
            }
            for outbound in outbounds {
                if let proto = outbound["protocol"] as? String {
                    if let kind = PGVlessProtocol(rawValue: proto) {
                        if let server = PGVlessSubscriptionParser.xrayServer(outbound, kind: kind, remarks: remarks) {
                            result.servers.append(server)
                        } else {
                            result.skipped += 1
                        }
                    } else if !["freedom", "blackhole", "dns", "loopback"].contains(proto) {
                        result.skipped += 1
                    }
                } else if let type = outbound["type"] as? String {
                    if let kind = PGVlessProtocol(rawValue: type) {
                        if let server = PGVlessSubscriptionParser.singBoxServer(outbound, kind: kind) {
                            result.servers.append(server)
                        } else {
                            result.skipped += 1
                        }
                    } else if !["direct", "block", "dns", "selector", "urltest"].contains(type) {
                        result.skipped += 1
                    }
                }
            }
        }
        return result
    }

    private static func xrayServer(_ outbound: [String: Any], kind: PGVlessProtocol, remarks: String) -> PGVlessServer? {
        guard let settings = outbound["settings"] as? [String: Any] else {
            return nil
        }
        var address = settings["address"] as? String
        var port = pgVlessInt(settings["port"])
        var user: [String: Any]? = settings["address"] != nil ? settings : nil
        if let vnext = (settings["vnext"] as? [[String: Any]])?.first {
            address = vnext["address"] as? String
            port = pgVlessInt(vnext["port"])
            user = (vnext["users"] as? [[String: Any]])?.first
        } else if let target = (settings["servers"] as? [[String: Any]])?.first {
            address = target["address"] as? String
            port = pgVlessInt(target["port"])
            user = target
        }
        guard let address, !address.isEmpty, let port, (1 ... 65535).contains(port), let user else {
            return nil
        }
        let tag = (outbound["tag"] as? String) ?? ""
        let name = !remarks.isEmpty ? remarks : (!tag.isEmpty && tag != "proxy" ? tag : address)
        guard var server = PGVlessSubscriptionParser.server(kind: kind, name: name, address: address, port: port, uuid: user["id"], password: user["password"], method: kind == .vmess ? user["security"] : user["method"]) else {
            return nil
        }
        if kind == .vless {
            if let encryption = user["encryption"] as? String, !encryption.isEmpty, encryption != "none" {
                return nil
            }
            server.flow = (user["flow"] as? String) ?? ""
        }
        let stream = (outbound["streamSettings"] as? [String: Any]) ?? [:]
        switch ((stream["network"] as? String) ?? "tcp").lowercased() {
        case "ws", "websocket":
            server.transport = .ws
            let ws = (stream["wsSettings"] as? [String: Any]) ?? [:]
            server.path = (ws["path"] as? String) ?? ""
            server.host = (ws["host"] as? String) ?? ((ws["headers"] as? [String: Any])?["Host"] as? String) ?? ""
        case "grpc", "gun":
            server.transport = .grpc
            server.serviceName = ((stream["grpcSettings"] as? [String: Any])?["serviceName"] as? String) ?? ""
        case "httpupgrade":
            server.transport = .httpUpgrade
            let settings = (stream["httpupgradeSettings"] as? [String: Any]) ?? [:]
            server.path = (settings["path"] as? String) ?? ""
            server.host = (settings["host"] as? String) ?? ""
        case "xhttp", "splithttp":
            server.transport = .xhttp
            let settings = (stream["xhttpSettings"] as? [String: Any]) ?? (stream["splithttpSettings"] as? [String: Any]) ?? [:]
            server.path = (settings["path"] as? String) ?? ""
            server.host = (settings["host"] as? String) ?? ""
            server.mode = (settings["mode"] as? String) ?? ""
        case "tcp", "raw":
            server.transport = .tcp
            let tcp = (stream["tcpSettings"] as? [String: Any]) ?? (stream["rawSettings"] as? [String: Any]) ?? [:]
            if let header = tcp["header"] as? [String: Any], (header["type"] as? String) == "http" {
                server.headerType = "http"
                let request = (header["request"] as? [String: Any]) ?? [:]
                server.path = ((request["path"] as? [String])?.first) ?? ""
                server.host = (((request["headers"] as? [String: Any])?["Host"] as? [String])?.first) ?? ""
            }
        default:
            return nil
        }
        switch ((stream["security"] as? String) ?? "none").lowercased() {
        case "tls":
            server.security = .tls
            let tls = (stream["tlsSettings"] as? [String: Any]) ?? [:]
            server.serverName = (tls["serverName"] as? String) ?? ""
            server.fingerprint = (tls["fingerprint"] as? String) ?? ""
            server.alpn = (tls["alpn"] as? [String]) ?? []
            server.allowInsecure = (tls["allowInsecure"] as? Bool) ?? false
            server.pinnedCertificate = tls["pinnedPeerCertSha256"] as? String
        case "reality":
            server.security = .reality
            let reality = (stream["realitySettings"] as? [String: Any]) ?? [:]
            server.serverName = (reality["serverName"] as? String) ?? ""
            server.fingerprint = (reality["fingerprint"] as? String) ?? ""
            server.publicKey = (reality["publicKey"] as? String) ?? (reality["password"] as? String) ?? ""
            server.shortId = (reality["shortId"] as? String) ?? ""
            server.spiderX = (reality["spiderX"] as? String) ?? ""
            if server.publicKey.isEmpty {
                return nil
            }
        case "none", "":
            server.security = .none
        default:
            return nil
        }
        server.assignIdentity()
        return server
    }

    private static func server(kind: PGVlessProtocol, name: String, address: String, port: Int, uuid: Any?, password: Any?, method: Any?) -> PGVlessServer? {
        let password = (password as? String) ?? ""
        let method = (method as? String) ?? ""
        switch kind {
        case .vless, .vmess:
            guard let uuid = uuid as? String, !uuid.isEmpty else {
                return nil
            }
            var server = PGVlessServer(name: name, address: address, port: port, uuid: uuid)
            if kind == .vmess {
                server.kind = kind
                server.method = pgVlessVmessCipher(method)
            }
            return server
        case .trojan:
            if password.isEmpty {
                return nil
            }
            var server = PGVlessServer(name: name, address: address, port: port, uuid: "")
            server.kind = kind
            server.password = password
            return server
        case .shadowsocks:
            return pgVlessShadowsocksServer(name: name, address: address, port: port, method: method, password: password)
        }
    }

    private static func singBoxServer(_ outbound: [String: Any], kind: PGVlessProtocol) -> PGVlessServer? {
        guard let address = outbound["server"] as? String, !address.isEmpty, let port = pgVlessInt(outbound["server_port"]), (1 ... 65535).contains(port) else {
            return nil
        }
        if let plugin = outbound["plugin"] as? String, !plugin.isEmpty {
            return nil
        }
        let tag = (outbound["tag"] as? String) ?? ""
        guard var server = PGVlessSubscriptionParser.server(kind: kind, name: tag.isEmpty ? address : tag, address: address, port: port, uuid: outbound["uuid"], password: outbound["password"], method: kind == .vmess ? outbound["security"] : outbound["method"]) else {
            return nil
        }
        if kind == .vless {
            server.flow = (outbound["flow"] as? String) ?? ""
        }
        if let transport = outbound["transport"] as? [String: Any] {
            switch ((transport["type"] as? String) ?? "").lowercased() {
            case "ws":
                server.transport = .ws
                server.path = (transport["path"] as? String) ?? ""
                server.host = ((transport["headers"] as? [String: Any])?["Host"] as? String) ?? ""
            case "grpc":
                server.transport = .grpc
                server.serviceName = (transport["service_name"] as? String) ?? ""
            case "httpupgrade":
                server.transport = .httpUpgrade
                server.path = (transport["path"] as? String) ?? ""
                server.host = (transport["host"] as? String) ?? ""
            case "http":
                server.transport = .tcp
                server.headerType = "http"
                server.path = (transport["path"] as? String) ?? ""
                server.host = ((transport["host"] as? [String])?.first) ?? ""
            default:
                return nil
            }
        }
        if let tls = outbound["tls"] as? [String: Any], (tls["enabled"] as? Bool) == true {
            server.serverName = (tls["server_name"] as? String) ?? ""
            server.allowInsecure = (tls["insecure"] as? Bool) ?? false
            server.alpn = (tls["alpn"] as? [String]) ?? []
            if let utls = tls["utls"] as? [String: Any], (utls["enabled"] as? Bool) == true {
                server.fingerprint = (utls["fingerprint"] as? String) ?? ""
            }
            if let reality = tls["reality"] as? [String: Any], (reality["enabled"] as? Bool) == true {
                server.security = .reality
                server.publicKey = (reality["public_key"] as? String) ?? ""
                server.shortId = (reality["short_id"] as? String) ?? ""
                if server.publicKey.isEmpty {
                    return nil
                }
            } else {
                server.security = .tls
            }
        }
        server.assignIdentity()
        return server
    }

    /// Keeps the first of servers with the same identity; names of later copies are dropped.
    private static func deduplicated(_ servers: [PGVlessServer]) -> [PGVlessServer] {
        var seen = Set<String>()
        var result: [PGVlessServer] = []
        for server in servers where !seen.contains(server.id) {
            seen.insert(server.id)
            result.append(server)
        }
        return result
    }
}

/// Panel metadata from the response headers.
public struct PGVlessSubscriptionHeaders {
    public var title: String?
    public var usage: PGVlessUsage?
    public var updateHours: Int?

    public init(headers: [AnyHashable: Any]) {
        var lowered: [String: String] = [:]
        for (key, value) in headers {
            if let key = key as? String, let value = value as? String {
                lowered[key.lowercased()] = value
            }
        }
        if let title = lowered["profile-title"] {
            if title.hasPrefix("base64:"), let decoded = pgVlessDecodeBase64(String(title.dropFirst("base64:".count))) {
                self.title = decoded.trimmingCharacters(in: .whitespacesAndNewlines)
            } else {
                self.title = title.trimmingCharacters(in: .whitespacesAndNewlines)
            }
        }
        if let info = lowered["subscription-userinfo"] {
            var values: [String: Int64] = [:]
            for part in info.split(separator: ";") {
                let pair = part.split(separator: "=", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces) }
                if pair.count == 2, let value = pgVlessParseInt64(pair[1]) {
                    values[pair[0].lowercased()] = value
                }
            }
            if !values.isEmpty {
                self.usage = PGVlessUsage(upload: max(0, values["upload"] ?? 0), download: max(0, values["download"] ?? 0), total: max(0, values["total"] ?? 0), expire: max(0, values["expire"] ?? 0))
            }
        }
        if let hours = lowered["profile-update-interval"].flatMap({ Int($0.trimmingCharacters(in: .whitespaces)) }), hours > 0 {
            self.updateHours = hours
        }
    }
}

func pgVlessDecodeBase64(_ string: String) -> String? {
    var normalized = string.filter { !$0.isWhitespace }
    normalized = normalized.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
    let remainder = normalized.count % 4
    if remainder == 1 {
        return nil
    }
    if remainder > 0 {
        normalized += String(repeating: "=", count: 4 - remainder)
    }
    guard let data = Data(base64Encoded: normalized), let text = String(data: data, encoding: .utf8) else {
        return nil
    }
    return text
}

/// Panels write byte counts as integers, sometimes as floats ("1.5e9").
func pgVlessParseInt64(_ string: String) -> Int64? {
    if let value = Int64(string) {
        return value
    }
    guard let double = Double(string), double.isFinite, abs(double) < 9.0e18 else {
        return nil
    }
    return Int64(double.rounded())
}

func pgVlessInt(_ value: Any?) -> Int? {
    if let value = value as? Int {
        return value
    }
    if let value = value as? NSNumber {
        return value.intValue
    }
    if let value = value as? String {
        return Int(value)
    }
    return nil
}
