import Foundation
import UIKit
import Display
import TelegramCore
import AccountContext
import PGCore

// The slot next to a name where the nick badge goes. One line per place that shows a name
// (chat header, contacts, peer lists; the chat list and the profile header use the same view from
// their decoration points): `PGNickBadgeSlot.update(&self.pgNickBadgeView, ...)`.
//
// This target knows nothing about the badges themselves: the feature (PGProfileExport) registers a
// provider that answers from memory. Without a provider every call is one `isEmpty` load and the
// slot stays empty, so the places that host it behave exactly as upstream.

/// What a provider is asked: whose badge, for which account, at which line height and in which colour.
public struct PGNickBadgeRequest {
    public let peerId: EnginePeer.Id
    public let context: AccountContext
    /// Height of the line the badge sits on, in points.
    public let height: CGFloat
    /// The colour of the marks beside the name where it is not the theme's (a coloured profile header).
    public let color: UIColor?

    public init(peerId: EnginePeer.Id, context: AccountContext, height: CGFloat, color: UIColor? = nil) {
        self.peerId = peerId
        self.context = context
        self.height = height
        self.color = color
    }
}

/// A badge ready to draw: a template picture at the requested height, its colour and what a tap does.
public struct PGNickBadgeContent {
    public let image: UIImage
    public let color: UIColor
    /// Called on the main thread with the badge view (the anchor for a bulletin or a tooltip).
    public let tap: ((UIView) -> Void)?

    public init(image: UIImage, color: UIColor, tap: ((UIView) -> Void)?) {
        self.image = image
        self.color = color
        self.tap = tap
    }
}

public enum PGNickBadgeSlot {
    /// Policy (first non-nil wins). Called on any thread, also from layout passes: answer from
    /// memory only — no disk, no network, no `UserDefaults`.
    public static let provider = PGHookPoint<(PGNickBadgeRequest) -> PGNickBadgeContent?>("nickBadge.provider")

    /// The badge of `peerId`, if it has one.
    public static func content(peerId: EnginePeer.Id?, context: AccountContext, height: CGFloat, color: UIColor? = nil) -> PGNickBadgeContent? {
        if PGNickBadgeSlot.provider.isEmpty {
            return nil
        }
        guard let peerId = peerId else {
            return nil
        }
        let request = PGNickBadgeRequest(peerId: peerId, context: context, height: height, color: color)
        for handler in PGNickBadgeSlot.provider.handlers {
            if let content = handler(request) {
                return content
            }
        }
        return nil
    }

    /// Room a layout pass must leave after the name: the badge width plus `spacing`, or 0.
    public static func reservedWidth(peerId: EnginePeer.Id?, context: AccountContext, height: CGFloat, spacing: CGFloat = 4.0) -> CGFloat {
        guard let content = PGNickBadgeSlot.content(peerId: peerId, context: context, height: height) else {
            return 0.0
        }
        return content.image.size.width + spacing
    }

    /// Places (or removes) the badge view of `peerId` in `container`, `spacing` after `originX`,
    /// vertically centred on `centerY`. Returns the x after the badge (`originX` when there is none).
    /// `maxX`: the badge must end before it (the date of a chat list row) — one that does not fit is
    /// hidden, also when it is redrawn later by `refreshVisibleSlots`. `color`: see `PGNickBadgeRequest`.
    ///
    /// Without a badge nothing is added to the row — but the account's own name keeps an empty hidden
    /// view, so its badge comes and goes with the setting at once, without a relayout. Main thread.
    @discardableResult
    public static func update(_ view: inout PGNickBadgeView?, peerId: EnginePeer.Id?, context: AccountContext, container: UIView, originX: CGFloat, centerY: CGFloat, height: CGFloat, spacing: CGFloat = 4.0, maxX: CGFloat? = nil, color: UIColor? = nil) -> CGFloat {
        let content = PGNickBadgeSlot.content(peerId: peerId, context: context, height: height, color: color)
        guard let peerId = peerId, content != nil || peerId == context.account.peerId else {
            if let current = view {
                current.removeFromSuperview()
                view = nil
            }
            return originX
        }
        let badgeView: PGNickBadgeView
        if let current = view {
            badgeView = current
        } else {
            badgeView = PGNickBadgeView(frame: CGRect())
            view = badgeView
        }
        if badgeView.superview !== container {
            container.addSubview(badgeView)
        }
        badgeView.configure(peerId: peerId, context: context, height: height, color: color, anchor: CGPoint(x: originX + spacing, y: centerY), maxX: maxX, content: content)
        if content == nil || badgeView.isHidden {
            return originX
        }
        return badgeView.frame.maxX
    }

    /// The tappable badge under `point` (in `root`'s coordinates) among the badges shown inside `root`,
    /// for hosts whose own hit test never reaches the badge view: the profile header keeps its name in
    /// a zero-size container (UIKit does not descend into it), list rows test their own parts first.
    /// The host returns the view from its `hitTest`; the badge's own recognizer then takes the tap.
    public static func tappableBadgeView(at point: CGPoint, in root: UIView) -> UIView? {
        if PGNickBadgeViewRegistry.views.count == 0 {
            return nil
        }
        for view in PGNickBadgeViewRegistry.views.allObjects {
            guard view.canTakeTap, view.window != nil, view.isDescendant(of: root) else {
                continue
            }
            // Visible as drawn: the profile header fades one of its two name states out.
            var current: UIView? = view
            var isVisible = true
            while let candidate = current, candidate !== root {
                if candidate.isHidden || candidate.alpha <= 0.01 {
                    isVisible = false
                    break
                }
                current = candidate.superview
            }
            if !isVisible {
                continue
            }
            if view.point(inside: root.convert(point, to: view), with: nil) {
                return view
            }
        }
        return nil
    }

    /// The badges changed (a new table, a picture arrived, the feature was turned on or off): every
    /// badge view on screen asks again and redraws in place. Main thread.
    public static func refreshVisibleSlots() {
        assert(Thread.isMainThread)
        for view in PGNickBadgeViewRegistry.views.allObjects {
            view.refresh()
        }
    }
}

enum PGNickBadgeViewRegistry {
    /// Main thread only.
    static let views = NSHashTable<PGNickBadgeView>.weakObjects()
}

/// The badge next to a name. Sized to its picture; the tap target is a little larger than it.
public final class PGNickBadgeView: UIView {
    private let imageView: UIImageView
    private var tapRecognizer: UITapGestureRecognizer?

    public private(set) var peerId: EnginePeer.Id?
    private weak var context: AccountContext?
    private var height: CGFloat = 0.0
    private var color: UIColor?
    /// Leading x and vertical centre the badge keeps when it redraws itself.
    private var anchor = CGPoint()
    /// The x the badge must end before (nil = no limit); kept for redraws too, so a badge that arrives
    /// after its row was laid out does not cover the date.
    private var maxX: CGFloat?
    private var tap: ((UIView) -> Void)?

    /// Sites whose own gesture recognizer would swallow the tap (the chat header) turn this off and
    /// forward taps with `handleTap(at:)`.
    public var usesOwnTapRecognizer: Bool = true {
        didSet {
            self.tapRecognizer?.isEnabled = self.usesOwnTapRecognizer
        }
    }

    override public init(frame: CGRect) {
        self.imageView = UIImageView()
        self.imageView.isUserInteractionEnabled = false
        super.init(frame: frame)
        self.addSubview(self.imageView)
        self.isAccessibilityElement = false
        let recognizer = UITapGestureRecognizer(target: self, action: #selector(self.tapGesture(_:)))
        self.addGestureRecognizer(recognizer)
        self.tapRecognizer = recognizer
        PGNickBadgeViewRegistry.views.add(self)
    }

    required public init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func configure(peerId: EnginePeer.Id, context: AccountContext, height: CGFloat, color: UIColor?, anchor: CGPoint, maxX: CGFloat?, content: PGNickBadgeContent?) {
        self.peerId = peerId
        self.context = context
        self.height = height
        self.color = color
        self.anchor = anchor
        self.maxX = maxX
        if let content = content {
            self.apply(content)
        } else {
            self.tap = nil
            self.isHidden = true
        }
    }

    private func apply(_ content: PGNickBadgeContent) {
        self.tap = content.tap
        if self.imageView.image !== content.image {
            self.imageView.image = content.image
        }
        if self.imageView.tintColor != content.color {
            self.imageView.tintColor = content.color
        }
        let size = content.image.size
        self.frame = CGRect(origin: CGPoint(x: self.anchor.x, y: floorToScreenPixels(self.anchor.y - size.height / 2.0)), size: size)
        self.imageView.frame = CGRect(origin: CGPoint(), size: size)
        self.isUserInteractionEnabled = content.tap != nil
        if let maxX = self.maxX, self.frame.maxX > maxX {
            // Does not fit before the limit: hidden until the row is laid out again with room for it.
            self.isHidden = true
            return
        }
        self.isHidden = false
    }

    func refresh() {
        guard let peerId = self.peerId, let context = self.context, self.superview != nil else {
            return
        }
        if let content = PGNickBadgeSlot.content(peerId: peerId, context: context, height: self.height, color: self.color) {
            self.apply(content)
        } else {
            self.tap = nil
            self.isHidden = true
        }
    }

    /// Shown, with a tap, and taking touches with its own recognizer.
    var canTakeTap: Bool {
        return !self.isHidden && self.tap != nil && self.isUserInteractionEnabled && self.usesOwnTapRecognizer
    }

    /// For sites that forward taps: `point` in this view's coordinates. `true` = the badge took it.
    public func handleTap(at point: CGPoint) -> Bool {
        guard !self.isHidden, self.point(inside: point, with: nil), let tap = self.tap else {
            return false
        }
        tap(self)
        return true
    }

    @objc private func tapGesture(_ recognizer: UITapGestureRecognizer) {
        if recognizer.state == .ended, let tap = self.tap {
            tap(self)
        }
    }

    override public func point(inside point: CGPoint, with event: UIEvent?) -> Bool {
        return self.bounds.insetBy(dx: -6.0, dy: -6.0).contains(point)
    }
}
