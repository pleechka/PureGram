import Foundation
import MetricKit
import SwiftSignalKit

/// What iOS itself measured: it sees the part of a hitch the app can not, the drawing in the system's own
/// process. The system hands it over about once a day, while the measurement is on.
final class PGSmoothnessMetrics: NSObject, MXMetricManagerSubscriber {
    static let shared = PGSmoothnessMetrics()

    /// Only what tells about speed.
    private static let kept: Set<String> = [
        "timeStampBegin", "timeStampEnd", "appVersion", "animationMetrics", "applicationResponsivenessMetrics", "applicationLaunchMetrics",
        "cpuMetrics", "gpuMetrics", "displayMetrics", "memoryMetrics", "diskIOMetrics", "applicationTimeMetrics"
    ]

    private var isStarted = false

    /// Main thread.
    func start() {
        if self.isStarted {
            return
        }
        self.isStarted = true
        let manager = MXMetricManager.shared
        manager.add(self)
        Queue.concurrentBackgroundQueue().async {
            self.save(manager.pastPayloads)
        }
    }

    /// Main thread.
    func stop() {
        if self.isStarted {
            self.isStarted = false
            MXMetricManager.shared.remove(self)
        }
    }

    func didReceive(_ payloads: [MXMetricPayload]) {
        self.save(payloads)
    }

    private func save(_ payloads: [MXMetricPayload]) {
        for payload in payloads {
            guard let object = try? JSONSerialization.jsonObject(with: payload.jsonRepresentation()) as? [String: Any] else {
                continue
            }
            let kept = object.filter { PGSmoothnessMetrics.kept.contains($0.key) }
            if let data = try? JSONSerialization.data(withJSONObject: kept) {
                PGSmoothnessStore.saveMetrics(data, begin: payload.timeStampBegin)
            }
        }
    }
}
