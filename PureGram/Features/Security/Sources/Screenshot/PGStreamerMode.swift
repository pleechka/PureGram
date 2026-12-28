import Foundation
import UIKit
import SwiftSignalKit
import UIKitRuntimeUtils
import PGCore
import PGFeaturesShared

/// «Режим стримера» (as in AyuGram): the whole app comes out empty on screenshots, screen recordings
/// and broadcasts, on the device it looks as usual. Applied to the root view of every window; windows
/// that appear later (calls, overlays) get it when they become visible. The system keyboard and
/// notification banners belong to iOS and stay visible.
enum PGStreamerMode {
    private static var layerKey: UInt8 = 0
    private static var disposable: Disposable?
    private static var observer: NSObjectProtocol?

    /// Main thread; once per launch.
    static func start() {
        if PGStreamerMode.disposable != nil {
            return
        }
        PGStreamerMode.disposable = (PGSecuritySettings.streamerMode.signal
        |> deliverOnMainQueue).start(next: { _ in
            PGStreamerMode.apply()
        })
        PGStreamerMode.observer = NotificationCenter.default.addObserver(forName: UIWindow.didBecomeVisibleNotification, object: nil, queue: .main, using: { _ in
            PGStreamerMode.apply()
        })
    }

    static func apply() {
        let hides = PGSecuritySettings.streamerMode.value
        let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap { $0.windows }
        for window in windows {
            guard let layer = window.rootViewController?.view.layer else {
                continue
            }
            let applied = (objc_getAssociatedObject(layer, &PGStreamerMode.layerKey) as? NSNumber)?.boolValue ?? false
            if applied == hides {
                continue
            }
            objc_setAssociatedObject(layer, &PGStreamerMode.layerKey, NSNumber(value: hides), .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
            setLayerDisableScreenshots(layer, hides)
        }
    }
}
