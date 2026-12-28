// Compiled into ImageCompression (filegroup //PureGram/PGHooks:ImageCompressionHookSources).
// Outgoing photos: size and JPEG quality (photo quality / "large photos") and a pixel
// transform (watermark). Lives in ImageCompression because both sending paths — the legacy
// picker (LegacyMediaPickerUI) and photo-library resources (LocalMediaResources) — import it,
// and both sit below the UI library PGHooks.

import Foundation
import UIKit
import PGCore

public struct PGOutgoingPhotoParameters: Equatable {
    /// Longest side in pixels (upstream: 1280, 2560 for "HD").
    public var maxSide: CGFloat
    /// JPEG quality 0…1 (upstream: 0.6).
    public var jpegQuality: Float
    public let isHd: Bool

    public init(maxSide: CGFloat, jpegQuality: Float, isHd: Bool) {
        self.maxSide = maxSide
        self.jpegQuality = jpegQuality
        self.isHd = isHd
    }
}

public enum PGOutgoingImageHooks {
    /// Transformer of size / quality of an outgoing photo.
    public static let parameters = PGHookPoint<(inout PGOutgoingPhotoParameters) -> Void>("media.outgoingPhotoParameters")

    /// Transformer of the scaled pixels before compression (watermark). Called off the main
    /// thread; `Bool` = HD photo.
    public static let image = PGHookPoint<(UIImage, Bool) -> UIImage>("media.outgoingPhotoImage")

    public static func maxSide(_ side: CGFloat, hd: Bool) -> CGFloat {
        if PGOutgoingImageHooks.parameters.isEmpty {
            return side
        }
        return PGOutgoingImageHooks.resolve(PGOutgoingPhotoParameters(maxSide: side, jpegQuality: 0.6, isHd: hd)).maxSide
    }

    public static func jpegQuality(_ quality: Float, hd: Bool) -> Float {
        if PGOutgoingImageHooks.parameters.isEmpty {
            return quality
        }
        return PGOutgoingImageHooks.resolve(PGOutgoingPhotoParameters(maxSide: hd ? 2560.0 : 1280.0, jpegQuality: quality, isHd: hd)).jpegQuality
    }

    public static func transform(_ image: UIImage, hd: Bool) -> UIImage {
        if PGOutgoingImageHooks.image.isEmpty {
            return image
        }
        var result = image
        for handler in PGOutgoingImageHooks.image.handlers {
            result = handler(result, hd)
        }
        return result
    }

    private static func resolve(_ value: PGOutgoingPhotoParameters) -> PGOutgoingPhotoParameters {
        var result = value
        for handler in PGOutgoingImageHooks.parameters.handlers {
            handler(&result)
        }
        return result
    }
}
