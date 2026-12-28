import Foundation
import PGCore

// The studio's composed labels. The per-item names (filters, parameters, anchors…) are generated
// into PGMaskStudioNamesGenerated.swift.

extension PGMaskStudioNames {
    static func layerTitle(_ effect: PGMaskEffect) -> String {
        if effect.type == .filter, let id = effect.filterId, PGFilterCatalog.descriptor(id) != nil {
            return PGMaskStudioNames.filterTitle(id)
        }
        return PGMaskStudioNames.effectType(effect.type)
    }

    static func layerSubtitle(_ effect: PGMaskEffect) -> String {
        var parts: [String] = []
        if effect.type == .filter, let id = effect.filterId, let descriptor = PGFilterCatalog.descriptor(id) {
            parts.append(PGMaskStudioNames.category(descriptor.category))
            if descriptor.param("anchor") != nil, let anchor = effect.effectiveAnchor {
                parts.append(PGMaskStudioNames.anchor(anchor))
            }
        } else if let anchor = effect.anchor {
            parts.append(PGMaskStudioNames.anchor(anchor))
        }
        if !effect.isEnabled {
            parts.append(PGStrings.CameraMasks.Studio.layerOff)
        }
        return parts.joined(separator: " · ")
    }

    static func filterSubtitle(_ descriptor: PGFilterDescriptor) -> String {
        var text = PGStrings.CameraMasks.Studio.layerCost(units: "\(descriptor.cost)")
        if descriptor.isHeavy {
            text += " · " + PGStrings.CameraMasks.Studio.heavy
        }
        return text + PGMaskStudioNames.needsSuffix(descriptor.needs)
    }

    /// « · needs a face» and the like; empty when the layer needs nothing from Vision.
    static func needsSuffix(_ needs: PGVisionNeeds) -> String {
        if needs.contains(.segmentation) {
            return " · " + PGStrings.CameraMasks.Studio.needsSegmentation
        }
        if needs.contains(.landmarks) {
            return " · " + PGStrings.CameraMasks.Studio.needsLandmarks
        }
        if needs.contains(.face) {
            return " · " + PGStrings.CameraMasks.Studio.needsFace
        }
        return ""
    }

    static func violation(_ violation: PGMaskBudget.Violation) -> String {
        switch violation {
        case let .tooManyEffects(limit):
            return PGStrings.CameraMasks.Studio.Violation.tooManyEffects(count: limit)
        case .tooManyHeavy:
            return PGStrings.CameraMasks.Studio.Violation.tooManyHeavy
        case .tooManySegmentation:
            return PGStrings.CameraMasks.Studio.Violation.tooManySegmentation
        case .tooManyFaceWarps:
            return PGStrings.CameraMasks.Studio.Violation.tooManyFaceWarps
        case .tooManyAnimated:
            return PGStrings.CameraMasks.Studio.Violation.tooManyAnimated
        case .overBudget:
            return PGStrings.CameraMasks.Studio.Violation.overBudget
        }
    }
}
