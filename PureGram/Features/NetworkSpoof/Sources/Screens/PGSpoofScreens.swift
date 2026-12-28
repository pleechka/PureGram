import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import AlertUI
import PresentationDataUtils
import LocalizedPeerData
import PGCore

// Screens of «Подмены»: phone number, profile substitution. A typed number stays in the screen until
// «Готово»: nothing is written per keystroke.

func pgSpoofMakePhoneController(context: AccountContext) -> ViewController {
    let account = context.account.id.pg
    weak var weakController: ViewController?
    let draft = ValuePromise<String?>(nil, ignoreRepeated: true)
    let draftValue = Atomic<String?>(value: nil)

    let model = combineLatest(queue: .mainQueue(), PGNetworkSpoofSettings.fakePhoneEnabled.signal(for: account), PGNetworkSpoofSettings.fakePhone.signal(for: account), draft.get(), PGLocalization.shared.languageCodeSignal)
    |> map { enabled, number, draftText, _ -> PGSpoofScreenModel in
        var model = PGSpoofScreenModel(title: PGStrings.NetworkSpoof.Phone.title)
        model.sections.append([
            PGSpoofRow(id: "enabled", kind: .toggle(title: PGStrings.NetworkSpoof.Phone.enable, value: enabled, enabled: !number.isEmpty || enabled)),
            PGSpoofRow(id: "number.header", kind: .header(PGStrings.NetworkSpoof.Phone.numberHeader)),
            PGSpoofRow(id: "number", kind: .numberInput(title: "+", text: draftText ?? number, placeholder: "79991234567")),
            PGSpoofRow(id: "footer", kind: .footer(PGStrings.NetworkSpoof.Phone.footer))
        ])
        model.toggle["enabled"] = { value in
            PGNetworkSpoofSettings.fakePhoneEnabled.set(value, for: account)
        }
        model.text["number"] = { value in
            let digits = String(value.filter { $0.isASCII && $0.isNumber }.prefix(15))
            let _ = draftValue.swap(digits)
            draft.set(digits)
        }
        if draftText != nil {
            model.rightButton = (PGStrings.NetworkSpoof.done, {
                if let digits = draftValue.swap(nil) {
                    PGNetworkSpoofSettings.fakePhone.set(digits, for: account)
                    if digits.isEmpty {
                        PGNetworkSpoofSettings.fakePhoneEnabled.set(false, for: account)
                    }
                }
                draft.set(nil)
                weakController?.view.endEditing(true)
            })
        }
        return model
    }
    let controller = pgSpoofMakeListController(context: context, model: model)
    weakController = controller
    return controller
}

func pgSpoofMakeProfilesController(context: AccountContext) -> ViewController {
    let account = context.account.id.pg
    weak var weakController: ViewController?
    let push: (ViewController) -> Void = { controller in
        (weakController?.navigationController as? NavigationController)?.pushViewController(controller)
    }

    let redirects = PGNetworkSpoofSettings.profileRedirects.signal(for: account)
    let peers = redirects
    |> mapToSignal { redirects -> Signal<[EnginePeer.Id: EnginePeer], NoError> in
        var ids: [EnginePeer.Id] = []
        for (source, target) in redirects {
            if let key = PGPeerKey(string: source) {
                ids.append(PeerId(pgKey: key))
            }
            ids.append(PeerId(pgKey: target))
        }
        return context.engine.data.get(EngineDataMap(ids.map(TelegramEngine.EngineData.Item.Peer.Peer.init)))
        |> map { result -> [EnginePeer.Id: EnginePeer] in
            var peers: [EnginePeer.Id: EnginePeer] = [:]
            for (id, peer) in result {
                if let peer {
                    peers[id] = peer
                }
            }
            return peers
        }
    }

    let model = combineLatest(queue: .mainQueue(), PGNetworkSpoofSettings.profileRedirectEnabled.signal(for: account), redirects, peers, PGLocalization.shared.languageCodeSignal)
    |> map { enabled, redirects, peers, _ -> PGSpoofScreenModel in
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let name: (EnginePeer.Id) -> String = { id in
            return peers[id]?.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder) ?? PGStrings.NetworkSpoof.Profiles.unknownPeer
        }
        var model = PGSpoofScreenModel(title: PGStrings.NetworkSpoof.Profiles.title)
        model.sections.append([
            PGSpoofRow(id: "enabled", kind: .toggle(title: PGStrings.NetworkSpoof.Profiles.enable, value: enabled, enabled: true)),
            PGSpoofRow(id: "enabled.footer", kind: .footer(PGStrings.NetworkSpoof.Profiles.footer))
        ])
        model.toggle["enabled"] = { value in
            PGNetworkSpoofSettings.profileRedirectEnabled.set(value, for: account)
        }

        var rows: [PGSpoofRow] = [PGSpoofRow(id: "pairs.header", kind: .header(PGStrings.NetworkSpoof.Profiles.pairsHeader))]
        for source in redirects.keys.sorted() {
            guard let sourceKey = PGPeerKey(string: source), let target = redirects[source] else {
                continue
            }
            let rowId = "pair.\(source)"
            rows.append(PGSpoofRow(id: rowId, kind: .disclosure(title: PGStrings.NetworkSpoof.Profiles.pair(source: name(PeerId(pgKey: sourceKey)), target: name(PeerId(pgKey: target))), label: "")))
            model.tap[rowId] = {
                let alert = textAlertController(context: context, title: nil, text: PGStrings.NetworkSpoof.Profiles.removeConfirm, actions: [
                    TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
                    TextAlertAction(type: .destructiveAction, title: PGStrings.NetworkSpoof.Profiles.remove, action: {
                        var current = PGNetworkSpoofSettings.profileRedirects.value(for: account)
                        current.removeValue(forKey: source)
                        PGNetworkSpoofSettings.profileRedirects.set(current, for: account)
                    })
                ])
                weakController?.present(alert, in: .window(.root))
            }
        }
        rows.append(PGSpoofRow(id: "pairs.add", kind: .action(title: PGStrings.NetworkSpoof.Profiles.add, destructive: false, enabled: true)))
        model.tap["pairs.add"] = {
            let sourcePicker = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.excludeSavedMessages, .excludeSecretChats, .doNotSearchMessages], hasContactSelector: false, title: PGStrings.NetworkSpoof.Profiles.pickSource))
            sourcePicker.peerSelected = { [weak sourcePicker] sourcePeer, _ in
                let targetPicker = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.excludeSavedMessages, .excludeSecretChats, .doNotSearchMessages], hasContactSelector: false, title: PGStrings.NetworkSpoof.Profiles.pickTarget))
                targetPicker.peerSelected = { [weak targetPicker] targetPeer, _ in
                    if targetPeer.id != sourcePeer.id {
                        var current = PGNetworkSpoofSettings.profileRedirects.value(for: account)
                        current[sourcePeer.id.pgKey.stringValue] = targetPeer.id.pgKey
                        PGNetworkSpoofSettings.profileRedirects.set(current, for: account)
                        if !PGNetworkSpoofSettings.profileRedirectEnabled.value(for: account) {
                            PGNetworkSpoofSettings.profileRedirectEnabled.set(true, for: account)
                        }
                    }
                    targetPicker?.dismiss()
                }
                sourcePicker?.dismiss()
                push(targetPicker)
            }
            push(sourcePicker)
        }
        model.sections.append(rows)
        return model
    }
    let controller = pgSpoofMakeListController(context: context, model: model)
    weakController = controller
    return controller
}
