import Foundation
import UIKit

// The badge pictures, drawn in code (no assets, sharp at any size): PureGram's letter alone, or cut
// out of a seal. One colour each: they are templates, tinted by the place that shows them.

enum PGNickBadgeArt {
    /// The letter's own box in the drawing it comes from (PureGram-Badge.svg).
    private static let markBounds = CGRect(x: 308.0, y: 271.0, width: 695.0, height: 769.0)

    private static let mark: CGPath = {
        let path = CGMutablePath()
        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
            return CGPoint(x: x, y: y)
        }
        path.move(to: p(1003, 271))
        path.addLine(to: p(548, 311))
        path.addCurve(to: p(309, 536), control1: p(410, 323), control2: p(310, 401))
        path.addCurve(to: p(389, 697), control1: p(308, 608), control2: p(339, 666))
        path.addCurve(to: p(328, 817), control1: p(350, 729), control2: p(328, 768))
        path.addLine(to: p(328, 1040))
        path.addLine(to: p(455, 998))
        path.addCurve(to: p(524, 913), control1: p(502, 983), control2: p(524, 957))
        path.addLine(to: p(524, 797))
        path.addCurve(to: p(694, 791), control1: p(594, 792), control2: p(645, 795))
        path.addCurve(to: p(941, 553), control1: p(834, 778), control2: p(941, 690))
        path.addCurve(to: p(905, 435), control1: p(941, 508), control2: p(929, 471))
        path.closeSubpath()
        // The counter: a speech bubble.
        path.move(to: p(475, 655))
        path.addLine(to: p(475, 526))
        path.addCurve(to: p(541, 460), control1: p(475, 488), control2: p(501, 460))
        path.addLine(to: p(695, 460))
        path.addCurve(to: p(797, 548), control1: p(754, 460), control2: p(797, 496))
        path.addCurve(to: p(679, 648), control1: p(797, 604), control2: p(752, 648))
        path.addLine(to: p(596, 648))
        path.addLine(to: p(511, 711))
        path.addLine(to: p(530, 648))
        path.closeSubpath()
        return path
    }()

    // Few heights, two pictures: the caches stay tiny. The tinted one is for the places that take a
    // finished picture (a bubble, a bulletin), a colour per theme.
    private static let lock = PGProfileExportLock()
    private static var templates: [String: UIImage] = [:]
    private static var tinted: [String: UIImage] = [:]

    /// The badge at a line height of `height` points, to be tinted. Any thread.
    static func template(for badge: PGNickBadge, height: CGFloat) -> UIImage {
        let key = "\(badge)|\(height)"
        if let image = PGNickBadgeArt.lock.withLock({ PGNickBadgeArt.templates[key] }) {
            return image
        }
        let image = PGNickBadgeArt.render(badge, height: height).withRenderingMode(.alwaysTemplate)
        PGNickBadgeArt.lock.withLock {
            PGNickBadgeArt.templates[key] = image
        }
        return image
    }

    /// The same picture in `color`. Any thread.
    static func image(for badge: PGNickBadge, height: CGFloat, color: UIColor) -> UIImage {
        var (red, green, blue, alpha): (CGFloat, CGFloat, CGFloat, CGFloat) = (0.0, 0.0, 0.0, 0.0)
        color.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        let key = "\(badge)|\(height)|\(red)|\(green)|\(blue)|\(alpha)"
        if let image = PGNickBadgeArt.lock.withLock({ PGNickBadgeArt.tinted[key] }) {
            return image
        }
        // Drawn, not only marked with the colour: `ASImageNode` shows the picture's own pixels.
        let template = PGNickBadgeArt.template(for: badge, height: height)
        let image = UIGraphicsImageRenderer(size: template.size).image { _ in
            template.withTintColor(color, renderingMode: .alwaysOriginal).draw(at: .zero)
        }.withRenderingMode(.alwaysOriginal)
        PGNickBadgeArt.lock.withLock {
            if PGNickBadgeArt.tinted.count > 32 {
                PGNickBadgeArt.tinted.removeAll()
            }
            PGNickBadgeArt.tinted[key] = image
        }
        return image
    }

    private static func render(_ badge: PGNickBadge, height: CGFloat) -> UIImage {
        let bounds = PGNickBadgeArt.markBounds
        switch badge {
        case .user:
            // A little lower than the line, as Telegram's own marks beside a name are.
            let markHeight = height - 2.0
            let scale = markHeight / bounds.height
            let size = CGSize(width: ceil(bounds.width * scale), height: height)
            return UIGraphicsImageRenderer(size: size).image { rendererContext in
                let context = rendererContext.cgContext
                context.translateBy(x: (size.width - bounds.width * scale) / 2.0, y: 1.0)
                context.scaleBy(x: scale, y: scale)
                context.translateBy(x: -bounds.minX, y: -bounds.minY)
                context.addPath(PGNickBadgeArt.mark)
                context.setFillColor(UIColor.black.cgColor)
                context.fillPath(using: .evenOdd)
            }
        case .team:
            let size = CGSize(width: height, height: height)
            return UIGraphicsImageRenderer(size: size).image { rendererContext in
                let context = rendererContext.cgContext
                let scale = height * 0.56 / bounds.height
                var transform = CGAffineTransform(translationX: height / 2.0 - bounds.midX * scale, y: height / 2.0 - bounds.midY * scale).scaledBy(x: scale, y: scale)
                context.addPath(PGNickBadgeArt.seal(side: height))
                if let mark = PGNickBadgeArt.mark.copy(using: &transform) {
                    context.addPath(mark)
                }
                context.setFillColor(UIColor.black.cgColor)
                context.fillPath(using: .evenOdd)
            }
        }
    }

    /// A round seal with ten soft waves along its edge.
    private static func seal(side: CGFloat) -> CGPath {
        let path = CGMutablePath()
        let center = side / 2.0
        let steps = 180
        for step in 0 ..< steps {
            let angle = CGFloat(step) / CGFloat(steps) * CGFloat.pi * 2.0
            let radius = center * (0.94 + 0.06 * cos(angle * 10.0))
            let point = CGPoint(x: center + radius * sin(angle), y: center - radius * cos(angle))
            if step == 0 {
                path.move(to: point)
            } else {
                path.addLine(to: point)
            }
        }
        path.closeSubpath()
        return path
    }
}
