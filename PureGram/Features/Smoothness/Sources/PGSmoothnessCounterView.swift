import Foundation
import UIKit

/// «Кадры на экране»: how many frames the display got in the last half a second, under the cutout where
/// nothing else is drawn. Redrawn twice a second, so it hardly weighs on what it measures.
final class PGSmoothnessCounterView: UIView {
    private static let period: Double = 0.5
    private static let size = CGSize(width: 74.0, height: 12.0)

    private let label = UILabel()
    private var time: Double = 0.0
    private var frames = 0
    private var lost = 0
    private var lostTotal = 0

    override init(frame: CGRect) {
        super.init(frame: frame)
        self.isUserInteractionEnabled = false
        self.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        self.accessibilityElementsHidden = true
        self.label.font = UIFont.monospacedDigitSystemFont(ofSize: 9.0, weight: .semibold)
        self.label.textAlignment = .center
        self.label.textColor = .white
        self.label.backgroundColor = UIColor(white: 0.0, alpha: 0.65)
        self.label.layer.cornerRadius = PGSmoothnessCounterView.size.height / 2.0
        self.label.clipsToBounds = true
        self.label.text = "–"
        self.addSubview(self.label)
    }

    required init?(coder: NSCoder) {
        preconditionFailure()
    }

    func add(_ step: PGSmoothnessFrameCounter.Step) {
        self.time += step.duration
        self.frames += step.frames - step.lost
        self.lost += step.lost
        if self.time >= PGSmoothnessCounterView.period {
            self.lostTotal += self.lost
            self.label.text = "\(Int((Double(self.frames) / self.time).rounded())) · −\(self.lostTotal)"
            self.label.textColor = self.lost == 0 ? .white : UIColor(red: 1.0, green: 0.62, blue: 0.25, alpha: 1.0)
            self.time = 0.0
            self.frames = 0
            self.lost = 0
        }
    }

    /// Nothing moves: no frames are due, and the display may rest.
    func pause() {
        self.lostTotal += self.lost
        self.time = 0.0
        self.frames = 0
        self.lost = 0
        self.label.textColor = UIColor(white: 1.0, alpha: 0.6)
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let size = PGSmoothnessCounterView.size
        let top = max(0.0, (self.window?.safeAreaInsets.top ?? self.safeAreaInsets.top) - size.height)
        self.label.frame = CGRect(origin: CGPoint(x: floor((self.bounds.width - size.width) / 2.0), y: top), size: size)
    }
}
