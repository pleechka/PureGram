import Foundation
import QuartzCore
import SwiftSignalKit
import TelegramCore
import PGCore
import PGHooks
import PGFeaturesShared

/// Keeps ghost mode true on the server. PureGram never says "online" itself while ghost mode hides it, but the
/// server also counts other things as being online (a send, a reaction, the first requests after the network is
/// back). The guard asks what the server shows and answers a wrong "online" with "offline": from the moment the
/// app connects, while the chats still load too; after everything the account does; when the app leaves the
/// screen. Main queue.
final class PGGhostOfflineGuard {
    private struct Conditions: Equatable {
        var isInForeground: Bool
        var hidesOnline: Bool
        var isConnected: Bool

        var areMet: Bool {
            return self.isInForeground && self.hidesOnline && self.isConnected
        }
    }

    private weak var account: Account?
    private let accountId: PGAccountID
    private var conditions = Conditions(isInForeground: false, hidesOnline: false, isConnected: false)
    private var isSending = false
    private var plan = PGGhostOfflinePlan()
    private var timer: SwiftSignalKit.Timer?
    private var nextCheckAt: Double?
    private var isChecking = false
    private var needsAnotherCheck = false
    private let conditionsDisposable = MetaDisposable()
    private let sendingDisposable = MetaDisposable()
    private let checkDisposable = MetaDisposable()

    init(account: Account) {
        self.account = account
        self.accountId = account.id.pg

        self.conditionsDisposable.set((combineLatest(queue: Queue.mainQueue(),
            account.shouldKeepOnlinePresence.get(),
            PGGhostPresence.shared.hidesOnlineSignal(account: self.accountId),
            account.networkState
        )
        |> map { isInForeground, hidesOnline, networkState -> Conditions in
            var isConnected = false
            switch networkState {
            case .online, .updating:
                isConnected = true
            case .waitingForNetwork, .connecting:
                break
            }
            return Conditions(isInForeground: isInForeground, hidesOnline: hidesOnline, isConnected: isConnected)
        }
        |> distinctUntilChanged).start(next: { [weak self] conditions in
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

    /// The server may show the account online now. In the background too: an answer from a notification counts.
    func checkSoon() {
        guard self.conditions.hidesOnline && self.conditions.isConnected else {
            return
        }
        if self.isChecking {
            self.needsAnotherCheck = true
            return
        }
        if let nextCheckAt = self.nextCheckAt, nextCheckAt <= CACurrentMediaTime() + PGGhostOfflinePlan.afterActivity {
            return
        }
        self.schedule(after: PGGhostOfflinePlan.afterActivity)
    }

    private func update(_ conditions: Conditions) {
        let previous = self.conditions
        self.conditions = conditions
        if conditions.areMet {
            if !previous.areMet {
                self.schedule(after: self.plan.restart())
            }
            return
        }
        if previous.areMet {
            self.cancelTimer()
            if !conditions.isInForeground && conditions.hidesOnline {
                // The app leaves the screen: what was done last must not stay as "online".
                self.check()
            }
        }
    }

    private func cancelTimer() {
        self.timer?.invalidate()
        self.timer = nil
        self.nextCheckAt = nil
    }

    private func schedule(after delay: Double) {
        self.cancelTimer()
        let timer = SwiftSignalKit.Timer(timeout: delay, repeat: false, completion: { [weak self] in
            self?.check()
        }, queue: Queue.mainQueue())
        self.timer = timer
        self.nextCheckAt = CACurrentMediaTime() + delay
        timer.start()
    }

    private func check() {
        self.cancelTimer()
        guard let account = self.account else {
            return
        }
        let accountId = self.accountId
        self.isChecking = true
        self.needsAnotherCheck = false
        self.checkDisposable.set((PGOwnPresenceRequest.hideIfOnline(account: account, shouldHide: {
            return PGGhostPresence.shared.hidesOnline(account: accountId)
        })
        |> deliverOnMainQueue).start(next: { [weak self] presence in
            self?.didCheck(wasOnline: presence?.wasOnline ?? false, isOnline: presence?.isOnline ?? false)
        }))
    }

    private func didCheck(wasOnline: Bool, isOnline: Bool) {
        self.isChecking = false
        let delay = self.plan.next(wasOnline: wasOnline, isOnline: isOnline)
        if self.conditions.areMet {
            self.schedule(after: delay)
        }
        if self.needsAnotherCheck {
            self.needsAnotherCheck = false
            self.checkSoon()
        }
    }
}
