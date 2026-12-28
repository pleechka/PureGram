import Foundation
import UIKit
import Display
import AppBundle
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import ContextUI
import GiftViewScreen
import PGCore
import PGHooks

// Fake gifts on the profile: the own profile's gift list gets the account's fake gifts (filters,
// pinning and hidden ones respected), hide and pin on a fake are handled locally, and
// the "…" menu of any gift's screen offers "Add to my profile" (or "Edit" / "Delete" on a
// fake). The gate comes first: with the feature off nothing is read.

enum PGFakeGiftsHooks {
    static func register() {
        PGAccountHooks.accountWillStart.register({ start in
            PGFakeGiftsStore.shared.accountWillStart(start)
        })
        PGAccountHooks.accountWillBeRemoved.register({ id in
            PGFakeGiftsStore.shared.accountWillBeRemoved(id)
        })

        PGGiftHooks.profileGifts.register({ state, query in
            guard PGFakeGiftsSettings.isEnabled.value, query.collectionId == nil, query.peerId == query.account.peerId else {
                return
            }
            let fakes = PGFakeGiftsStore.shared.resolvedGifts(accountPeerId: query.peerId)
            if fakes.isEmpty {
                return
            }
            PGFakeGiftsStore.shared.refreshIfNeeded(account: query.account)
            pgInsertFakeGifts(&state, fakes: fakes)
        })

        PGGiftHooks.localGiftAction.register({ reference, action, query in
            guard PGFakeGiftsSettings.isEnabled.value, let localId = PGFakeGiftsStore.localId(of: reference, accountPeerId: query.account.peerId) else {
                return false
            }
            switch action {
            case let .setSavedToProfile(saved):
                PGFakeGiftsStore.shared.updateFlags(accountPeerId: query.account.peerId, localId: localId, savedToProfile: saved, pinnedToTop: saved ? nil : false)
            case let .setPinnedToTop(pinned):
                PGFakeGiftsStore.shared.updateFlags(accountPeerId: query.account.peerId, localId: localId, savedToProfile: pinned ? true : nil, pinnedToTop: pinned)
            }
            return true
        })

        // A fake takes no slot of the server's pin limit and never reaches the server's pinned list.
        PGGiftHooks.isLocalGift.register({ reference, account in
            return PGFakeGiftsSettings.isEnabled.value && PGFakeGiftsStore.localId(of: reference, accountPeerId: account.peerId) != nil
        })

        PGGiftViewHooks.menuItems.register({ menuContext in
            return pgFakeGiftMenuItems(menuContext)
        })
        PGGiftViewHooks.isLocalGift.register({ menuContext in
            return PGFakeGiftsStore.localId(of: menuContext.reference, accountPeerId: menuContext.context.account.peerId) != nil
        })

        PGFakeGiftsPendingPoints.register()
    }
}

// MARK: - The profile's list

/// Whether a fake gift is shown under the list's filter.
func pgFakeGiftMatches(_ gift: ProfileGiftsContext.State.StarGift, filter: ProfileGiftsContext.Filters) -> Bool {
    if gift.savedToProfile {
        if !filter.contains(.displayed) {
            return false
        }
    } else if !filter.contains(.hidden) {
        return false
    }
    switch gift.gift {
    case .unique:
        return filter.contains(.unique)
    case let .generic(generic):
        if generic.availability != nil {
            return filter.contains(.limitedUpgradable) || filter.contains(.limitedNonUpgradable)
        }
        return filter.contains(.unlimited)
    }
}

/// Pinned fakes after the real pinned gifts; the others by date among the real ones when the list
/// is sorted by date, after them otherwise.
func pgMergeFakeGifts(_ real: [ProfileGiftsContext.State.StarGift], fakes: [ProfileGiftsContext.State.StarGift], byDate: Bool) -> [ProfileGiftsContext.State.StarGift] {
    if fakes.isEmpty {
        return real
    }
    var pinnedCount = 0
    while pinnedCount < real.count && real[pinnedCount].pinnedToTop {
        pinnedCount += 1
    }
    var result = Array(real.prefix(pinnedCount))
    result.append(contentsOf: fakes.filter { $0.pinnedToTop })
    var rest = Array(real.dropFirst(pinnedCount))
    let others = fakes.filter { !$0.pinnedToTop }
    if byDate {
        for fake in others {
            if let index = rest.firstIndex(where: { $0.date < fake.date }) {
                rest.insert(fake, at: index)
            } else {
                rest.append(fake)
            }
        }
    } else {
        rest.append(contentsOf: others)
    }
    result.append(contentsOf: rest)
    return result
}

func pgInsertFakeGifts(_ state: inout ProfileGiftsContext.State, fakes: [ProfileGiftsContext.State.StarGift]) {
    let shown = fakes.filter { pgFakeGiftMatches($0, filter: state.filter) }
    state.gifts = pgMergeFakeGifts(state.gifts, fakes: fakes, byDate: true)
    state.filteredGifts = pgMergeFakeGifts(state.filteredGifts, fakes: shown, byDate: state.sorting == .date)
    state.count = (state.count ?? 0) + Int32(shown.count)
}

// MARK: - The gift screen's «…»

private func pgFakeGiftMenuItems(_ menuContext: PGGiftViewMenuContext) -> [ContextMenuItem] {
    guard PGFakeGiftsSettings.isEnabled.value else {
        return []
    }
    let context = menuContext.context
    let accountPeerId = context.account.peerId
    weak let controller = menuContext.controller

    if let localId = PGFakeGiftsStore.localId(of: menuContext.reference, accountPeerId: accountPeerId) {
        return [
            .action(ContextMenuActionItem(text: PGStrings.FakeGifts.Menu.edit, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Edit"), color: theme.contextMenu.primaryColor)
            }, action: { contextController, _ in
                contextController?.dismiss(completion: nil)
                pgOpenFakeGiftEditor(context: context, localId: localId, from: controller)
            })),
            .action(ContextMenuActionItem(text: PGStrings.FakeGifts.Menu.delete, textColor: .destructive, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Delete"), color: theme.contextMenu.destructiveColor)
            }, action: { contextController, _ in
                contextController?.dismiss(completion: nil)
                PGFakeGiftsStore.shared.remove(accountPeerId: accountPeerId, localId: localId)
                controller?.dismiss(animated: true)
            }))
        ]
    }

    let gift = menuContext.gift
    let fromPeerId = menuContext.nameHidden ? nil : menuContext.fromPeerId
    let nameHidden = menuContext.nameHidden
    let text = menuContext.text
    let entities = menuContext.entities
    let number = menuContext.number
    return [
        .action(ContextMenuActionItem(text: PGStrings.FakeGifts.Menu.add, icon: { theme in
            return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Gift"), color: theme.contextMenu.primaryColor)
        }, action: { contextController, _ in
            contextController?.dismiss(completion: nil)
            let date = Int32(Date().timeIntervalSince1970)
            PGFakeGiftsStore.shared.add(accountPeerId: accountPeerId, gift: gift, fromPeer: fromPeerId == accountPeerId ? nil : fromPeerId, nameHidden: nameHidden, date: date, text: text, entities: entities, number: number, completion: { localId in
                guard let localId = localId else {
                    return
                }
                pgPEPresentToast(context: context, from: controller, text: PGStrings.FakeGifts.Toast.added, actionTitle: PGStrings.FakeGifts.Toast.edit, action: {
                    pgOpenFakeGiftEditor(context: context, localId: localId, from: controller)
                })
            })
        }))
    ]
}

/// Closes the gift screen (a sheet over the stack) and opens the editor on the account's stack.
private func pgOpenFakeGiftEditor(context: AccountContext, localId: Int64, from controller: ViewController?) {
    let navigationController = (controller?.navigationController as? NavigationController) ?? pgProfileExportTopController(context: context)?.0
    controller?.dismiss(animated: true)
    navigationController?.pushViewController(pgMakeFakeGiftEditor(context: context, localId: localId))
}
