import Foundation
import Security
import SwiftSignalKit
import PGCore

enum PGUsageAdminError: Error, Equatable {
    case offline
    case wrongCode
    case tooOften
    case notPaired

    init(_ error: PGNetworkError, isPairing: Bool) {
        switch error {
        case .http(429):
            self = .tooOften
        case .http(401):
            self = .notPaired
        case .http(403) where isPairing:
            self = .wrongCode
        default:
            self = .offline
        }
    }
}

enum PGUsageAdmin {
    static func pair(code: String) -> Signal<Void, PGUsageAdminError> {
        guard let server = PGUsageSettings.server, let body = try? JSONEncoder().encode(["code": code]) else {
            return .fail(.offline)
        }
        return PGNetwork.shared.fetch(PGNetworkRequest(url: server.url.appendingPathComponent("v1/admin/pair"), maxBytes: 1024, body: body, pinnedCertificate: server.certificate, isUserInitiated: true))
        |> mapError { PGUsageAdminError($0, isPairing: true) }
        |> mapToSignal { response -> Signal<Void, PGUsageAdminError> in
            guard let data = response.data, let token = (try? JSONDecoder().decode([String: String].self, from: data))?["token"], PGUsageAdmin.setToken(token) else {
                return .fail(.offline)
            }
            return .single(Void())
        }
    }

    static func report() -> Signal<PGUsageReport, PGUsageAdminError> {
        guard let server = PGUsageSettings.server, let token = PGUsageAdmin.token() else {
            return .fail(.notPaired)
        }
        return PGNetwork.shared.fetch(PGNetworkRequest(url: server.url.appendingPathComponent("v1/admin/stats"), maxBytes: 256 * 1024, authorization: "Bearer " + token, pinnedCertificate: server.certificate, isUserInitiated: true))
        |> mapError { PGUsageAdminError($0, isPairing: false) }
        |> mapToSignal { response -> Signal<PGUsageReport, PGUsageAdminError> in
            guard let report = response.data.flatMap(PGUsageReport.decode) else {
                return .fail(.offline)
            }
            return .single(report)
        }
    }

    // MARK: - The key of this device

    private static let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: "org.puregram.usage",
        kSecAttrAccount as String: "admin"
    ]

    static func token() -> String? {
        var query = PGUsageAdmin.query
        query[kSecReturnData as String] = true
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess, let data = result as? Data else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }

    static func setToken(_ token: String?) -> Bool {
        SecItemDelete(PGUsageAdmin.query as CFDictionary)
        guard let token else {
            return true
        }
        var item = PGUsageAdmin.query
        item[kSecValueData as String] = Data(token.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess
    }
}
