import Foundation
import SwiftSignalKit
import PGCore

/// The remote source of registration dates, Swiftgram's `SGAPI.getSGAPIRegDate` in PureGram's
/// architecture: one `GET`, through `PGNetwork` (ephemeral session, the user's SOCKS5 proxy, nothing
/// sent while an MTProxy / WEB proxy is on), 10 s like Swiftgram.
///
/// **Off:** there is no address. Swiftgram's server and its `@SwiftgramBot` token are not used
/// (owner's decision 2026-11-01, inventory 1.3 C3), so with `baseURL == nil` no request is ever made.
/// A server the owner gives later is set here; the contract is `PGRegDateRemoteResponse`. Such a
/// server learns the ID of every profile opened, which the explanation then says.
enum PGRegDateAPI {
    /// The server's base address (`https://…`); nil = the source is off.
    static let baseURL: URL? = nil
    /// DeviceCheck / App Attest are not done now, so there are none.
    static let credentials = PGRegDateAPICredentials.none
    static let requestTimeout: Double = 10.0
    static let maxResponseBytes = 4096

    static var isEnabled: Bool {
        return PGRegDateAPI.baseURL != nil
    }

    /// The answer for `userId`, nil on any failure. Without an address: nil at once, no network.
    static func fetch(userId: Int64, now: Int32) -> Signal<PGRegDateRemoteEntry?, NoError> {
        guard let baseURL = PGRegDateAPI.baseURL, userId > 0 else {
            return .single(nil)
        }
        // `PGNetwork` sends no custom headers yet (requests/W7-RD2.md): a server that needs
        // credentials is not asked rather than asked without them.
        if !PGRegDateAPI.credentials.headers.isEmpty {
            return .single(nil)
        }
        let request = PGNetworkRequest(url: PGRegDateRemoteResponse.url(base: baseURL, userId: userId), maxBytes: PGRegDateAPI.maxResponseBytes)
        return PGNetwork.shared.fetch(request)
        |> map { response -> PGRegDateRemoteEntry? in
            guard let data = response.data else {
                return nil
            }
            return PGRegDateRemoteResponse.parse(data, now: now, fetched: now)
        }
        |> `catch` { _ -> Signal<PGRegDateRemoteEntry?, NoError> in
            return .single(nil)
        }
        |> timeout(PGRegDateAPI.requestTimeout, queue: Queue.concurrentDefaultQueue(), alternate: .single(nil))
    }
}
