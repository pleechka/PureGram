import Foundation
import SwiftSignalKit
import Display
import AccountContext
import PresentationDataUtils
import PGCore
import PGHooks
import PGSettingsUI

/// «Доступна новая версия»: `updates.json` in PureGram's repository names the newest build. The request says nothing
/// about the user, and nothing is downloaded: «Обновить» opens the place the build is taken from.
public enum PGUpdatesModule {
    private static let listURL = "https://raw.githubusercontent.com/pleechka/PureGram/main/updates.json"

    private static let isEnabled = PGSetting<Bool>("updates.isEnabled", default: true)
    private static let remindedBuild = PGSetting<Int>("updates.remindedBuild", default: 0, flags: [.noExport])
    private static let remindedAt = PGSetting<Double>("updates.remindedAt", default: 0.0, flags: [.noExport])

    // Main thread only.
    private static weak var context: AccountContext?
    private static var isShown = false
    private static let offerDisposable = MetaDisposable()

    private static var currentBuild: Int {
        return (Bundle.main.infoDictionary?["CFBundleVersion"] as? String).flatMap { Int($0) } ?? Int.max
    }

    public static func register() {
        assert(Thread.isMainThread)
        let _ = PGUpdatesModule.isEnabled
        let _ = PGUpdatesModule.remindedBuild
        let _ = PGUpdatesModule.remindedAt

        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGUpdatesModule.context = context
        })
        PGForegroundTaskScheduler.shared.register(id: "updates.check", minimumInterval: 60.0 * 60.0, delay: 3.0, task: { done in
            guard PGUpdatesModule.isEnabled.value else {
                done()
                return EmptyDisposable
            }
            return PGUpdatesModule.load(isUserInitiated: false).start(next: { update in
                PGUpdatesModule.offerWhenPossible(update)
                done()
            }, error: { _ in
                done()
            })
        })

        PGMenuRegistry.register(PGMenuRow(
            id: "updates.check",
            section: .aboutInfo,
            order: 110,
            title: { PGStrings.Updates.Menu.check },
            icon: .bundle("Chat/Context Menu/Reload"),
            kind: .action({ menuContext in
                let _ = PGUpdatesModule.load(isUserInitiated: true).start(next: { update in
                    if update.build > PGUpdatesModule.currentBuild {
                        PGUpdatesModule.offer(update, context: menuContext.context)
                    } else {
                        menuContext.presentToast(PGStrings.Updates.Menu.latest)
                    }
                }, error: { _ in
                    menuContext.presentToast(PGStrings.Updates.Menu.failed)
                })
            }),
            searchKeywords: { [PGStrings.Updates.Menu.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "updates.isEnabled",
            section: .aboutInfo,
            order: 120,
            title: { PGStrings.Updates.Menu.notify },
            subtitle: { PGStrings.Updates.Menu.notifyInfo },
            icon: .bundle("Chat/Context Menu/Notifications"),
            kind: .toggle(.global(PGUpdatesModule.isEnabled)),
            searchKeywords: { [PGStrings.Updates.Menu.keywords] }
        ))
    }

    private static func load(isUserInitiated: Bool) -> Signal<PGUpdate, PGNetworkError> {
        guard let url = URL(string: PGUpdatesModule.listURL) else {
            return .fail(.network)
        }
        return PGNetwork.shared.fetch(PGNetworkRequest(url: url, maxBytes: 64 * 1024, isUserInitiated: isUserInitiated))
        |> mapToSignal { response -> Signal<PGUpdate, PGNetworkError> in
            guard let data = response.data, let update = PGUpdate.parse(data, platform: "ios") else {
                return .fail(.network)
            }
            return .single(update)
        }
        |> deliverOnMainQueue
    }

    private static func offerWhenPossible(_ update: PGUpdate) {
        guard !PGUpdatesModule.isShown, let context = PGUpdatesModule.context else {
            return
        }
        let last = PGUpdateReminder(build: PGUpdatesModule.remindedBuild.value, date: PGUpdatesModule.remindedAt.value)
        guard PGUpdateReminder.isDue(update, currentBuild: PGUpdatesModule.currentBuild, last: last, now: Date().timeIntervalSince1970) else {
            return
        }
        PGUpdatesModule.offerDisposable.set((combineLatest(queue: .mainQueue(), context.sharedContext.applicationBindings.applicationIsActive, context.sharedContext.appLockContext.isPasscodeLocked)
        |> filter { isActive, isLocked in
            return isActive && !isLocked
        }
        |> take(1)
        |> deliverOnMainQueue).start(next: { _ in
            PGUpdatesModule.offer(update, context: context)
        }))
    }

    private static func offer(_ update: PGUpdate, context: AccountContext) {
        if PGUpdatesModule.isShown {
            return
        }
        PGUpdatesModule.isShown = true
        PGUpdatesModule.remindedBuild.set(update.build)
        PGUpdatesModule.remindedAt.set(Date().timeIntervalSince1970)

        var text = "PureGram \(update.version) (\(update.build))"
        let changes = update.changes(languageCode: PGLocalization.shared.languageCode)
        if !changes.isEmpty {
            text += "\n\n" + changes.map { "• \($0)" }.joined(separator: "\n")
        }
        context.sharedContext.mainWindow?.present(textAlertController(context: context, title: PGStrings.Updates.Offer.title, text: text, actions: [
            TextAlertAction(type: .genericAction, title: PGStrings.Updates.Offer.later, action: {
                PGUpdatesModule.isShown = false
            }),
            TextAlertAction(type: .defaultAction, title: PGStrings.Updates.Offer.update, action: {
                PGUpdatesModule.isShown = false
                PGUpdatesModule.open(update.url, context: context)
            })
        ], dismissOnOutsideTap: false), on: .root)
    }

    private static func open(_ url: URL, context: AccountContext) {
        guard url.host == "t.me", let navigationController = context.sharedContext.mainWindow?.viewController as? NavigationController else {
            context.sharedContext.applicationBindings.openUrl(url.absoluteString)
            return
        }
        pgOpenTelegramLink(context: context, url: url.absoluteString, navigationController: navigationController, present: { controller in
            context.sharedContext.mainWindow?.present(controller, on: .root)
        })
    }
}
