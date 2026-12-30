import Foundation
import UIKit
import SwiftSignalKit
import AccountContext
import TelegramCore
import PGCore
import PGHooks
import PGServerAccess

/// The badge for everyone who uses PureGram: tells PureGram's server about the accounts of this device and
/// loads the whole list, so the server does not learn whose names are looked at. Works only while the app is open.
final class PGNickBadgeRegistry {
    static let shared = PGNickBadgeRegistry()

    private static let firstDelay: Double = 3.0
    private static let interval: Double = 60.0
    private static let listInterval: Double = 15.0 * 60.0
    private static let offlinePause: Double = 60.0
    private static let refusedPause: Double = 10.0 * 60.0
    private static let maxListBytes = 4 * 1024 * 1024
    private static let mostKnown = 4096

    private struct CacheFile: Codable {
        let etag: String?
        let body: Data
    }

    private let queue = Queue(name: "app.puregram.nickBadge.registry", qos: .utility)
    private let lock = PGProfileExportLock()
    // Under the lock.
    private var codes = Set<UInt64>()
    private var known: [Int64: Bool] = [:]

    // Queue only.
    private var userIds: Set<Int64>?
    private var sessions: PGNickBadgeSessions?
    private var etag: String?
    private var checkedAt: Double = 0.0
    private var pausedUntil: Double = 0.0
    private var isBusy = false

    // Main thread only.
    private var didChange: () -> Void = {}
    private var observers: [NSObjectProtocol] = []
    private var timer: SwiftSignalKit.Timer?
    private var isActive = false
    private var settingsDisposable: Disposable?
    private var accountsDisposable: Disposable?

    // MARK: - Reading

    /// Any thread.
    func contains(_ userId: Int64) -> Bool {
        return self.lock.withLock { () -> Bool in
            if self.codes.isEmpty {
                return false
            }
            if let result = self.known[userId] {
                return result
            }
            if self.known.count >= PGNickBadgeRegistry.mostKnown {
                self.known.removeAll(keepingCapacity: true)
            }
            let result = self.codes.contains(pgNickBadgeCode(userId))
            self.known[userId] = result
            return result
        }
    }

    // MARK: - Lifecycle

    /// Main thread, once.
    func start(didChange: @escaping () -> Void) {
        assert(Thread.isMainThread)
        guard PGUsageServer.current != nil, self.observers.isEmpty else {
            return
        }
        self.didChange = didChange
        self.queue.async {
            self.loadCache()
        }
        self.observers = [
            NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main, using: { [weak self] _ in
                self?.isActive = true
                self?.schedule(after: PGNickBadgeRegistry.firstDelay)
            }),
            NotificationCenter.default.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main, using: { [weak self] _ in
                self?.isActive = false
                self?.timer?.invalidate()
                self?.timer = nil
            })
        ]
        self.settingsDisposable = (combineLatest(queue: .mainQueue(), PGNickBadgeSettings.isEnabled.signal, PGNickBadgeSettings.isShared.signal)).start(next: { [weak self] _, _ in
            self?.schedule(after: PGNickBadgeRegistry.firstDelay)
        })
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGNickBadgeRegistry.shared.watchAccounts(sharedContext: context.sharedContext)
        })
    }

    private func watchAccounts(sharedContext: SharedAccountContext) {
        if self.accountsDisposable != nil {
            return
        }
        self.accountsDisposable = (sharedContext.activeAccountContexts
        |> map { accounts -> Set<Int64> in
            return Set(accounts.accounts.filter { !$0.1.account.testingEnvironment }.map { $0.1.account.peerId.id._internalGetInt64Value() })
        }
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { [weak self] userIds in
            self?.setUserIds(userIds)
        })
    }

    /// Main thread.
    func setUserIds(_ userIds: Set<Int64>) {
        self.queue.async {
            self.userIds = userIds
        }
        self.schedule(after: PGNickBadgeRegistry.firstDelay)
    }

    private func schedule(after delay: Double) {
        self.timer?.invalidate()
        self.timer = nil
        guard self.isActive else {
            return
        }
        let timer = SwiftSignalKit.Timer(timeout: delay, repeat: false, completion: { [weak self] in
            guard let self else {
                return
            }
            self.queue.async {
                self.sync()
            }
            self.schedule(after: PGNickBadgeRegistry.interval)
        }, queue: .mainQueue())
        self.timer = timer
        timer.start()
    }

    // MARK: - Sync (queue only)

    private func sync() {
        let now = Date().timeIntervalSince1970
        guard !self.isBusy, let server = PGUsageServer.current, let userIds = self.userIds else {
            return
        }
        if now < self.pausedUntil && self.pausedUntil - now <= PGNickBadgeRegistry.refusedPause {
            return
        }
        guard var sessions = self.loadSessions() else {
            return
        }
        if let report = sessions.next(userIds: PGNickBadgeSettings.isShared.value ? userIds : [], now: now) {
            if self.save(sessions), let body = report.body {
                self.send(report, body: body, server: server)
            }
        } else if PGNickBadgeSettings.isEnabled.value && (self.checkedAt > now || now - self.checkedAt >= PGNickBadgeRegistry.listInterval) {
            self.loadList(server: server)
        }
    }

    private func send(_ report: PGNickBadgeSessions.Report, body: Data, server: PGUsageServer) {
        let request = PGNetworkRequest(url: server.url.appendingPathComponent("v1/badge"), maxBytes: 1024, body: body, pinnedCertificate: server.certificate)
        self.perform(request, completion: { [weak self] result in
            guard let self, var sessions = self.sessions else {
                return
            }
            let now = Date().timeIntervalSince1970
            switch result {
            case .success:
                sessions.finish(report, answer: .accepted, now: now)
            case .failure(.http(409)):
                sessions.finish(report, answer: .taken, now: now)
                if !report.isLeaving {
                    self.pause(after: .http(409), now: now)
                }
            case let .failure(error):
                self.pause(after: error, now: now)
                return
            }
            if self.save(sessions) {
                self.sync()
            }
        })
    }

    private func loadList(server: PGUsageServer) {
        let request = PGNetworkRequest(url: server.url.appendingPathComponent("v1/badges"), etag: self.etag, maxBytes: PGNickBadgeRegistry.maxListBytes, pinnedCertificate: server.certificate)
        self.perform(request, completion: { [weak self] result in
            guard let self else {
                return
            }
            let now = Date().timeIntervalSince1970
            switch result {
            case let .success(response):
                if !response.notModified {
                    guard let body = response.data, let codes = pgParseNickBadgeUsers(body) else {
                        PGLog.warning("nickBadge", "the list of users can not be read")
                        self.pause(after: .http(200), now: now)
                        return
                    }
                    self.etag = response.etag
                    self.saveCache(CacheFile(etag: response.etag, body: body))
                    self.install(codes)
                }
                self.checkedAt = now
            case let .failure(error):
                self.pause(after: error, now: now)
            }
        })
    }

    private func perform(_ request: PGNetworkRequest, completion: @escaping (Result<PGNetworkResponse, PGNetworkError>) -> Void) {
        self.isBusy = true
        let _ = (PGNetwork.shared.fetch(request)
        |> deliverOn(self.queue)).startStandalone(next: { response in
            self.isBusy = false
            completion(.success(response))
        }, error: { error in
            self.isBusy = false
            completion(.failure(error))
        })
    }

    private func pause(after error: PGNetworkError, now: Double) {
        self.pausedUntil = now + (error == .network || error == .cancelled ? PGNickBadgeRegistry.offlinePause : PGNickBadgeRegistry.refusedPause)
    }

    private func install(_ codes: Set<UInt64>) {
        let changed = self.lock.withLock { () -> Bool in
            if self.codes == codes {
                return false
            }
            self.codes = codes
            self.known.removeAll()
            return true
        }
        if changed {
            Queue.mainQueue().async {
                self.didChange()
            }
        }
    }

    // MARK: - Files (queue only)

    private var cacheURL: URL? {
        return PGProfileExportPaths.cachesDirectory("nickBadge")?.appendingPathComponent("users.json")
    }

    /// Outside backups: a copy of the device must not go on with the same numbers.
    private var sessionsURL: URL? {
        return PGProfileExportPaths.supportDirectory("nickBadge")?.appendingPathComponent("sessions.json")
    }

    private func loadCache() {
        guard let url = self.cacheURL, let data = try? Data(contentsOf: url), let file = try? JSONDecoder().decode(CacheFile.self, from: data), let codes = pgParseNickBadgeUsers(file.body) else {
            return
        }
        self.etag = file.etag
        self.install(codes)
    }

    private func saveCache(_ file: CacheFile) {
        guard let url = self.cacheURL, let data = try? JSONEncoder().encode(file) else {
            return
        }
        PGProfileExportPaths.ensureDirectory(url.deletingLastPathComponent(), excludeFromBackup: true)
        try? data.write(to: url, options: .atomic)
    }

    private func loadSessions() -> PGNickBadgeSessions? {
        if let sessions = self.sessions {
            return sessions
        }
        guard let url = self.sessionsURL else {
            return nil
        }
        var sessions = PGNickBadgeSessions()
        if FileManager.default.fileExists(atPath: url.path) {
            guard let data = try? Data(contentsOf: url) else {
                return nil
            }
            sessions = (try? JSONDecoder().decode(PGNickBadgeSessions.self, from: data)) ?? sessions
        }
        self.sessions = sessions
        return sessions
    }

    private func save(_ sessions: PGNickBadgeSessions) -> Bool {
        if self.sessions == sessions {
            return true
        }
        guard let url = self.sessionsURL, PGProfileExportPaths.ensureDirectory(url.deletingLastPathComponent(), excludeFromBackup: true), let data = try? JSONEncoder().encode(sessions) else {
            return false
        }
        do {
            try data.write(to: url, options: .atomic)
        } catch {
            return false
        }
        self.sessions = sessions
        return true
    }
}
