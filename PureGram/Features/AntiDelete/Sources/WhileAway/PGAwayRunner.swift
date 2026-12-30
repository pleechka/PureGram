import Foundation
import QuartzCore
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import UndoUI
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared

/// Notices a long absence and, once Telegram has caught up, shows what happened meanwhile. Main thread.
final class PGAwayRunner {
    static let shared = PGAwayRunner()

    /// Telegram reports the state it had before the app was suspended for a moment.
    private static let settlingTime = 2.0
    /// The changes reach the index a little later than the messages.
    private static let indexTime = 1.0
    private static let noticeTime = 10.0

    private weak var sharedContext: SharedAccountContext?
    /// The beginning of an absence that has no summary yet.
    private var from: Int32?
    /// The notice on the screen.
    private var notice: (from: Int32, hidesAt: Double)?
    private let disposable = MetaDisposable()

    private init() {
    }

    static func register() {
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGAwayRunner.shared.sharedContext = context.sharedContext
            PGAwayRunner.shared.start()
        })
        PGLifecycleHooks.applicationDidBecomeActive.register({
            PGAwayRunner.shared.didBecomeActive()
        })
        PGLifecycleHooks.applicationDidEnterBackground.register({
            PGAwayRunner.shared.didEnterBackground()
        })
    }

    private static var now: Int32 {
        return Int32(Date().timeIntervalSince1970)
    }

    private func didEnterBackground() {
        self.disposable.set(nil)
        // Left again before the summary was ready or read: it is the same absence.
        let unread: Int32? = self.notice.flatMap { $0.hidesAt > CACurrentMediaTime() ? $0.from : nil }
        self.notice = nil
        PGAwaySettings.leftAt.set(Int(self.from ?? unread ?? PGAwayRunner.now))
        PGSettingsStore.shared.flush()
        self.from = nil
    }

    private func didBecomeActive() {
        let leftAt = Int32(clamping: PGAwaySettings.leftAt.value)
        if leftAt == 0 {
            // Back from a system alert or the notification center.
            return
        }
        // Without this a crash would count the time spent in the app as an absence.
        PGAwaySettings.leftAt.set(0)
        guard PGAwaySettings.enabled.value, let period = PGAwayPeriod(leftAt: leftAt, returnedAt: PGAwayRunner.now, minimum: PGAwaySettings.minimumSeconds) else {
            return
        }
        self.from = period.from
        self.start()
    }

    private func start() {
        guard let from = self.from, let sharedContext = self.sharedContext else {
            return
        }
        let summaries = sharedContext.activeAccountContexts
        |> filter { $0.primary != nil }
        |> take(1)
        |> mapToSignal { active -> Signal<(AccountContext, PGAwaySummary), NoError> in
            guard let primary = active.primary else {
                return .complete()
            }
            for (_, context, _) in active.accounts where context.account.id != primary.account.id {
                // Shown on that account's own screen; the notice is about the open one.
                let _ = PGAwayRunner.summary(context: context, from: from).start()
            }
            return PGAwayRunner.summary(context: primary, from: from)
            |> map { summary in
                return (primary, summary)
            }
        }
        |> mapToSignal { context, summary -> Signal<(AccountContext, PGAwaySummary), NoError> in
            // Behind the passcode nobody would see it.
            return context.sharedContext.appLockContext.isPasscodeLocked
            |> filter { !$0 }
            |> take(1)
            |> map { _ in
                return (context, summary)
            }
        }
        self.disposable.set((summaries
        |> deliverOnMainQueue).start(next: { [weak self] context, summary in
            guard let self else {
                return
            }
            self.from = nil
            if !summary.isEmpty {
                self.show(summary, from: from, context: context)
            }
        }))
    }

    /// Waits until the account is up to date, and remembers the absence if something happened in it.
    private static func summary(context: AccountContext, from: Int32) -> Signal<PGAwaySummary, NoError> {
        let account = context.account.id.pg
        let postbox = context.account.postbox
        let isOnline = context.account.networkState
        |> filter { state in
            if case .online = state {
                return true
            }
            return false
        }
        |> take(1)
        return isOnline
        |> delay(PGAwayRunner.settlingTime, queue: .mainQueue())
        |> mapToSignal { _ -> Signal<PGAwaySummary, NoError> in
            return postbox.transaction { transaction -> PGAwaySummary in
                let period = PGAwayPeriod(from: from, to: PGAwayRunner.now)
                let summary = PGAwaySummary.collect(transaction, account: account, period: period)
                if !summary.isEmpty {
                    PGAwaySettings.lastFrom.set(Int(period.from), for: account)
                    PGAwaySettings.lastTo.set(Int(period.to), for: account)
                }
                return summary
            }
            |> delay(PGAwayRunner.indexTime, queue: .mainQueue())
        }
    }

    /// Above every screen: people open a chat right after they return, and a notice of the chat list would go with it.
    private func show(_ summary: PGAwaySummary, from: Int32, context: AccountContext) {
        guard let window = context.sharedContext.mainWindow, let navigationController = window.viewController as? NavigationController else {
            return
        }
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let controller = UndoOverlayController(presentationData: presentationData, content: .info(title: PGStrings.Away.title, text: summary.shortText, timeout: PGAwayRunner.noticeTime, customUndoText: PGStrings.Away.Toast.open), elevatedLayout: true, action: { [weak self, weak navigationController] action in
            if case .undo = action {
                self?.notice = nil
                pgOpenMenuTab(.awayLast, context: context, push: { screen in
                    navigationController?.pushViewController(screen)
                })
            }
            return false
        })
        controller.keepOnParentDismissal = true
        self.notice = (from, CACurrentMediaTime() + PGAwayRunner.noticeTime)
        window.present(controller, on: .root)
    }
}
