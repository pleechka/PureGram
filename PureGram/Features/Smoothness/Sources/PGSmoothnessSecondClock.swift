import Foundation
import UIKit
import QuartzCore
import PGSmoothnessSampler

/// A display link on its own thread. When it stops together with the main one, the system held the picture.
final class PGSmoothnessSecondClock: NSObject {
    private let lock = NSLock()
    private var times: [UInt64] = []
    private var runLoop: CFRunLoop?
    private var link: CADisplayLink?

    func start() {
        let isReady = DispatchSemaphore(value: 0)
        let thread = Thread {
            let link = CADisplayLink(target: self, selector: #selector(self.tick))
            link.preferredFrameRateRange = CAFrameRateRange(minimum: 80.0, maximum: 120.0, preferred: 120.0)
            link.add(to: .current, forMode: .common)
            self.link = link
            self.runLoop = CFRunLoopGetCurrent()
            isReady.signal()
            CFRunLoopRun()
            link.invalidate()
        }
        thread.name = "PureGram.smoothness.clock"
        thread.qualityOfService = .userInteractive
        thread.start()
        isReady.wait()
    }

    func stop() {
        if let runLoop = self.runLoop {
            CFRunLoopStop(runLoop)
        }
        self.runLoop = nil
    }

    func setPaused(_ value: Bool) {
        guard let runLoop = self.runLoop, let link = self.link else {
            return
        }
        CFRunLoopPerformBlock(runLoop, CFRunLoopMode.commonModes.rawValue) {
            link.isPaused = value
        }
        CFRunLoopWakeUp(runLoop)
    }

    func ticks(from: UInt64, to: UInt64) -> (count: Int, longest: Double) {
        self.lock.lock()
        let times = self.times
        self.lock.unlock()
        return PGSmoothness.gaps(times: times, from: from, to: to)
    }

    @objc private func tick() {
        let now = pg_smoothness_now()
        self.lock.lock()
        self.times.append(now)
        if self.times.count > 512 {
            self.times.removeFirst(256)
        }
        self.lock.unlock()
    }
}

enum PGSmoothnessLayers {
    /// What the system has to draw: all layers, the ones that show what is behind them, and running animations.
    static func count(in window: CALayer) -> [String: Int] {
        var layers = 0
        var effects = 0
        var filters = 0
        var animations = 0
        var pending = [window]
        while let layer = pending.popLast(), layers < 20000 {
            if layer.isHidden || layer.opacity == 0.0 {
                continue
            }
            layers += 1
            let name = NSStringFromClass(type(of: layer))
            if name.contains("Backdrop") || name.contains("Portal") || name.contains("SDF") {
                effects += 1
            }
            if let current = layer.filters, !current.isEmpty {
                filters += 1
            }
            animations += layer.animationKeys()?.count ?? 0
            if let sublayers = layer.sublayers {
                pending.append(contentsOf: sublayers)
            }
        }
        return ["layers": layers, "effects": effects, "filters": filters, "animations": animations]
    }
}
