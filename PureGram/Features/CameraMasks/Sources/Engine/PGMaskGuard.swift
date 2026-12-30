import Foundation
import UIKit
import AccountContext
import UndoUI
import PGCore
import PGHooks
import PGFeaturesShared

/// Remembers the mask that is on the camera: if the app closed with it, the next start takes it off.
enum PGMaskGuard {
    private static let silence: Double = 3.0

    private static let queue = DispatchQueue(label: "app.puregram.masks.guard", qos: .utility)
    private static let lock = NSLock()
    // Under the lock.
    private static var active: PGMaskSelection?
    private static var lastFrame: Double = 0.0
    private static var isInBackground = false

    private static var fileURL: URL? {
        return FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("puregram-active-mask")
    }

    static func register() {
        NotificationCenter.default.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: nil, using: { _ in
            PGMaskGuard.setIsInBackground(true)
        })
        NotificationCenter.default.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: nil, using: { _ in
            PGMaskGuard.setIsInBackground(false)
        })
        let crashed = PGMaskGuard.takeCrashedMask()
        var isHandled = false
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            if !isHandled {
                isHandled = true
                if let crashed {
                    PGMaskGuard.takeOff(crashed, context: context)
                }
            }
        }, order: 400)
    }

    /// Capture queue, before each frame with a mask is drawn.
    static func willDraw(_ selection: PGMaskSelection) {
        let now = ProcessInfo.processInfo.systemUptime
        PGMaskGuard.lock.lock()
        PGMaskGuard.lastFrame = now
        let isNew = !PGMaskGuard.isInBackground && PGMaskGuard.active != selection
        let isFirst = isNew && PGMaskGuard.active == nil
        if isNew {
            PGMaskGuard.active = selection
            PGMaskGuard.write(selection)
        }
        PGMaskGuard.lock.unlock()
        if isFirst {
            PGMaskGuard.waitForSilence()
        }
    }

    /// Frames stop without a word (a closed camera, an ended call): the mark goes a moment after the last one.
    private static func waitForSilence() {
        PGMaskGuard.queue.asyncAfter(deadline: .now() + PGMaskGuard.silence) {
            PGMaskGuard.lock.lock()
            let isActive = PGMaskGuard.active != nil
            let isSilent = ProcessInfo.processInfo.systemUptime - PGMaskGuard.lastFrame >= PGMaskGuard.silence
            if isActive && isSilent {
                PGMaskGuard.active = nil
                PGMaskGuard.write(nil)
            }
            PGMaskGuard.lock.unlock()
            if isActive && !isSilent {
                PGMaskGuard.waitForSilence()
            }
        }
    }

    private static func setIsInBackground(_ value: Bool) {
        PGMaskGuard.lock.lock()
        PGMaskGuard.isInBackground = value
        if value && PGMaskGuard.active != nil {
            PGMaskGuard.active = nil
            PGMaskGuard.write(nil)
        }
        PGMaskGuard.lock.unlock()
    }

    private static func write(_ selection: PGMaskSelection?) {
        guard let url = PGMaskGuard.fileURL else {
            return
        }
        if let selection {
            try? Data(selection.storage.utf8).write(to: url)
        } else {
            try? FileManager.default.removeItem(at: url)
        }
    }

    private static func takeCrashedMask() -> PGMaskSelection? {
        guard let url = PGMaskGuard.fileURL, let data = try? Data(contentsOf: url) else {
            return nil
        }
        try? FileManager.default.removeItem(at: url)
        return PGMaskSelection(storage: String(decoding: data, as: UTF8.self))
    }

    private static func takeOff(_ selection: PGMaskSelection, context: AccountContext) {
        guard selection != .none else {
            return
        }
        var isChanged = false
        let title = PGMaskEngine.title(selection)
        if PGMaskSelection(storage: PGMaskSettings.selection.value) == selection {
            PGMaskSettings.selection.reset()
            isChanged = true
        }
        // The anonymous mode never goes without a mask: it returns to its own.
        if PGMaskSelection(storage: PGAnonymousMode.mask.value) == selection && !PGAnonymousMode.mask.isDefault {
            PGAnonymousMode.mask.reset()
            isChanged = true
        }
        PGLog.warning("cameraMasks", "the app closed with a mask on: \(selection.storage), taken off: \(isChanged)")
        guard isChanged else {
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) {
            let presentationData = context.sharedContext.currentPresentationData.with { $0 }
            context.sharedContext.mainWindow?.present(UndoOverlayController(presentationData: presentationData, content: .info(title: nil, text: PGStrings.CameraMasks.Masks.takenOff(name: title), timeout: nil, customUndoText: nil), elevatedLayout: false, action: { _ in
                return false
            }), on: .root)
        }
    }
}
