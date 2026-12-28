import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGSettingsUI

/// Entry point of the PGNetworkSpoof feature module («Приватность › Подмены»). Owner: W3-5.
public enum PGNetworkSpoofModule {
    static let phoneTab = PGMenuTabID("networkSpoof.phone")
    static let profilesTab = PGMenuTabID("networkSpoof.profiles")

    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGNetworkSpoofSettings.declare()

        // Own number, on this device only. Hiding the number (W2-1, order 0) wins over replacing it.
        PGPeerInfoHooks.displayedPhoneNumber.register({ request in
            guard request.isAccountPeer else {
                return nil
            }
            let account = request.context.account.id.pg
            guard PGNetworkSpoofSettings.fakePhoneEnabled.value(for: account) else {
                return nil
            }
            let number = PGNetworkSpoofSettings.fakePhone.value(for: account)
            if number.isEmpty {
                return nil
            }
            return .replaced(number)
        }, order: 100)

        // Profile substitution: the whole target peer (namespace included) is opened, so the
        // profile's chat location, shared media and actions all belong to the target.
        PGPeerInfoHooks.redirectPeer.register({ context, peerId in
            if peerId == context.account.peerId {
                return nil
            }
            let account = context.account.id.pg
            guard PGNetworkSpoofSettings.profileRedirectEnabled.value(for: account) else {
                return nil
            }
            guard let target = PGNetworkSpoofSettings.profileRedirects.value(for: account)[peerId.pgKey.stringValue] else {
                return nil
            }
            let targetId = PeerId(pgKey: target)
            return targetId == peerId ? nil : targetId
        }, order: 0)

        PGNetworkSpoofModule.registerMenu()
    }

    private static func registerMenu() {
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: PGNetworkSpoofModule.phoneTab,
                parent: .tab(.privacySpoofing),
                title: { PGStrings.NetworkSpoof.Phone.title },
                makeScreen: { context in
                    return pgSpoofMakePhoneController(context: context.context)
                },
                searchKeywords: { [PGStrings.NetworkSpoof.Phone.keywords] }
            ),
            linkIn: .main(of: .privacySpoofing),
            order: 200,
            subtitle: { PGStrings.NetworkSpoof.Phone.info },
            icon: .bundle("Chat/Context Menu/Call"),
            label: { context in
                return PGNetworkSpoofSettings.fakePhoneEnabled.value(for: context.accountID) ? PGStrings.NetworkSpoof.Menu.on : PGStrings.NetworkSpoof.Menu.off
            }
        )
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: PGNetworkSpoofModule.profilesTab,
                parent: .tab(.privacySpoofing),
                title: { PGStrings.NetworkSpoof.Profiles.title },
                makeScreen: { context in
                    return pgSpoofMakeProfilesController(context: context.context)
                },
                searchKeywords: { [PGStrings.NetworkSpoof.Profiles.keywords] }
            ),
            linkIn: .main(of: .privacySpoofing),
            order: 300,
            subtitle: { PGStrings.NetworkSpoof.Profiles.info },
            icon: .bundle("Chat/Context Menu/User"),
            label: { context in
                return PGNetworkSpoofSettings.profileRedirectEnabled.value(for: context.accountID) ? PGStrings.NetworkSpoof.Menu.on : PGStrings.NetworkSpoof.Menu.off
            }
        )
    }
}
