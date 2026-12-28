import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import AccountContext
import ItemListUI
import PresentationDataUtils
import PGCore
import PGFeaturesShared

enum PGMaskLibraryTarget {
    /// The user's own choice for round videos and calls.
    case current
    /// The anonymous mode's mask.
    case anonymous
}

/// What the library screen shows: refreshed by the stores' signals, read by the content closure.
private final class PGMaskLibraryState {
    var userEntries: [PGMaskStoreEntry] = []
    var catalogEntries: [PGMaskCatalogEntry] = []
    var cacheSize: Int64?
}

/// «Маски»: pick a mask (built-in, own, from the catalog) and manage the catalog cache. Opening it
/// refreshes the catalog if it is stale (only while masks are in use); nothing else touches the
/// network, and the cache size is computed once in the background, not on every update.
func pgMakeMaskLibraryScreen(context: AccountContext, target: PGMaskLibraryTarget) -> ViewController {
    let state = PGMaskLibraryState()
    let accountId = context.account.id.pg
    let refresh = ValuePromise<Int>(0, ignoreRepeated: false)
    var refreshValue = 0
    let bump = {
        refreshValue += 1
        refresh.set(refreshValue)
    }
    let extra: Signal<Void, NoError> = combineLatest(
        PGMaskStore.shared.entries,
        PGMaskCatalog.shared.entries,
        PGMaskEngine.shared.changes.get(),
        refresh.get()
    )
    |> deliverOnMainQueue
    |> map { userEntries, catalogEntries, _, _ -> Void in
        state.userEntries = userEntries
        state.catalogEntries = catalogEntries
        return Void()
    }

    weak var controllerRef: ViewController?
    let languageCode = { PGLocalization.shared.languageCode }

    let currentSelection: () -> PGMaskSelection = {
        switch target {
        case .current:
            return PGMaskSelection(storage: PGMaskSettings.selection.value)
        case .anonymous:
            return PGMaskSelection(storage: PGAnonymousMode.mask.value)
        }
    }
    let select: (PGMaskSelection) -> Void = { selection in
        switch target {
        case .current:
            PGMaskEngine.shared.select(selection, account: accountId)
        case .anonymous:
            PGAnonymousMode.mask.set(selection.storage)
            PGMaskEngine.shared.retry(selection)
        }
    }

    let controller = pgMakeListScreen(context: context, extra: extra, content: {
        let selected = currentSelection()
        var rows: [PGListRow] = []

        rows.append(PGListRow(id: "builtin.header", section: 0, kind: .header(PGStrings.CameraMasks.Masks.builtInSection)))
        if case .current = target {
            rows.append(PGListRow(id: "none", section: 0, kind: .checkbox(title: PGStrings.CameraMasks.Masks.none, subtitle: nil, checked: selected == .none, enabled: true), action: {
                select(.none)
            }))
        }
        for id in PGBuiltInMasks.ids {
            let selection = PGMaskSelection.builtIn(id)
            rows.append(PGListRow(id: "builtin." + id, section: 0, kind: .checkbox(title: PGBuiltInMasks.glyph(id: id) + "  " + PGBuiltInMasks.title(id: id), subtitle: nil, checked: selected == selection, enabled: true), action: {
                select(selection)
            }))
        }

        rows.append(PGListRow(id: "user.header", section: 1, kind: .header(PGStrings.CameraMasks.Masks.ownSection)))
        for entry in state.userEntries {
            let selection = PGMaskSelection.user(entry.id)
            rows.append(PGListRow(id: "user." + entry.id, section: 1, kind: .checkbox(title: entry.manifest.displayName(languageCode: languageCode()), subtitle: PGStrings.CameraMasks.Studio.layers(count: entry.manifest.effects.count), checked: selected == selection, enabled: true), action: {
                select(selection)
            }))
        }
        rows.append(PGListRow(id: "user.create", section: 1, kind: .action(title: PGStrings.CameraMasks.Studio.create, destructive: false, enabled: true), action: {
            controllerRef?.push(pgMakeMaskStudioHome(context: context))
        }))

        rows.append(PGListRow(id: "catalog.header", section: 2, kind: .header(PGStrings.CameraMasks.Masks.catalogSection)))
        if !PGMaskCatalog.isAvailable {
            rows.append(PGListRow(id: "catalog.unavailable", section: 2, kind: .footer(PGStrings.CameraMasks.Masks.catalogUnavailable)))
        } else if state.catalogEntries.isEmpty {
            rows.append(PGListRow(id: "catalog.empty", section: 2, kind: .footer(PGStrings.CameraMasks.Masks.catalogEmpty)))
        } else {
            for entry in state.catalogEntries {
                let selection = PGMaskSelection.catalog(entry.id)
                rows.append(PGListRow(id: "catalog." + entry.id, section: 2, kind: .checkbox(title: entry.displayName(languageCode: languageCode()), subtitle: nil, checked: selected == selection, enabled: true), action: {
                    select(selection)
                }))
            }
        }

        if case .current = target, PGMaskCatalog.isAvailable {
            let fetchedAt = PGMaskSettings.catalogFetchedAt.value
            let fetchedLabel: String
            if fetchedAt > 0.0 {
                let formatter = DateFormatter()
                formatter.dateStyle = .short
                formatter.timeStyle = .short
                fetchedLabel = formatter.string(from: Date(timeIntervalSince1970: fetchedAt))
            } else {
                fetchedLabel = PGStrings.CameraMasks.Masks.never
            }
            rows.append(PGListRow(id: "cache.header", section: 3, kind: .header(PGStrings.CameraMasks.Masks.cacheSection)))
            rows.append(PGListRow(id: "cache.refresh", section: 3, kind: .disclosure(title: PGStrings.CameraMasks.Masks.refreshCatalog, label: fetchedLabel, icon: nil, enabled: true), action: {
                PGMaskCatalog.shared.refreshIfNeeded(force: true)
            }))
            let sizeLabel = state.cacheSize.map { ByteCountFormatter.string(fromByteCount: $0, countStyle: .file) } ?? "…"
            rows.append(PGListRow(id: "cache.size", section: 3, kind: .disclosure(title: PGStrings.CameraMasks.Masks.cacheSize, label: sizeLabel, icon: nil, enabled: true), action: {
                guard let controller = controllerRef else {
                    return
                }
                let presentationData = context.sharedContext.currentPresentationData.with { $0 }
                controller.present(textAlertController(context: context, title: PGStrings.CameraMasks.Masks.clearCacheTitle, text: PGStrings.CameraMasks.Masks.clearCacheText, actions: [
                    TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
                    TextAlertAction(type: .destructiveAction, title: PGStrings.CameraMasks.Masks.clearCacheConfirm, action: {
                        PGMaskCatalog.shared.clearCache(completion: {
                            state.cacheSize = 0
                            bump()
                        })
                    })
                ]), in: .window(.root))
            }))
            rows.append(PGListRow(id: "cache.limit", section: 3, kind: .disclosure(title: PGStrings.CameraMasks.Masks.cacheLimit, label: PGStrings.CameraMasks.Masks.megabytes(value: PGMaskSettings.cacheLimit.value), icon: nil, enabled: true), action: {
                let sheet = UIAlertController(title: PGStrings.CameraMasks.Masks.cacheLimit, message: nil, preferredStyle: .actionSheet)
                for value in ["50", "100", "200", "400", "800", "1024"] {
                    let prefix = value == PGMaskSettings.cacheLimit.value ? "✓ " : ""
                    sheet.addAction(UIAlertAction(title: prefix + PGStrings.CameraMasks.Masks.megabytes(value: value), style: .default, handler: { _ in
                        PGMaskSettings.cacheLimit.set(value)
                    }))
                }
                sheet.addAction(UIAlertAction(title: context.sharedContext.currentPresentationData.with({ $0 }).strings.Common_Cancel, style: .cancel))
                pgPresentNative(sheet, from: controllerRef)
            }))
        }
        rows.append(PGListRow(id: "footer", section: 4, kind: .footer(PGStrings.CameraMasks.Masks.footer)))

        let title: String
        switch target {
        case .current:
            title = PGStrings.CameraMasks.Masks.title
        case .anonymous:
            title = PGStrings.CameraMasks.Anonymous.mask
        }
        return PGListScreenContent(title: title, rows: rows)
    })
    controllerRef = controller

    if PGMaskEngine.isActive(for: accountId) || target == .anonymous {
        PGMaskCatalog.shared.refreshIfNeeded()
    }
    if case .current = target {
        PGMaskCatalog.shared.cacheSize(completion: { size in
            state.cacheSize = size
            bump()
        })
    }
    return controller
}

extension PGMaskLibraryTarget: Equatable {}
