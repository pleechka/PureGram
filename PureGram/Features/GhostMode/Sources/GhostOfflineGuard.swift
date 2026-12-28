import Foundation
import SwiftSignalKit
import TelegramCore
import PGCore
import PGHooks
import PGFeaturesShared

/// Keeps ghost mode true on the server. Telegram's presence manager only reports changes of its own value:
/// started with ghost mode on, it sends nothing at all, so an "online" the server still holds (the app was
/// closed while online, a long upload or a reaction counted as activity) stayed visible to everybody while
/// the switch said "hidden". The guard asks the server what it shows and answers a wrong "online" with
/// "offline": right after the app opens, connects or ghost mode turns on, after sends, when the app leaves
/// the screen, and rarely in between. It works only for the account on screen, and only while ghost mode hides
/// "online" there. Main queue.
final class PGGhostOfflineGuard {
    private struct Conditions: Equatable {
        var isInForeground: Bool
        var hidesOnline: Bool
        var isConnected: Bool

        var areMet: Bool {
            return self.isInForeground && self.hidesOnline && self.isConnected
        }
    }

    private static let firstDelay: Double = 0.5
    private static let secondDelay: Double = 6.0
    private static let interval: Double = 45.0
    /// Another device of the account that is online turns "online" back on: no endless argument with it.
    private static let patientInterval: Double = 5.0 * 60.0
    private static let patientAfter = 4

    private weak var account: Account?
    private let accountId: PGAccountID
    private var conditions = Conditions(isInForeground: false, hidesOnline: false, isConnected: false)
    private var isSending = false
    private var checks = 0
    private var onlineInARow = 0
    private var timer: SwiftSignalKit.Timer?
    private let conditionsDisposable = MetaDisposable()
    private let sendingDisposable = MetaDisposable()
    private let checkDisposable = MetaDisposable()

    init(account: Account) {
        self.account = account
        self.accountId = account.id.pg

        self.conditionsDisposable.set((combineLatest(
            account.shouldKeepOnlinePresence.get(),
            PGGhostPresence.shared.hidesOnlineSignal(account: self.accountId),
            account.networkState
        )
        |> map { isInForeground, hidesOnline, networkState -> Conditions in
            var isConnected = false
            if case .online = networkState {
                isConnected = true
            }
            return Conditions(isInForeground: isInForeground, hidesOnline: hidesOnline, isConnected: isConnected)
        }
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { [weak self] conditions in
            self?.update(conditions)
        }))

        self.sendingDisposable.set((account.importantTasksRunning
        |> map { tasks -> Bool in
            return tasks.pendingMessageCount > 0 || tasks.pendingStoryCount > 0
        }
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { [weak self] isSending in
            guard let self else {
                return
            }
            let wasSending = self.isSending
            self.isSending = isSending
            if wasSending && !isSending {
                self.checkSoon()
            }
        }))
    }

    deinit {
        self.conditionsDisposable.dispose()
        self.sendingDisposable.dispose()
        self.checkDisposable.dispose()
        self.timer?.invalidate()
    }

    /// Something the server counts as activity has just been sent.
    func checkSoon() {
        if self.conditions.areMet {
            self.schedule(after: 1.0)
        }
    }

    private func update(_ conditions: Conditions) {
        let previous = self.conditions
        self.conditions = conditions
        if conditions.areMet {
            if !previous.areMet {
                self.checks = 0
                self.onlineInARow = 0
                self.schedule(after: PGGhostOfflineGuard.firstDelay)
            }
            return
        }
        self.timer?.invalidate()
        self.timer = nil
        if previous.areMet && !conditions.isInForeground && conditions.hidesOnline {
            // The app leaves the screen: what was done last must not stay as "online".
            self.check()
        }
    }

    private func schedule(after delay: Double) {
        self.timer?.invalidate()
        let timer = SwiftSignalKit.Timer(timeout: delay, repeat: false, completion: { [weak self] in
            self?.check()
        }, queue: Queue.mainQueue())
        self.timer = timer
        timer.start()
    }

    private func check() {
        guard let account = self.account else {
            return
        }
        let accountId = self.accountId
        self.checkDisposable.set((PGOwnPresenceRequest.hideIfOnline(account: account, shouldHide: {
            return PGGhostPresence.shared.hidesOnline(account: accountId)
        })
        |> deliverOnMainQueue).start(next: { [weak self] presence in
            self?.didCheck(isOnline: presence?.isOnline ?? false)
        }))
    }

    private func didCheck(isOnline: Bool) {
        self.checks += 1
        self.onlineInARow = isOnline ? self.onlineInARow + 1 : 0
        if !self.conditions.areMet {
            return
        }
        if self.checks == 1 {
            self.schedule(after: PGGhostOfflineGuard.secondDelay)
        } else if self.onlineInARow >= PGGhostOfflineGuard.patientAfter {
            self.schedule(after: PGGhostOfflineGuard.patientInterval)
        } else {
            self.schedule(after: PGGhostOfflineGuard.interval)
        }
    }
}
