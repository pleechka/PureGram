import Foundation
import SwiftSignalKit
import PGCore
import PGFeaturesShared

/// Resolves what the user picked into a mask ready to render.
///
/// The frame path only reads (`mask(for:)`: one lock, one dictionary lookup). A mask that is not
/// ready starts its preparation once — built-in masks are immediate, own masks are read from disk
/// on a background queue, catalog masks are downloaded — and frames pass through untouched until it
/// is ready. A mask that failed is remembered and is not retried from the frame path: only picking
/// it again (or opening the masks screen) retries it, so an unavailable remote mask never touches
/// the disk or the network per frame.
final class PGMaskEngine {
    static let shared = PGMaskEngine()

    private enum State {
        case preparing
        case ready(PGPreparedMask)
        case failed
    }

    private let lock = NSLock()
    private var states: [PGMaskSelection: State] = [:]
    private let queue = Queue(name: "org.puregram.masks.engine")
    private var storeRevisionDisposable: Disposable?

    /// Changes of what is selected or prepared (screens refresh their labels).
    let changes = ValuePromise<Int>(0, ignoreRepeated: false)
    private var changesValue = 0

    init() {
        // An edited own mask is re-read on its next frame.
        self.storeRevisionDisposable = (PGMaskStore.shared.revision.get() |> deliverOn(self.queue)).start(next: { [weak self] _ in
            self?.dropUserMasks()
        })
    }

    // MARK: Selection

    /// What a camera of this account shows: the anonymous mask while the mode is on, else the
    /// user's own choice.
    static func selection(for account: PGAccountID?) -> PGMaskSelection {
        if let account, let override = PGAnonymousMode.maskOverride(for: account) {
            let selection = PGMaskSelection(storage: override)
            if case .catalog = selection, !PGMaskCatalog.isAvailable {
                // A mask the catalog can not deliver would leave the face uncovered: the default
                // anonymous mask instead.
                return PGMaskSelection(storage: PGAnonymousMode.mask.defaultValue)
            }
            return selection
        }
        return PGMaskSelection(storage: PGMaskSettings.selection.value)
    }

    /// Whether the camera of this account needs the masks extension at all.
    static func isActive(for account: PGAccountID?) -> Bool {
        if PGMaskSettings.enabled.value {
            return true
        }
        if let account, PGAnonymousMode.isActive.value(for: account) {
            return true
        }
        return false
    }

    /// The user picked a mask by hand: it becomes the choice, the anonymous mode of this account
    /// turns off (the manual choice wins), a failure of it is forgotten and it is prepared now.
    func select(_ selection: PGMaskSelection, account: PGAccountID?) {
        PGMaskSettings.selection.set(selection.storage)
        if let account, PGAnonymousMode.isActive.value(for: account) {
            PGAnonymousMode.isActive.set(false, for: account)
        }
        self.retry(selection)
    }

    /// Forgets a failure and prepares the mask again.
    func retry(_ selection: PGMaskSelection) {
        self.lock.lock()
        if case .failed = self.states[selection] {
            self.states[selection] = nil
        }
        self.lock.unlock()
        let _ = self.mask(for: selection)
    }

    // MARK: Frame path

    /// Any thread. nil = no mask, or it is still being prepared, or it failed.
    func mask(for selection: PGMaskSelection) -> PGPreparedMask? {
        if case .none = selection {
            return nil
        }
        self.lock.lock()
        let state = self.states[selection]
        if state == nil {
            self.states[selection] = .preparing
        }
        self.lock.unlock()
        switch state {
        case let .ready(mask):
            return mask
        case .preparing, .failed:
            return nil
        case .none:
            self.prepare(selection)
            return nil
        }
    }

    /// For labels and the studio: the prepared mask if it is already there.
    func preparedMask(for selection: PGMaskSelection) -> PGPreparedMask? {
        self.lock.lock()
        defer {
            self.lock.unlock()
        }
        if case let .ready(mask) = self.states[selection] {
            return mask
        }
        return nil
    }

    private func prepare(_ selection: PGMaskSelection) {
        switch selection {
        case .none:
            break
        case let .builtIn(id):
            if let manifest = PGBuiltInMasks.manifest(id: id) {
                self.finish(selection, PGPreparedMask(selection: selection, manifest: manifest, assets: nil))
            } else {
                self.finish(selection, nil)
            }
        case let .user(id):
            self.queue.async {
                let store = PGMaskStore.shared
                guard let manifest = store.loadManifest(id: id) else {
                    self.finish(selection, nil)
                    return
                }
                self.finish(selection, PGPreparedMask(selection: selection, manifest: manifest, assets: PGMaskAssets(directory: store.assetsDirectory(id: id))))
            }
        case let .catalog(id):
            PGMaskCatalog.shared.prepare(id: id, completion: { [weak self] mask in
                self?.finish(selection, mask)
            })
        }
    }

    private func finish(_ selection: PGMaskSelection, _ mask: PGPreparedMask?) {
        self.lock.lock()
        if let mask {
            self.states[selection] = .ready(mask)
        } else {
            self.states[selection] = .failed
        }
        self.lock.unlock()
        DispatchQueue.main.async {
            self.changesValue += 1
            self.changes.set(self.changesValue)
        }
    }

    private func dropUserMasks() {
        self.lock.lock()
        for key in Array(self.states.keys) {
            if case .user = key {
                self.states[key] = nil
            }
        }
        self.lock.unlock()
    }

    // MARK: Names

    /// The name of a choice for labels («Не выбрана», a built-in name, a catalog or own mask name).
    static func title(_ selection: PGMaskSelection) -> String {
        let languageCode = PGLocalization.shared.languageCode
        switch selection {
        case .none:
            return PGStrings.CameraMasks.Masks.none
        case let .builtIn(id):
            return PGBuiltInMasks.title(id: id)
        case let .catalog(id):
            if let entry = PGMaskCatalog.shared.entry(id: id) {
                return entry.displayName(languageCode: languageCode)
            }
            // The catalog is off: the mask will never come (not a raw id in the menu).
            return PGMaskCatalog.isAvailable ? id : PGStrings.CameraMasks.Masks.deletedMask
        case let .user(id):
            return PGMaskStore.shared.manifest(id: id)?.displayName(languageCode: languageCode) ?? PGStrings.CameraMasks.Masks.deletedMask
        }
    }
}
