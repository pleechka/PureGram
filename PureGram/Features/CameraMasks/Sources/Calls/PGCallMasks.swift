import Foundation
import UIKit
import CoreVideo
import CoreMedia
import SwiftSignalKit
import PGCore
import PGCameraPipeline
import PGCallFrameBridge
import PGCallsMediaHooks
import PGFeaturesShared

/// Masks in calls. One processor for every call frame of the front camera, installed in the
/// capturer's single hook (`PGCallFrameBridge`) at launch. The block itself is cheap: it reads two
/// settings and returns at once when masks are off; the Core Image context and Vision are created
/// only on the first frame that really has a mask (an audio call never touches them).
final class PGCallMasks {
    static let shared = PGCallMasks()

    private let lock = NSLock()
    private var accountValue: PGAccountID?
    private lazy var processor: PGMaskFrameProcessor = PGMaskFrameProcessor(maskProvider: { [weak self] in
        return self?.currentMask()
    })

    /// The account of the call on screen (set by the call screen's overlay).
    var currentAccount: PGAccountID? {
        get {
            self.lock.lock()
            defer {
                self.lock.unlock()
            }
            return self.accountValue
        }
        set {
            self.lock.lock()
            self.accountValue = newValue
            self.lock.unlock()
        }
    }

    static func install() {
        PGCallFrameBridge.setProcessor({ pixelBuffer, isFrontCamera, rotation in
            guard isFrontCamera, let processed = PGCallMasks.shared.process(pixelBuffer, rotation: Int(rotation)) else {
                return nil
            }
            return Unmanaged.passRetained(processed)
        })
    }

    /// Masks apply in calls when the user turned them on there, or while the anonymous mode is on.
    private func isEnabled(account: PGAccountID?) -> Bool {
        if let account, PGAnonymousMode.isActive.value(for: account) {
            return true
        }
        return PGMaskSettings.inCalls.value
    }

    private func currentMask() -> PGPreparedMask? {
        let account = self.currentAccount
        guard self.isEnabled(account: account) else {
            return nil
        }
        return PGMaskEngine.shared.mask(for: PGMaskEngine.selection(for: account))
    }

    /// Capture queue of tgcalls. `rotation` is the clockwise angle tgcalls applies for display; the
    /// other side sees the picture unmirrored, so the mask is drawn unmirrored too.
    private func process(_ pixelBuffer: CVPixelBuffer, rotation: Int) -> CVPixelBuffer? {
        guard self.isEnabled(account: self.currentAccount) else {
            return nil
        }
        let info = PGCameraFrameInfo(facing: .front, timestamp: CMClockGetTime(CMClockGetHostTimeClock()), orientation: PGCameraFrameInfo.orientation(quarterTurns: rotation / 90, mirrored: false))
        return self.processor.process(pixelBuffer, info: info)
    }
}

/// The «Masks» button of the call screen's column (W3-3's overlay): the strip of masks.
final class PGCallMasksOverlayItem: PGCallOverlayItem {
    private let accountId: PGAccountID
    private var panel: PGMaskChipsPanel?

    init(accountId: PGAccountID) {
        self.accountId = accountId
    }

    var id: String {
        return "cameraMasks.masks"
    }

    var order: Int {
        return 100
    }

    var icon: UIImage? {
        return UIImage(systemName: "theatermasks.fill")
    }

    func isVisible(state: PGCallScreenState) -> Bool {
        guard state.hasLocalVideo, !state.isTerminated else {
            return false
        }
        return PGMaskSettings.inCalls.value || PGAnonymousMode.isActive.value(for: self.accountId)
    }

    func makePanel() -> UIView? {
        let panel = PGMaskChipsPanel(accountId: self.accountId)
        panel.frame = CGRect(x: 0.0, y: 0.0, width: 320.0, height: PGMaskChipsPanel.height)
        panel.activate()
        self.panel = panel
        return panel
    }

    func buttonTapped() {
    }

    func screenWillClose() {
        self.panel?.invalidate()
        self.panel = nil
    }
}
