import Foundation
import UIKit
import SwiftSignalKit
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGFeaturesShared

/// «Призрак по расписанию», the app's side: turns ghost mode on and off when the chosen time starts and ends,
/// when a Focus with PureGram's filter comes on or goes off, and when a shortcut asks for it. Looks when the
/// app opens, when a setting or the clock changes and at the next start or end; nothing runs in between.
/// While the app is not running nothing leaves the device, and the first look comes before the first "online".
/// Main thread only.
enum PGGhostScheduleRunner {
    private static var timer: SwiftSignalKit.Timer?
    private static var settingsDisposable: Disposable?
    private static var isRunning = false
    /// The clock may be moved while the timer waits: never wait longer than this.
    private static let longestWait: Double = 6.0 * 60.0 * 60.0

    static func register() {
        PGAccountHooks.accountWillStart.register({ _ in
            Queue.mainQueue().async {
                PGGhostScheduleRunner.run()
            }
        }, order: 200)
        PGLifecycleHooks.applicationDidBecomeActive.register({
            PGGhostScheduleRunner.run()
        }, order: 100)
        for name in [UIApplication.significantTimeChangeNotification, Notification.Name.NSSystemTimeZoneDidChange, PGGhostIntentInbox.didChange] {
            let _ = NotificationCenter.default.addObserver(forName: name, object: nil, queue: OperationQueue.main, using: { _ in
                PGGhostScheduleRunner.run()
            })
        }
        self.settingsDisposable = (PGSettingsStore.shared.revision
        |> deliverOnMainQueue).start(next: { _ in
            PGGhostScheduleRunner.run()
        })
    }

    private static func run() {
        // Acting on the schedule changes settings, which asks for another run.
        if self.isRunning {
            return
        }
        self.isRunning = true
        defer {
            self.isRunning = false
        }

        let accounts = PGSettingsStore.shared.registeredAccounts
        PGGhostIntentInbox.takeRequests(accounts: accounts)
        for account in accounts {
            if let isEnabled = PGGhostSchedule.apply(account), let context = PGGhostAccounts.shared.context(for: account), UIApplication.shared.applicationState == .active {
                pgGhostToast(context: context, text: isEnabled ? PGStrings.GhostMode.Schedule.turnedOn : PGStrings.GhostMode.Schedule.turnedOff)
            }
        }

        self.timer?.invalidate()
        self.timer = nil
        guard let next = accounts.compactMap({ PGGhostSchedule.nextChange($0) }).min() else {
            return
        }
        let delay = min(PGGhostScheduleRunner.longestWait, max(1.0, next.timeIntervalSinceNow + 0.5))
        let timer = SwiftSignalKit.Timer(timeout: delay, repeat: false, completion: {
            PGGhostScheduleRunner.run()
        }, queue: Queue.mainQueue())
        self.timer = timer
        timer.start()
    }
}

/// What iOS asked PureGram's intents for (`Intents/PureGramIntents.swift`: the Focus filter and the
/// «Режим призрака» action of Shortcuts). They are linked into the app's executable, know nothing of the
/// features and may run before the accounts are there, so a request waits here until it is taken. The names
/// are repeated there.
enum PGGhostIntentInbox {
    static let didChange = Notification.Name("PureGramIntentsDidChange")
    private static let focusKey = "PureGramIntents.focus"
    private static let ghostModeKey = "PureGramIntents.ghostMode"

    static func takeRequests(accounts: [PGAccountID]) {
        let defaults = UserDefaults.standard
        if let isOn = defaults.object(forKey: PGGhostIntentInbox.focusKey) as? Bool {
            defaults.removeObject(forKey: PGGhostIntentInbox.focusKey)
            let isFocused = PGGhostSettings.focusSince.value > 0.0
            if isOn != isFocused {
                PGGhostSettings.focusSince.set(isOn ? Date().timeIntervalSince1970 : 0.0)
            }
        }
        if !accounts.isEmpty, let isOn = defaults.object(forKey: PGGhostIntentInbox.ghostModeKey) as? Bool {
            defaults.removeObject(forKey: PGGhostIntentInbox.ghostModeKey)
            for account in accounts {
                PGGhostPolicy.setEnabled(isOn, account: account)
            }
        }
    }
}
