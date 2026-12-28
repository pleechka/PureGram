// Compiled into ShareExtensionContext (filegroup //PureGram/PGHooks:ShareExtensionHookSources):
// photos sent from other apps through the share extension get the same size, JPEG quality and
// watermark as photos sent from the app (MEDIA-12). The settings are App Group ones
// (`PGOutgoingPhotoSettings`, `PGPhotoWatermarkSettings`); the handlers are the app's own.

import Foundation
import UIKit
import ImageCompression
import PGCore
import PGFeaturesShared
import PGCameraPipeline

/// From `pgShareExtensionDidStart`, before `PGHookRegistry.freeze()`.
func pgShareExtensionRegisterPhotoHandlers() {
    PGPhotoWatermarkSettings.declare()
    PGOutgoingImageHooks.parameters.register({ parameters in
        PGOutgoingPhotoSettings.apply(maxSide: &parameters.maxSide, jpegQuality: &parameters.jpegQuality, isHd: parameters.isHd)
    })
    PGOutgoingImageHooks.image.register({ image, _ in
        return PGPhotoWatermarkConfig.applyCurrent(to: image)
    }, order: 500)
}

/// PURE hook target, before the shared items are read (`TGItemProviderSignals.setPGPhotoMaxPixelSize`):
/// the long side a shared photo is decoded to when PureGram changes something about it, 0 when
/// nothing changes (the item provider then compresses it itself, as upstream does).
func pgShareExtensionPhotoMaxPixelSize() -> CGFloat {
    let maxSide = PGOutgoingImageHooks.maxSide(1280.0, hd: false)
    let quality = PGOutgoingImageHooks.jpegQuality(0.52, hd: false)
    if maxSide == 1280.0 && quality == 0.52 && PGPhotoWatermarkConfig.current() == nil {
        return 0.0
    }
    return maxSide
}
