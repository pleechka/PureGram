// Compiled into TelegramCore (filegroup //PureGram/PGCore:TelegramCoreBridgeSources): the parts of
// PGCore that need TelegramCore / Postbox types. PGCore itself can not see them, since
// TelegramCore depends on PGCore.

import Foundation
import Postbox
import SwiftSignalKit
import PGCore

// MARK: - Canonical keys

public extension AccountRecordId {
    /// The account's PureGram key (same raw value).
    var pg: PGAccountID {
        return PGAccountID(rawValue: self.int64)
    }

    init(pg: PGAccountID) {
        self.init(rawValue: pg.rawValue)
    }
}

public extension PeerId {
    /// The whole PeerId, namespace included. Use this, never `toInt64()`, as a stored key.
    var pgKey: PGPeerKey {
        guard let key = PGPeerKey(namespace: self.namespace._internalGetInt32Value(), id: self.id._internalGetInt64Value()) else {
            preconditionFailure("PeerId namespace out of range")
        }
        return key
    }

    init(pgKey: PGPeerKey) {
        self.init(namespace: PeerId.Namespace._internalFromInt32Value(pgKey.namespace), id: PeerId.Id._internalFromInt64Value(pgKey.id))
    }
}

public extension MessageId {
    /// Peer, message namespace and id.
    var pgKey: PGMessageKey {
        return PGMessageKey(peer: self.peerId.pgKey, namespace: self.namespace, id: self.id)
    }

    init(pgKey: PGMessageKey) {
        self.init(peerId: PeerId(pgKey: pgKey.peer), namespace: pgKey.namespace, id: pgKey.id)
    }
}

// MARK: - Account lifecycle

/// PURE hook target: call from `Account.init`, before the account's network starts. Loads the
/// account's PureGram settings (`<basePath>/puregram/settings.json`) and runs its migrations.
public func pgCoreAccountDidLoad(id: AccountRecordId, basePath: String) {
    PGSettingsStore.shared.registerAccount(id.pg, basePath: basePath)
}

/// PURE hook target: call when the account is logged out / removed.
public func pgCoreAccountWillBeRemoved(id: AccountRecordId) {
    PGSettingsStore.shared.unregisterAccount(id.pg)
}

// MARK: - Proxy for PGNetwork

/// The SOCKS5 proxy for PureGram's own requests, or nil (MTProxy and WEB proxies can not carry
/// a `URLSession` request).
public func pgProxy(from server: ProxyServerSettings?) -> PGProxy? {
    guard let server = server else {
        return nil
    }
    switch server.connection {
    case let .socks5(username, password):
        return .socks5(host: server.host, port: Int(server.port), username: username, password: password)
    case .mtp, .web:
        return nil
    }
}

private struct PGProxyBridgeState {
    let proxy: PGProxy?
    let isDirectConnectionAllowed: Bool
}

private let pgProxyBridgeState = Atomic<PGProxyBridgeState>(value: PGProxyBridgeState(proxy: nil, isDirectConnectionAllowed: true))
private let pgProxyBridgeAttached = Atomic<Bool>(value: false)
private let pgProxyBridgeDisposable = MetaDisposable()

/// PURE hook target: call once after the `AccountManager` is created (app and extensions).
/// Keeps `PGNetwork.shared` on the user's active proxy: SOCKS5 is used, any other active proxy
/// blocks direct requests. Later calls do nothing.
public func pgCoreAttachProxySettings(accountManager: AccountManager<TelegramAccountManagerTypes>) {
    if pgProxyBridgeAttached.swap(true) {
        return
    }
    PGNetwork.shared.proxyProvider = {
        return pgProxyBridgeState.with { state in
            return state.proxy
        }
    }
    PGNetwork.shared.isDirectConnectionAllowedProvider = {
        return pgProxyBridgeState.with { state in
            return state.isDirectConnectionAllowed
        }
    }
    pgProxyBridgeDisposable.set((accountManager.sharedData(keys: [SharedDataKeys.proxySettings])
    |> map { sharedData -> ProxyServerSettings? in
        return sharedData.entries[SharedDataKeys.proxySettings]?.get(ProxySettings.self)?.effectiveActiveServer
    }
    |> distinctUntilChanged).start(next: { server in
        let state = PGProxyBridgeState(proxy: pgProxy(from: server), isDirectConnectionAllowed: server == nil)
        let _ = pgProxyBridgeState.swap(state)
    }))
}
