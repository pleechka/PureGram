import Foundation
import SwiftSignalKit
import TelegramCore
import PGCore
import PGHooks
import PGSettingsUI
import PGNickBadgeSlot
import PGServerAccess

// Who wears PureGram's badge. Owner of the network side and of the snapshot every slot reads.
//
// - The accounts of this device: always, known without any request.
// - PureGram's channel (built in) and the people and channels of `badges.json` in PureGram's
//   repository on GitHub: fetched through `PGNetwork` (ephemeral session, the user's SOCKS5, nothing
//   about the user in the request), at most twice a day, kept in the app's caches with its ETag.
// - Everyone else who uses PureGram: `PGNickBadgeRegistry`, PureGram's own server.
// - Reading (`badge(for:accountPeerId:)`) is one short lock: no disk, no JSON, no `UserDefaults`,
//   from any thread.
// - Off: no requests, nothing drawn.

enum PGNickBadgeSettings {
    /// «Значок PureGram у никнейма». A key of its own: the badge the old one switched is gone.
    static let isEnabled = PGSetting<Bool>("nickBadge.puregram", default: true)
    /// «Показывать мой значок другим».
    static let isShared = PGSetting<Bool>("nickBadge.shared", default: true, flags: [.noExport])

    static func declare() {
        let _ = PGNickBadgeSettings.isEnabled
        let _ = PGNickBadgeSettings.isShared
    }
}

final class PGNickBadgeService {
    static let shared = PGNickBadgeService()

    private static let listURL = "https://raw.githubusercontent.com/pleechka/PureGram/main/badges.json"
    private static let syncInterval: Double = 12.0 * 60.0 * 60.0
    private static let maxListBytes = 1024 * 1024

    private struct CacheFile: Codable {
        let version: Int
        let etag: String?
        let body: Data
    }

    private let queue = Queue(name: "app.puregram.nickBadge", qos: .utility)
    private let lock = PGProfileExportLock()
    // Under the lock.
    private var table = PGNickBadgeTable.builtIn
    private var ownPeerIds = Set<EnginePeer.Id>()

    // Queue only.
    private var etag: String?
    private var didLoadCache = false

    // Main thread only.
    private var enabledDisposable: Disposable?

    private init() {
    }

    private var cacheURL: URL? {
        return PGProfileExportPaths.cachesDirectory("nickBadge")?.appendingPathComponent("badges.json")
    }

    // MARK: - Reading

    /// The badge of `peerId` as `accountPeerId` sees it. Any thread.
    func badge(for peerId: EnginePeer.Id, accountPeerId: EnginePeer.Id) -> PGNickBadge? {
        let isUser = peerId.namespace == Namespaces.Peer.CloudUser
        guard isUser || peerId.namespace == Namespaces.Peer.CloudChannel else {
            return nil
        }
        let id = peerId.id._internalGetInt64Value()
        let badge = self.lock.withLock { () -> PGNickBadge? in
            if !isUser {
                return self.table.channels[id]
            }
            if !self.ownPeerIds.contains(accountPeerId) {
                self.ownPeerIds.insert(accountPeerId)
            }
            return self.table.users[id] ?? (self.ownPeerIds.contains(peerId) ? .user : nil)
        }
        if badge == nil && isUser && PGNickBadgeRegistry.shared.contains(id) {
            return .user
        }
        return badge
    }

    // MARK: - Lifecycle

    /// From the module's `register()`, main thread.
    func start() {
        assert(Thread.isMainThread)
        PGForegroundTaskScheduler.shared.register(id: "nickBadge.sync", minimumInterval: PGNickBadgeService.syncInterval, delay: 8.0, task: { done in
            return PGNickBadgeService.shared.sync(completion: done)
        })
        PGNickBadgeRegistry.shared.start(didChange: { [weak self] in
            self?.badgesDidChange()
        })
        var previous: Bool?
        self.enabledDisposable = (PGNickBadgeSettings.isEnabled.signal
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { [weak self] enabled in
            guard let self = self else {
                return
            }
            if enabled {
                self.loadCache()
            }
            if previous != nil {
                self.badgesDidChange()
            }
            previous = enabled
        })
    }

    // MARK: - Cache

    private func loadCache() {
        self.queue.async {
            if self.didLoadCache {
                return
            }
            self.didLoadCache = true
            guard let url = self.cacheURL, let data = try? Data(contentsOf: url), let file = try? JSONDecoder().decode(CacheFile.self, from: data), file.version == 1 else {
                return
            }
            guard let table = PGNickBadgeTable.parse(file.body) else {
                return
            }
            self.etag = file.etag
            self.install(table)
        }
    }

    private func saveCache(body: Data, etag: String?) {
        guard let url = self.cacheURL else {
            return
        }
        PGProfileExportPaths.ensureDirectory(url.deletingLastPathComponent(), excludeFromBackup: true)
        if let data = try? JSONEncoder().encode(CacheFile(version: 1, etag: etag, body: body)) {
            try? data.write(to: url, options: .atomic)
        }
    }

    // MARK: - Sync

    /// One conditional GET of the list. `completion` is called exactly once (the scheduler counts a
    /// failure as a finished run).
    private func sync(completion: @escaping () -> Void) -> Disposable {
        guard PGNickBadgeSettings.isEnabled.value, let url = URL(string: PGNickBadgeService.listURL) else {
            completion()
            return EmptyDisposable
        }
        let disposable = MetaDisposable()
        self.queue.async { [self] in
            let request = PGNetworkRequest(url: url, etag: self.etag, signingKeys: [], maxBytes: PGNickBadgeService.maxListBytes)
            disposable.set((PGNetwork.shared.fetch(request)
            |> deliverOn(self.queue)).start(next: { [weak self] response in
                if let self = self, !response.notModified, let body = response.data {
                    self.receive(body: body, etag: response.etag)
                }
            }, error: { error in
                PGLog.info("nickBadge", "list sync failed: \(error)")
                completion()
            }, completed: {
                completion()
            }))
        }
        return disposable
    }

    private func receive(body: Data, etag: String?) {
        guard let table = PGNickBadgeTable.parse(body) else {
            PGLog.warning("nickBadge", "the badge list can not be read")
            return
        }
        self.etag = etag
        self.saveCache(body: body, etag: etag)
        self.install(table)
    }

    private func install(_ table: PGNickBadgeTable) {
        let changed = self.lock.withLock { () -> Bool in
            if self.table == table {
                return false
            }
            self.table = table
            return true
        }
        if changed {
            Queue.mainQueue().async {
                self.badgesDidChange()
            }
        }
    }

    /// Main thread: every visible slot redraws in place, open chats re-lay out their bubbles once
    /// (`redrawAll()` is debounced).
    private func badgesDidChange() {
        assert(Thread.isMainThread)
        PGNickBadgeSlot.refreshVisibleSlots()
        PGMessageDecorationHooks.redrawAll()
    }
}

// MARK: - Menu

enum PGNickBadgeMenu {
    static func register() {
        PGMenuRegistry.register(PGMenuRow(
            id: "nickBadge.puregram",
            section: .main(of: .appearanceProfileSettings),
            order: 50,
            title: { PGStrings.NickBadge.Menu.show },
            subtitle: { PGStrings.NickBadge.Menu.showInfo },
            kind: .toggle(.global(PGNickBadgeSettings.isEnabled)),
            searchKeywords: { [PGStrings.NickBadge.Menu.keywords] }
        ))
        guard PGUsageServer.current != nil else {
            return
        }
        PGMenuRegistry.register(PGMenuRow(
            id: "nickBadge.shared",
            section: .main(of: .appearanceProfileSettings),
            order: 60,
            title: { PGStrings.NickBadge.Menu.share },
            subtitle: { PGStrings.NickBadge.Menu.shareInfo },
            kind: .toggle(.global(PGNickBadgeSettings.isShared)),
            searchKeywords: { [PGStrings.NickBadge.Menu.keywords] }
        ))
    }
}
