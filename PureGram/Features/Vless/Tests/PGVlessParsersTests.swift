import Foundation
import XCTest

final class PGVlessParsersTests: XCTestCase {
    private let uuid = "b831381d-6324-4d53-ad4f-8cda48b30811"

    private func base64(_ text: String) -> String {
        return Data(text.utf8).base64EncodedString()
    }

    private func outbound(_ server: PGVlessServer) throws -> [String: Any] {
        let config = try XCTUnwrap(PGXrayConfig.make(server: server, port: 1080, credentials: PGXrayInboundCredentials(username: "u", password: "p")))
        let object = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(config.utf8)) as? [String: Any])
        return try XCTUnwrap((object["outbounds"] as? [[String: Any]])?.first)
    }

    func testVlessKeepsItsIdentity() throws {
        let link = "vless://\(self.uuid)@example.com:443?type=ws&path=%2Fa&security=tls&sni=s.example.com&allowInsecure=1#My%20server"
        let server = try XCTUnwrap(PGVlessLinkParser.parse(link))
        XCTAssertEqual(server.proto, .vless)
        XCTAssertNil(server.kind)
        XCTAssertEqual(server.name, "My server")
        let parts = ["example.com", "443", self.uuid, "", "ws", "/a", "", "", "none", "", "tls", "s.example.com", "", ""]
        XCTAssertEqual(server.id, pgVlessStableHash(parts.joined(separator: "\u{1f}")))
        let stream = try XCTUnwrap(self.outbound(server)["streamSettings"] as? [String: Any])
        XCTAssertNil((stream["tlsSettings"] as? [String: Any])?["allowInsecure"])
    }

    func testStoredServersStillOpen() throws {
        let server = try XCTUnwrap(PGVlessLinkParser.parse("vless://\(self.uuid)@example.com:443"))
        var object = try XCTUnwrap(try JSONSerialization.jsonObject(with: JSONEncoder().encode(server)) as? [String: Any])
        for key in ["kind", "password", "method", "pinnedCertificate"] {
            object.removeValue(forKey: key)
        }
        XCTAssertEqual(try JSONDecoder().decode(PGVlessServer.self, from: JSONSerialization.data(withJSONObject: object)), server)
    }

    func testVmess() throws {
        let json = "{\"v\":\"2\",\"ps\":\"Сервер\",\"add\":\"1.2.3.4\",\"port\":\"443\",\"id\":\"\(self.uuid)\",\"aid\":0,\"scy\":\"\",\"net\":\"ws\",\"type\":\"none\",\"host\":\"h.example.com\",\"path\":\"/ws\",\"tls\":\"tls\",\"sni\":\"s.example.com\"}"
        let server = try XCTUnwrap(PGVlessLinkParser.parse("vmess://" + self.base64(json)))
        XCTAssertEqual(server.proto, .vmess)
        XCTAssertEqual(server.name, "Сервер")
        XCTAssertEqual(server.port, 443)
        XCTAssertEqual(server.method, "auto")
        XCTAssertEqual(server.transport, .ws)
        XCTAssertEqual(server.path, "/ws")
        XCTAssertEqual(server.security, .tls)
        let outbound = try self.outbound(server)
        XCTAssertEqual(outbound["protocol"] as? String, "vmess")
        XCTAssertNil(PGVlessLinkParser.parse("vmess://" + self.base64(json.replacingOccurrences(of: "\"ws\"", with: "\"kcp\""))))
        XCTAssertNil(PGVlessLinkParser.parse("vmess://not-base64!"))
        XCTAssertEqual(PGVlessLinkParser.parse("vmess://\(self.uuid)@h.example.com:80?encryption=aes-128-gcm")?.method, "aes-128-gcm")
    }

    func testTrojan() throws {
        let server = try XCTUnwrap(PGVlessLinkParser.parse("trojan://p%40ss:w%2Ford@example.com:443?sni=s.example.com#T"))
        XCTAssertEqual(server.password, "p@ss:w/ord")
        XCTAssertEqual(server.security, .tls)
        XCTAssertEqual(server.serverName, "s.example.com")
        let target = ((try self.outbound(server)["settings"] as? [String: Any])?["servers"] as? [[String: Any]])?.first
        XCTAssertEqual(target?["password"] as? String, "p@ss:w/ord")
        XCTAssertEqual(PGVlessLinkParser.parse("trojan://x@example.com:80?security=none")?.security, PGVlessSecurity.none)
    }

    func testShadowsocks() throws {
        let secret = "chacha20-ietf-poly1305:pa:ss"
        let expected = ("chacha20-ietf-poly1305", "pa:ss")
        for link in [
            "ss://\(self.base64(secret).replacingOccurrences(of: "=", with: ""))@example.com:8388#%D0%98%D0%BC%D1%8F",
            "ss://\(self.base64(secret))@example.com:8388/?plugin=#Имя",
            "ss://\(self.base64(secret + "@example.com:8388"))#Имя",
            "ss://chacha20-ietf-poly1305:pa%3Ass@example.com:8388#Имя"
        ] {
            let server = try XCTUnwrap(PGVlessLinkParser.parse(link), link)
            XCTAssertEqual(server.method, expected.0)
            XCTAssertEqual(server.password, expected.1)
            XCTAssertEqual(server.address, "example.com")
            XCTAssertEqual(server.port, 8388)
            XCTAssertEqual(server.name, "Имя")
        }
        XCTAssertEqual(PGVlessLinkParser.parse("ss://\(self.base64(secret))@[2001:db8::1]:8388")?.address, "2001:db8::1")
        XCTAssertNil(PGVlessLinkParser.parse("ss://\(self.base64(secret))@example.com:8388/?plugin=obfs-local%3Bobfs%3Dhttp"))
        XCTAssertNil(PGVlessLinkParser.parse("ss://\(self.base64("rc4-md5:x"))@example.com:8388"))
    }

    func testMixedSubscription() {
        let lines = [
            "vless://\(self.uuid)@a.example.com:443", "trojan://x@b.example.com:443", "trojan://x@b.example.com:443#again",
            "ss://\(self.base64("aes-256-gcm:x"))@c.example.com:1", "hysteria2://x@d.example.com:443", "garbage"
        ]
        let result = PGVlessSubscriptionParser.parse(Data(self.base64(lines.joined(separator: "\n")).utf8))
        XCTAssertEqual(result.servers.map { $0.proto }, [.vless, .trojan, .shadowsocks])
        XCTAssertEqual(result.skipped, 2)
    }

    func testConfigs() throws {
        let xray = "{\"remarks\":\"R\",\"outbounds\":[{\"protocol\":\"trojan\",\"settings\":{\"servers\":[{\"address\":\"a\",\"port\":443,\"password\":\"x\"}]},\"streamSettings\":{\"security\":\"tls\"}},{\"protocol\":\"vmess\",\"settings\":{\"vnext\":[{\"address\":\"b\",\"port\":80,\"users\":[{\"id\":\"\(self.uuid)\"}]}]}},{\"protocol\":\"shadowsocks\",\"settings\":{\"address\":\"c\",\"port\":1,\"method\":\"aes-128-gcm\",\"password\":\"x\"}},{\"protocol\":\"freedom\"}]}"
        let first = PGVlessSubscriptionParser.parse(text: xray)
        XCTAssertEqual(first.servers.map { $0.proto }, [.trojan, .vmess, .shadowsocks])
        XCTAssertEqual(first.servers.map { $0.address }, ["a", "b", "c"])
        XCTAssertEqual(first.skipped, 0)
        let singBox = "{\"outbounds\":[{\"type\":\"shadowsocks\",\"tag\":\"S\",\"server\":\"a\",\"server_port\":1,\"method\":\"2022-blake3-aes-128-gcm\",\"password\":\"x\"},{\"type\":\"trojan\",\"server\":\"b\",\"server_port\":2,\"password\":\"x\",\"tls\":{\"enabled\":true}},{\"type\":\"vmess\",\"server\":\"c\",\"server_port\":3,\"uuid\":\"\(self.uuid)\",\"security\":\"auto\"},{\"type\":\"selector\"}]}"
        let second = PGVlessSubscriptionParser.parse(text: singBox)
        XCTAssertEqual(second.servers.map { $0.proto }, [.shadowsocks, .trojan, .vmess])
        XCTAssertEqual(second.servers.first?.name, "S")
    }

    /// With PG_PROXY_LINKS (a file, one link per line) the configs go to PG_PROXY_CONFIGS for the check with the real core.
    func testWriteConfigs() throws {
        let environment = ProcessInfo.processInfo.environment
        guard let input = environment["PG_PROXY_LINKS"], let output = environment["PG_PROXY_CONFIGS"] else {
            throw XCTSkip("no links given")
        }
        let lines = try String(contentsOfFile: input, encoding: .utf8).split(separator: "\n").map(String.init)
        for (index, line) in lines.enumerated() {
            let server = try XCTUnwrap(PGVlessLinkParser.parse(line), line)
            let config = try XCTUnwrap(PGXrayConfig.make(server: server, port: 21000 + index, credentials: PGXrayInboundCredentials(username: "u", password: "p")))
            try config.write(toFile: output + "/\(index).json", atomically: true, encoding: .utf8)
        }
    }
}
