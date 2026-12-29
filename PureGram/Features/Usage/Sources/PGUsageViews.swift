import Foundation
import UIKit
import Display
import TelegramPresentationData

final class PGUsageOnlineView: UIView {
    static let height: CGFloat = 116.0

    private let valueLabel = UILabel()
    private let titleLabel = UILabel()

    init() {
        super.init(frame: CGRect())
        self.valueLabel.textAlignment = .center
        self.valueLabel.adjustsFontSizeToFitWidth = true
        self.titleLabel.textAlignment = .center
        self.addSubview(self.valueLabel)
        self.addSubview(self.titleLabel)
        self.isAccessibilityElement = true
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func update(theme: PresentationTheme, value: String, title: String) {
        self.valueLabel.font = Font.with(size: 48.0, design: .round, weight: .semibold, traits: [])
        self.valueLabel.textColor = theme.list.itemPrimaryTextColor
        self.valueLabel.text = value
        self.titleLabel.font = Font.regular(15.0)
        self.titleLabel.textColor = theme.list.itemSecondaryTextColor
        self.titleLabel.text = title
        self.accessibilityLabel = title
        self.accessibilityValue = value
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        self.valueLabel.frame = CGRect(x: 16.0, y: 15.0, width: max(0.0, self.bounds.width - 32.0), height: 56.0)
        self.titleLabel.frame = CGRect(x: 16.0, y: 74.0, width: max(0.0, self.bounds.width - 32.0), height: 20.0)
    }
}

struct PGUsageBar: Equatable {
    let title: String
    let value: Int
}

/// Bars of one series. A tap shows the value of the bar under the finger, at first of the last one.
final class PGUsageChartView: UIView {
    static let height: CGFloat = 196.0

    private var bars: [PGUsageBar] = []
    private var theme: PresentationTheme?
    private var number: (Int) -> String = { "\($0)" }
    private var selected: Int?

    init() {
        super.init(frame: CGRect())
        self.backgroundColor = .clear
        self.contentMode = .redraw
        self.isAccessibilityElement = true
        self.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(self.tapped)))
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func update(theme: PresentationTheme, bars: [PGUsageBar], number: @escaping (Int) -> String) {
        if self.bars.map(\.title) != bars.map(\.title) {
            self.selected = nil
        }
        self.theme = theme
        self.bars = bars
        self.number = number
        self.setNeedsDisplay()
        self.accessibilityValue = bars.map { "\($0.title): \(number($0.value))" }.joined(separator: ", ")
    }

    private var plot: CGRect {
        return CGRect(x: 16.0, y: 62.0, width: max(1.0, self.bounds.width - 32.0 - 40.0), height: max(1.0, self.bounds.height - 62.0 - 34.0))
    }

    private var slot: CGFloat {
        return min(44.0, self.plot.width / CGFloat(max(1, self.bars.count)))
    }

    @objc private func tapped(_ recognizer: UITapGestureRecognizer) {
        guard !self.bars.isEmpty else {
            return
        }
        let index = Int((recognizer.location(in: self).x - self.plot.minX) / self.slot)
        self.selected = max(0, min(self.bars.count - 1, index))
        self.setNeedsDisplay()
    }

    override func draw(_ rect: CGRect) {
        guard let theme = self.theme, !self.bars.isEmpty else {
            return
        }
        let plot = self.plot
        let slot = self.slot
        let selected = self.selected ?? self.bars.count - 1
        let scale = pgUsageScale(self.bars.map(\.value).max() ?? 0)
        let small: [NSAttributedString.Key: Any] = [.font: Font.regular(12.0), .foregroundColor: theme.list.itemSecondaryTextColor]

        let value = NSAttributedString(string: self.number(self.bars[selected].value), attributes: [.font: Font.semibold(22.0), .foregroundColor: theme.list.itemPrimaryTextColor])
        value.draw(at: CGPoint(x: 16.0, y: 12.0))
        NSAttributedString(string: self.bars[selected].title, attributes: [.font: Font.regular(14.0), .foregroundColor: theme.list.itemSecondaryTextColor]).draw(at: CGPoint(x: 16.0 + ceil(value.size().width) + 8.0, y: 19.0))

        theme.list.itemBlocksSeparatorColor.setFill()
        for (part, mark) in [(CGFloat(0.0), scale), (CGFloat(1.0), 0)] {
            let y = plot.minY + plot.height * part
            UIRectFill(CGRect(x: plot.minX, y: y, width: plot.width, height: UIScreenPixel))
            NSAttributedString(string: self.number(mark), attributes: small).draw(at: CGPoint(x: plot.maxX + 6.0, y: y - 8.0))
        }

        let width = max(2.0, min(24.0, slot - 2.0))
        for (index, bar) in self.bars.enumerated() where bar.value > 0 {
            let height = max(2.0, plot.height * CGFloat(bar.value) / CGFloat(scale))
            let frame = CGRect(x: plot.minX + slot * CGFloat(index) + (slot - width) / 2.0, y: plot.maxY - height, width: width, height: height)
            let radius = min(4.0, width / 2.0, height)
            theme.list.itemAccentColor.withAlphaComponent(index == selected ? 1.0 : 0.45).setFill()
            UIBezierPath(roundedRect: frame, byRoundingCorners: [.topLeft, .topRight], cornerRadii: CGSize(width: radius, height: radius)).fill()
        }

        let first = NSAttributedString(string: self.bars[0].title, attributes: small)
        first.draw(at: CGPoint(x: plot.minX, y: plot.maxY + 8.0))
        if self.bars.count > 1 {
            let last = NSAttributedString(string: self.bars[self.bars.count - 1].title, attributes: small)
            let x = max(plot.minX + first.size().width + 12.0, plot.minX + slot * CGFloat(self.bars.count) - last.size().width)
            last.draw(at: CGPoint(x: x, y: plot.maxY + 8.0))
        }
    }
}
