import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import TelegramStringFormatting
import AccountContext
import TooltipUI
import PGCore
import PGHooks
import PGFeaturesShared

/// The «when?» badge after the username in the Settings header (OWN1108-B item 8): shown while ghost
/// mode and «Не показывать онлайн» are on. A tap tells when other people last saw the account online —
/// what they see while ghost mode hides it. The source is the server (the account's own `was_online`,
/// asked on every tap: the client keeps no presence of its own). An "online" it should not show is taken
/// off first, and the answer after that is told. If the server does not answer: the moment PureGram last
/// stopped showing the account online in this launch.
enum PGGhostLastSeenBadge {
    private static var refreshDisposables: [PGAccountID: Disposable] = [:]

    static func register() {
        PGPeerInfoStatusBadgeHooks.action.register({ request in
            guard request.isSettings, request.peer.id == request.context.account.peerId else {
                return nil
            }
            let account = request.context.account.id.pg
            guard PGGhostLastSeenBadge.isShown(account: account) else {
                return nil
            }
            let context = request.context
            return { sourceView, controller in
                PGGhostLastSeenBadge.showTooltip(context: context, sourceView: sourceView, controller: controller)
            }
        })

        // The Settings tab is rebuilt (and its header asks again) when the badge appears or goes.
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            let account = context.account.id.pg
            PGGhostLastSeenBadge.refreshDisposables[account]?.dispose()
            PGGhostLastSeenBadge.refreshDisposables[account] = (combineLatest(PGGhostSettings.isEnabled.signal(for: account), PGGhostSettings.hideOnline.signal(for: account))
            |> map { isEnabled, hideOnline -> Bool in
                return isEnabled && hideOnline
            }
            |> distinctUntilChanged
            |> deliverOnMainQueue).start(next: { _ in
                PGSettingsTabHooks.invalidate()
            })
        })
    }

    /// Snapshot reads only: asked on every layout of the header.
    static func isShown(account: PGAccountID) -> Bool {
        return PGGhostSettings.isEnabled.value(for: account) && PGGhostSettings.hideOnline.value(for: account)
    }

    private static func showTooltip(context: AccountContext, sourceView: UIView, controller: ViewController?) {
        guard let controller else {
            return
        }
        let account = context.account.id.pg
        let _ = (PGOwnPresenceRequest.hideIfOnline(account: context.account, shouldHide: {
            return PGGhostPresence.shared.hidesOnline(account: account)
        })
        |> timeout(6.0, queue: Queue.mainQueue(), alternate: .single(nil))
        |> take(1)
        |> deliverOnMainQueue).start(next: { [weak controller, weak sourceView] presence in
            guard let controller, let sourceView, sourceView.window != nil else {
                return
            }
            let presentationData = context.sharedContext.currentPresentationData.with { $0 }
            let text = PGGhostLastSeenBadge.text(presence: presence, account: account, presentationData: presentationData)
            let sourceFrame = sourceView.convert(sourceView.bounds, to: controller.view)
            controller.present(TooltipScreen(account: context.account, sharedContext: context.sharedContext, text: .plain(text: text), style: .default, icon: nil, location: .point(sourceFrame, .top), shouldDismissOnTouch: { _, _ in
                return .dismiss(consume: false)
            }), in: .current)
        })
    }

    private static func text(presence: PGOwnPresence?, account: PGAccountID, presentationData: PresentationData) -> String {
        let now = Int32(Date().timeIntervalSince1970)
        let strings = presentationData.strings
        let dateTimeFormat = presentationData.dateTimeFormat
        let status: String
        if let presence {
            // The server's time may be a little ahead of the device's clock: its "offline since" is then in
            // the future here, which would read as "online".
            var relativeTo = now
            if !presence.isOnline, case let .present(until) = presence.presence.status {
                relativeTo = max(now, until + 1)
            }
            status = PGStrings.GhostMode.LastSeen.server(status: stringAndActivityForUserPresence(strings: strings, dateTimeFormat: dateTimeFormat, presence: presence.presence, relativeTo: relativeTo, expanded: true).0)
            if presence.isOnline && PGGhostPresence.shared.hidesOnline(account: account) {
                return status + "\n" + PGStrings.GhostMode.LastSeen.otherDevice
            }
        } else if PGGhostPresence.shared.isShowingOnline(account: account) {
            status = PGStrings.GhostMode.LastSeen.onlineNow
        } else if let lastSent = PGGhostPresence.shared.lastOnlineSent(account: account) {
            let sentPresence = EnginePeer.Presence(status: .present(until: Int32(lastSent)), lastActivity: 0)
            status = PGStrings.GhostMode.LastSeen.fallback(status: stringAndActivityForUserPresence(strings: strings, dateTimeFormat: dateTimeFormat, presence: sentPresence, relativeTo: now, expanded: true).0)
        } else {
            status = PGStrings.GhostMode.LastSeen.unknown
        }
        return status + "\n" + PGStrings.GhostMode.LastSeen.privacyNote
    }
}
