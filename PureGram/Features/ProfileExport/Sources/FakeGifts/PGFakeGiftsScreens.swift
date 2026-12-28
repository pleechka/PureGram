import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import LocalizedPeerData
import ItemListUI
import PGCore
import PGSettingsUI

// More › Fake gifts: the switch, the account's list, "Delete all". One editor for a gift
// (sender — a chat, anonymous or none; caption; date; shown / pinned; delete), reached from the list
// and from the gift's own «…».

enum PGFakeGiftsMenu {
    static func register() {
        PGMenuRegistry.register(PGMenuRow(
            id: "fakeGifts.isEnabled",
            section: .main(of: .moreFakeGifts),
            order: 100,
            title: { PGStrings.FakeGifts.Menu.enable },
            subtitle: { PGStrings.FakeGifts.Menu.enableInfo },
            kind: .toggle(.global(PGFakeGiftsSettings.isEnabled)),
            searchKeywords: { [PGStrings.FakeGifts.Menu.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "fakeGifts.list",
            section: .main(of: .moreFakeGifts),
            order: 200,
            title: { PGStrings.FakeGifts.Menu.list },
            subtitle: { PGStrings.FakeGifts.Menu.listInfo },
            icon: .bundle("Chat/Context Menu/Gift"),
            kind: .action({ context in
                // Tiles like the profile's «Gifts» tab, with the catalog behind «Добавить».
                context.push(PGFakeGiftsGridController(context: context.context))
            }),
            isVisible: { _ in PGFakeGiftsSettings.isEnabled.value },
            searchKeywords: { [PGStrings.FakeGifts.Menu.keywords] },
            label: { context in
                let count = PGFakeGiftsStore.shared.records(accountPeerId: context.context.account.peerId).count
                return count == 0 ? nil : "\(count)"
            }
        ))
    }
}

func pgFakeGiftTitle(_ gift: StarGift, number: Int32?) -> String {
    switch gift {
    case let .unique(uniqueGift):
        return "\(uniqueGift.title) #\(uniqueGift.number)"
    case let .generic(generic):
        let title = generic.title ?? PGStrings.FakeGifts.List.giftTitle
        if let number = number {
            return "\(title) #\(number)"
        }
        return title
    }
}

private let pgFakeGiftDateFormatter: DateFormatter = {
    let formatter = DateFormatter()
    formatter.dateStyle = .medium
    formatter.timeStyle = .short
    return formatter
}()

/// Main thread only (the formatter is shared by the screens).
func pgFakeGiftDateString(_ date: Int32) -> String {
    assert(Thread.isMainThread)
    pgFakeGiftDateFormatter.locale = Locale(identifier: PGLocalization.shared.languageCode)
    return pgFakeGiftDateFormatter.string(from: Date(timeIntervalSince1970: TimeInterval(date)))
}

func pgMakeFakeGiftsListScreen(context: AccountContext) -> ViewController {
    let accountPeerId = context.account.peerId
    weak var controllerRef: ItemListController?

    let model = combineLatest(queue: .mainQueue(), PGFakeGiftsStore.shared.recordsSignal(accountPeerId: accountPeerId), PGLocalization.shared.languageCodeSignal)
    |> map { records, _ -> PGPEScreenModel in
        var model = PGPEScreenModel(title: PGStrings.FakeGifts.List.title)
        var rows: [PGPERow] = [PGPERow(id: "header", kind: .header(PGStrings.FakeGifts.List.header))]
        if records.isEmpty {
            rows.append(PGPERow(id: "empty", kind: .info(PGStrings.FakeGifts.List.empty)))
        }
        for record in records {
            var label = pgFakeGiftDateString(record.date)
            if record.pinnedToTop {
                label = PGStrings.FakeGifts.List.pinned + " · " + label
            } else if !record.savedToProfile {
                label = PGStrings.FakeGifts.List.hidden + " · " + label
            }
            let id = "gift\(record.localId)"
            rows.append(PGPERow(id: id, kind: .disclosure(title: pgFakeGiftTitle(record.gift, number: record.number), label: label, icon: nil, enabled: true)))
            let localId = record.localId
            model.tap[id] = {
                controllerRef?.push(pgMakeFakeGiftEditor(context: context, localId: localId))
            }
        }
        rows.append(PGPERow(id: "footer", kind: .footer(PGStrings.FakeGifts.List.footer)))
        model.sections.append(rows)
        if !records.isEmpty {
            model.sections.append([PGPERow(id: "deleteAll", kind: .action(title: PGStrings.FakeGifts.List.deleteAll, destructive: true, enabled: true))])
            model.tap["deleteAll"] = {
                pgPEConfirmDestructive(context: context, from: controllerRef, title: PGStrings.FakeGifts.List.deleteAllTitle, text: PGStrings.FakeGifts.List.deleteAllText, confirm: PGStrings.FakeGifts.List.deleteAllConfirm, action: {
                    PGFakeGiftsStore.shared.removeAll(accountPeerId: accountPeerId)
                })
            }
        }
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller
    return controller
}

/// The editor works on a draft; "Done" writes it once.
func pgMakeFakeGiftEditor(context: AccountContext, localId: Int64) -> ViewController {
    let accountPeerId = context.account.peerId
    weak var controllerRef: ItemListController?

    guard let initial = PGFakeGiftsStore.shared.records(accountPeerId: accountPeerId).first(where: { $0.localId == localId }) else {
        return pgMakeFakeGiftsListScreen(context: context)
    }
    let draft = ValuePromise<PGFakeGiftRecord>(initial, ignoreRepeated: true)
    let draftValue = Atomic<PGFakeGiftRecord>(value: initial)
    let updateDraft: ((inout PGFakeGiftRecord) -> Void) -> Void = { transform in
        var value = draftValue.with { $0 }
        transform(&value)
        let _ = draftValue.swap(value)
        draft.set(value)
    }

    let sender: Signal<EnginePeer?, NoError> = draft.get()
    |> map { record -> EnginePeer.Id? in
        return record.fromPeer.map(PeerId.init(pgKey:))
    }
    |> distinctUntilChanged
    |> mapToSignal { peerId -> Signal<EnginePeer?, NoError> in
        guard let peerId = peerId else {
            return .single(nil)
        }
        return context.engine.data.get(TelegramEngine.EngineData.Item.Peer.Peer(id: peerId))
    }

    let model = combineLatest(queue: .mainQueue(), draft.get(), sender, PGLocalization.shared.languageCodeSignal)
    |> map { record, senderPeer, _ -> PGPEScreenModel in
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        var model = PGPEScreenModel(title: pgFakeGiftTitle(record.gift, number: record.number))

        let senderLabel: String
        if record.nameHidden {
            senderLabel = PGStrings.FakeGifts.Editor.anonymous
        } else if let senderPeer = senderPeer {
            senderLabel = senderPeer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder)
        } else {
            senderLabel = PGStrings.FakeGifts.Editor.noSender
        }
        model.sections.append([
            PGPERow(id: "senderHeader", kind: .header(PGStrings.FakeGifts.Editor.senderHeader)),
            PGPERow(id: "sender", kind: .peer(title: PGStrings.FakeGifts.Editor.sender, label: senderLabel, peer: record.nameHidden ? nil : senderPeer))
        ])
        model.tap["sender"] = {
            pgPEPresentActionSheet(context: context, from: controllerRef, buttons: [
                (title: PGStrings.FakeGifts.Editor.chooseSender, isDestructive: false, action: {
                    let picker = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.excludeSecretChats, .doNotSearchMessages], hasContactSelector: true, title: PGStrings.FakeGifts.Editor.chooseSender))
                    picker.peerSelected = { [weak picker] peer, _ in
                        updateDraft { record in
                            record.fromPeer = peer.id.pgKey
                            record.nameHidden = false
                        }
                        picker?.dismiss()
                    }
                    controllerRef?.push(picker)
                }),
                (title: PGStrings.FakeGifts.Editor.anonymous, isDestructive: false, action: {
                    updateDraft { record in
                        record.nameHidden = true
                    }
                }),
                (title: PGStrings.FakeGifts.Editor.noSender, isDestructive: false, action: {
                    updateDraft { record in
                        record.fromPeer = nil
                        record.nameHidden = false
                    }
                })
            ])
        }

        model.sections.append([
            PGPERow(id: "captionHeader", kind: .header(PGStrings.FakeGifts.Editor.captionHeader)),
            PGPERow(id: "caption", kind: .multilineInput(text: record.text ?? "", placeholder: PGStrings.FakeGifts.Editor.captionPlaceholder))
        ])
        model.text["caption"] = { text in
            updateDraft { record in
                let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
                if record.text != text {
                    // A typed caption has no entities of its own.
                    record.entities = nil
                }
                record.text = trimmed.isEmpty ? nil : text
            }
        }

        model.sections.append([
            PGPERow(id: "dateHeader", kind: .header(PGStrings.FakeGifts.Editor.dateHeader)),
            PGPERow(id: "date", kind: .disclosure(title: PGStrings.FakeGifts.Editor.date, label: pgFakeGiftDateString(record.date), icon: nil, enabled: true))
        ])
        model.tap["date"] = {
            let now = Int32(Date().timeIntervalSince1970)
            let day: Int32 = 24 * 60 * 60
            let presets: [(String, Int32)] = [
                (PGStrings.FakeGifts.Editor.dateNow, now),
                (PGStrings.FakeGifts.Editor.dateYesterday, now - day),
                (PGStrings.FakeGifts.Editor.dateWeek, now - 7 * day),
                (PGStrings.FakeGifts.Editor.dateMonth, now - 30 * day),
                (PGStrings.FakeGifts.Editor.dateYear, now - 365 * day)
            ]
            pgPEPresentActionSheet(context: context, from: controllerRef, buttons: presets.map { preset in
                return (title: preset.0, isDestructive: false, action: {
                    updateDraft { record in
                        record.date = preset.1
                    }
                })
            })
        }

        model.sections.append([
            PGPERow(id: "shown", kind: .toggle(title: PGStrings.FakeGifts.Editor.shown, value: record.savedToProfile, enabled: true)),
            PGPERow(id: "pinned", kind: .toggle(title: PGStrings.FakeGifts.Editor.pinned, value: record.pinnedToTop, enabled: true)),
            PGPERow(id: "flagsFooter", kind: .footer(PGStrings.FakeGifts.Editor.flagsFooter))
        ])
        model.toggle["shown"] = { value in
            updateDraft { record in
                record.savedToProfile = value
                if !value {
                    record.pinnedToTop = false
                }
            }
        }
        model.toggle["pinned"] = { value in
            updateDraft { record in
                record.pinnedToTop = value
                if value {
                    record.savedToProfile = true
                }
            }
        }

        model.sections.append([PGPERow(id: "delete", kind: .action(title: PGStrings.FakeGifts.Editor.delete, destructive: true, enabled: true))])
        model.tap["delete"] = {
            pgPEConfirmDestructive(context: context, from: controllerRef, title: PGStrings.FakeGifts.Editor.deleteTitle, text: PGStrings.FakeGifts.Editor.deleteText, confirm: PGStrings.FakeGifts.Editor.delete, action: {
                PGFakeGiftsStore.shared.remove(accountPeerId: accountPeerId, localId: localId)
                controllerRef?.dismiss()
            })
        }

        model.rightButton = (title: presentationData.strings.Common_Done, enabled: true, action: {
            let value = draftValue.with { $0 }
            PGFakeGiftsStore.shared.update(accountPeerId: accountPeerId, localId: localId, { record in
                record = value
            })
            controllerRef?.dismiss()
        })
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller
    return controller
}
