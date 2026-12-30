import Foundation
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGCameraPipeline
import PGCallCameraHooks
import PGCallsMediaHooks
import PGFeaturesShared

/// Entry point of the PGCameraMasks feature module. Owner: W3-2.
public enum PGCameraMasksModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        assert(Thread.isMainThread)
        PGCameraPipelineSettings.declare()
        PGMaskSettings.declare()
        PGVirtualCameraSettings.declare()
        PGMaskGuard.register()

        // Round videos: the masks button, panel and processor exist only while masks are on (or
        // the anonymous mode of this account is). Otherwise the camera screen is upstream's.
        PGCameraHooks.roundVideoCamera.register({ context in
            guard PGMaskEngine.isActive(for: context.accountId) else {
                return nil
            }
            return PGRoundVideoMasksExtension(accountId: context.accountId)
        }, order: 100)

        // Calls: one processor in the capturer's frame hook (returns at once while masks are off),
        // the virtual camera's capturer, and two buttons in the call screen's column.
        PGCallMasks.install()
        PGCallCameraHooks.cameraCapturer.register({
            return PGVirtualCameraFeeder.makeCapturer()
        }, order: 100)
        PGCallCameraHooks.cameraSwitch.register({ capturer, isFront in
            return PGVirtualCameraFeeder.switchCamera(capturer: capturer, isFront: isFront)
        }, order: 100)
        PGCallsMediaHooks.overlayItems.register({ screen in
            let accountId = screen.context.account.id.pg
            PGCallMasks.shared.currentAccount = accountId
            // Only the buttons of features that are on: with both off the call screen gets no overlay.
            var items: [PGCallOverlayItem] = []
            if PGMaskSettings.inCalls.value || PGAnonymousMode.isActive.value(for: accountId) {
                items.append(PGCallMasksOverlayItem(accountId: accountId))
            }
            if PGVirtualCameraSettings.enabled.value {
                items.append(PGVirtualCameraOverlayItem(call: screen.call, groupCall: screen.groupCall))
            }
            return items
        }, order: 200)

        // Outgoing media: the photo watermark and «video as a round video».
        PGPhotoWatermarkHandler.register()
        PGRoundVideoImportHandler.register()

        // Telegram's size limit of a round video, known before any round video is encoded (the
        // gallery ones too, which never open the round camera); the camera re-reads it.
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGRoundVideoServerLimits.update(encoding: context.getAppConfigValue("round_video_encoding") as? [String: Any])
            // The calls' account and own video for masks and the virtual camera, also without a call screen.
            PGCameraCallsMonitor.shared.start(sharedContext: context.sharedContext)
        }, order: 300)

        PGCameraMasksMenu.register()
    }
}
