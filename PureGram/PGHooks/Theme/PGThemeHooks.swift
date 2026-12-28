// Compiled into TelegramPresentationData (filegroup //PureGram/PGHooks:TelegramPresentationDataHookSources).
// One chain of PresentationData transformers instead of edits all over the theme code:
// AMOLED, bubbles, separators, checkmarks… are applied to the PresentationData the app
// publishes. Cells keep reading the theme as upstream does; a change of a feature's appearance
// settings calls `PGThemeHooks.invalidate()` once (on slider release), which re-emits the
// PresentationData and re-lays out the screens — no notification fan-out.

import Foundation
import UIKit
import SwiftSignalKit
import PGCore

public struct PGThemeContext {
    /// The PresentationData for the very first frame (`currentPresentationDataAndSettings`).
    public let isInitial: Bool
}

public enum PGThemeHooks {
    /// Transformer chain over every PresentationData the app publishes. Must be fast and must
    /// return the same object when nothing applies. To force a re-layout while only a
    /// feature's own snapshot changed, return a PresentationData with a new theme instance.
    public static let presentationData = PGHookPoint<(PresentationData, PGThemeContext) -> PresentationData>("theme.presentationData")

    /// Re-emits the app's PresentationData through the chain. Call after a feature's appearance
    /// settings changed (never on every slider tick).
    public static func invalidate() {
        let value = pgThemeRevisionCounter.modify { $0 &+ 1 }
        pgThemeRevisionPromise.set(value)
    }

    /// For screens that replace the app's theme with their own (a chat's theme, a gift theme, a
    /// preview of the other appearance): runs that PresentationData through the chain too. A theme
    /// that already came out of the chain is returned unchanged, so calling it on the app's own
    /// PresentationData is harmless.
    public static func transformSubstitutedPresentationData(_ presentationData: PresentationData) -> PresentationData {
        if PGThemeHooks.presentationData.isEmpty || pgIsChainTheme(presentationData.theme) {
            return presentationData
        }
        return pgTransformPresentationData(presentationData, isInitial: false)
    }
}

/// The shape of a message bubble image (`messageBubbleImage`): radii and which neighbours it
/// merges with (`.extracted` draws no tail).
public struct PGBubbleShape {
    public var maxCornerRadius: CGFloat
    public var minCornerRadius: CGFloat
    public var neighbors: MessageBubbleImageNeighbors
    public let incoming: Bool
    /// nil = upstream (the tail follows `neighbors`); `false` = no tail, the corners stay as the
    /// neighbours make them.
    public var drawsTail: Bool?
    /// nil = upstream (a hairline); otherwise the width of the outline image's stroke, pt (the
    /// bubble editor's «Толщина контура», OWN1108). Kept within 3 pt: the image leaves 2 pt around
    /// the shape and the stroke is centred on its edge.
    public var outlineWidth: CGFloat? = nil
}

public extension PGThemeHooks {
    /// Transformer of bubble shapes (bubble editor: radii, tails). Images are cached per theme:
    /// after a change call `invalidate()` and return a new theme instance from `presentationData`.
    static let bubbleShape = PGHookPoint<(inout PGBubbleShape) -> Void>("theme.bubbleShape")
}

func pgBubbleShape(maxCornerRadius: CGFloat, minCornerRadius: CGFloat, incoming: Bool, neighbors: MessageBubbleImageNeighbors) -> (CGFloat, CGFloat, MessageBubbleImageNeighbors, Bool?) {
    if PGThemeHooks.bubbleShape.isEmpty {
        return (maxCornerRadius, minCornerRadius, neighbors, nil)
    }
    var shape = PGBubbleShape(maxCornerRadius: maxCornerRadius, minCornerRadius: minCornerRadius, neighbors: neighbors, incoming: incoming, drawsTail: nil)
    for handler in PGThemeHooks.bubbleShape.handlers {
        handler(&shape)
    }
    return (shape.maxCornerRadius, shape.minCornerRadius, shape.neighbors, shape.drawsTail)
}

/// Whether a bubble that has a tail in Telegram (no neighbours below) keeps it. Media bubbles cut
/// their own tail into the image corners (`ImageCorner.Tail`) and ask the same features as the
/// bubble images, so «Без хвостиков» also reaches a photo without a caption.
public func pgBubbleDrawsTail(incoming: Bool) -> Bool {
    if PGThemeHooks.bubbleShape.isEmpty {
        return true
    }
    let (_, _, _, drawsTail) = pgBubbleShape(maxCornerRadius: 16.0, minCornerRadius: 8.0, incoming: incoming, neighbors: .none)
    return drawsTail ?? true
}

/// The stroke width of a bubble's outline image (`messageBubbleImage(…, onlyOutline: true)`); nil —
/// upstream's hairline. Images are cached per theme, so this runs once per image.
func pgBubbleOutlineWidth(incoming: Bool) -> CGFloat? {
    if PGThemeHooks.bubbleShape.isEmpty {
        return nil
    }
    var shape = PGBubbleShape(maxCornerRadius: 16.0, minCornerRadius: 8.0, neighbors: .none, incoming: incoming, drawsTail: nil)
    for handler in PGThemeHooks.bubbleShape.handlers {
        handler(&shape)
    }
    guard let width = shape.outlineWidth else {
        return nil
    }
    return min(3.0, max(0.33, width))
}

private let pgThemeRevisionCounter = Atomic<Int>(value: 0)
private let pgThemeRevisionPromise = ValuePromise<Int>(0, ignoreRepeated: true)

func pgTransformPresentationData(_ presentationData: PresentationData, isInitial: Bool) -> PresentationData {
    if PGThemeHooks.presentationData.isEmpty {
        return presentationData
    }
    let context = PGThemeContext(isInitial: isInitial)
    var result = presentationData
    for handler in PGThemeHooks.presentationData.handlers {
        result = handler(result, context)
    }
    pgNoteChainTheme(result.theme)
    return result
}

// Themes that came out of the chain (held weakly): a screen that substitutes its own theme asks
// the chain only for themes it has not seen, so a theme is never transformed twice.
private final class PGWeakTheme {
    weak var value: PresentationTheme?

    init(_ value: PresentationTheme) {
        self.value = value
    }
}

private let pgChainThemesLock = NSLock()
private var pgChainThemes: [ObjectIdentifier: PGWeakTheme] = [:]

private func pgNoteChainTheme(_ theme: PresentationTheme) {
    pgChainThemesLock.lock()
    if pgChainThemes.count > 64 {
        pgChainThemes = pgChainThemes.filter { $0.value.value != nil }
    }
    pgChainThemes[ObjectIdentifier(theme)] = PGWeakTheme(theme)
    pgChainThemesLock.unlock()
}

private func pgIsChainTheme(_ theme: PresentationTheme) -> Bool {
    pgChainThemesLock.lock()
    defer {
        pgChainThemesLock.unlock()
    }
    return pgChainThemes[ObjectIdentifier(theme)]?.value === theme
}

/// Re-emits `signal`'s latest value on `PGThemeHooks.invalidate()`.
func pgWithThemeRevision<T>(_ signal: Signal<T, NoError>) -> Signal<T, NoError> {
    if PGThemeHooks.presentationData.isEmpty {
        return signal
    }
    return combineLatest(signal, pgThemeRevisionPromise.get())
    |> map { value, _ -> T in
        return value
    }
}
