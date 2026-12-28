import Foundation
import SwiftSignalKit
import PGSmoothnessSampler

/// Joins hitches with the samples taken during them and keeps the recording on disk. Works on a queue of
/// its own: the main thread only hands over numbers.
final class PGSmoothnessWriter {
    private struct Sample {
        var time: UInt64
        var isWaiting: Bool
        var addresses: [UInt64]
    }

    private static let batch = 32

    private let queue = Queue(name: "PureGram.smoothness.writer", qos: .utility)
    private let url: URL
    private var recording: PGSmoothnessRecording
    private let table: PGSmoothnessStackTable
    private let buffer: UnsafeMutablePointer<pg_smoothness_sample_t>
    private var pending: [Sample] = []

    init(url: URL, recording: PGSmoothnessRecording) {
        self.url = url
        self.recording = recording
        self.table = PGSmoothnessStackTable(loadImages: PGSmoothnessWriter.loadedImages, symbol: PGSmoothnessWriter.symbol)
        self.buffer = UnsafeMutablePointer<pg_smoothness_sample_t>.allocate(capacity: PGSmoothnessWriter.batch)
    }

    deinit {
        self.buffer.deallocate()
    }

    /// `from`...`to`: the hitch by the sampler's clock.
    func add(_ hitch: PGSmoothnessHitch, from: UInt64, to: UInt64) {
        self.queue.async {
            var hitch = hitch
            self.drain()
            let key = "\(hitch.screen)|\(hitch.motion.rawValue)"
            var counts: [Int: Int] = [:]
            for sample in self.pending where sample.time >= from && sample.time <= to {
                hitch.samples += 1
                if sample.isWaiting {
                    hitch.waiting += 1
                }
                if let index = self.table.add(addresses: sample.addresses, key: key) {
                    counts[index, default: 0] += 1
                }
            }
            self.pending.removeAll(where: { $0.time <= to })
            hitch.stacks = counts.sorted(by: { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }).map { [$0.key, $0.value] }
            hitch.memory = Int(pg_smoothness_memory() / (1024 * 1024))
            self.recording.add(hitch)
        }
    }

    /// Lets go of samples of turns that delayed no frame, so that the sampler always has room.
    func trim(before time: UInt64) {
        self.queue.async {
            self.drain()
            self.pending.removeAll(where: { $0.time < time })
        }
    }

    func write(stats: [PGSmoothnessStats], launch: PGSmoothnessRecording.Launch?, foreground: Double, completion: @escaping () -> Void) {
        self.queue.async {
            self.recording.stats = stats
            self.recording.launch = launch
            self.recording.foreground = foreground
            self.recording.stacks = self.table.snapshot()
            if let data = try? JSONEncoder().encode(self.recording) {
                try? data.write(to: self.url, options: .atomic)
            }
            completion()
        }
    }

    private func drain() {
        while true {
            let count = Int(pg_smoothness_sampler_drain(self.buffer, Int32(PGSmoothnessWriter.batch)))
            for index in 0 ..< count {
                let sample = self.buffer.advanced(by: index)
                let addresses = Array(UnsafeBufferPointer(start: pg_smoothness_frames(sample), count: Int(sample.pointee.count)))
                self.pending.append(Sample(time: sample.pointee.time, isWaiting: sample.pointee.waiting != 0, addresses: addresses))
            }
            if count < PGSmoothnessWriter.batch {
                return
            }
        }
    }

    private static func loadedImages() -> [PGSmoothnessStackTable.LoadedImage] {
        // Room for libraries loaded between the two calls.
        let capacity = Int(pg_smoothness_images(nil, 0)) + 64
        let images = UnsafeMutablePointer<pg_smoothness_image_t>.allocate(capacity: capacity)
        defer {
            images.deallocate()
        }
        let count = min(capacity, Int(pg_smoothness_images(images, Int32(capacity))))
        return (0 ..< count).compactMap { index in
            let image = images[index]
            guard let path = image.path.flatMap({ String(cString: $0) }) else {
                return nil
            }
            let uuid = UUID(uuid: image.uuid).uuidString
            // The app's own code is named from the build's symbols, the system's from the phone.
            let isSystem = !path.contains(".app/")
            return PGSmoothnessStackTable.LoadedImage(start: image.start, end: image.end, name: (path as NSString).lastPathComponent, uuid: uuid, isSystem: isSystem)
        }
    }

    private static func symbol(_ address: UInt64) -> String? {
        var name = [CChar](repeating: 0, count: 256)
        guard pg_smoothness_symbol(address, &name, Int32(name.count)) else {
            return nil
        }
        let result = String(cString: name)
        // The system hides the names of its internal functions.
        return result.isEmpty || result.contains("redacted") ? nil : result
    }
}

/// The recordings on disk: one file for each start of the app.
enum PGSmoothnessStore {
    static let maximumRecordings = 12

    static var directory: URL? {
        guard let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        var url = base.appendingPathComponent("puregram-smoothness", isDirectory: true)
        if !FileManager.default.fileExists(atPath: url.path) {
            try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? url.setResourceValues(values)
        }
        return url
    }

    static func newRecording(started: Double) -> URL? {
        return PGSmoothnessStore.directory?.appendingPathComponent("recording-\(Int(started * 1000.0)).json")
    }

    /// The oldest first.
    private static func files(prefix: String) -> [URL] {
        guard let directory = PGSmoothnessStore.directory, let files = try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil) else {
            return []
        }
        return files.filter({ $0.lastPathComponent.hasPrefix(prefix) }).sorted(by: { $0.lastPathComponent < $1.lastPathComponent })
    }

    static func recordings() -> [PGSmoothnessRecording] {
        let decoder = JSONDecoder()
        return PGSmoothnessStore.files(prefix: "recording-").compactMap { url in
            guard let data = try? Data(contentsOf: url), let recording = try? decoder.decode(PGSmoothnessRecording.self, from: data) else {
                return nil
            }
            return recording.version == PGSmoothnessRecording.currentVersion ? recording : nil
        }
    }

    static func removeOldest() {
        for url in PGSmoothnessStore.files(prefix: "recording-").dropLast(PGSmoothnessStore.maximumRecordings) {
            try? FileManager.default.removeItem(at: url)
        }
    }

    static func removeAll() {
        for url in PGSmoothnessStore.files(prefix: "") {
            try? FileManager.default.removeItem(at: url)
        }
    }

    // MARK: - The system's own measurements

    static func saveMetrics(_ data: Data, begin: Date) {
        guard let url = PGSmoothnessStore.directory?.appendingPathComponent("metrics-\(Int(begin.timeIntervalSince1970)).json") else {
            return
        }
        try? data.write(to: url, options: .atomic)
        for url in PGSmoothnessStore.files(prefix: "metrics-").dropLast(7) {
            try? FileManager.default.removeItem(at: url)
        }
    }

    /// The report to share: all recordings and the system's measurements in one file.
    static func makeReport() -> URL? {
        let recordings = PGSmoothnessStore.recordings()
        if recordings.isEmpty {
            return nil
        }
        guard let encoded = try? JSONEncoder().encode(recordings), let recordingsObject = try? JSONSerialization.jsonObject(with: encoded) else {
            return nil
        }
        let metrics = PGSmoothnessStore.files(prefix: "metrics-").compactMap { url -> Any? in
            return (try? Data(contentsOf: url)).flatMap { try? JSONSerialization.jsonObject(with: $0) }
        }
        let report: [String: Any] = [
            "format": "puregram-smoothness",
            "version": PGSmoothnessRecording.currentVersion,
            "exported": Date().timeIntervalSince1970,
            "recordings": recordingsObject,
            "metrics": metrics
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: report) else {
            return nil
        }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd-HHmm"
        let directory = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("puregram-smoothness-report", isDirectory: true)
        try? FileManager.default.removeItem(at: directory)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let url = directory.appendingPathComponent("PureGram-smoothness-\(formatter.string(from: Date())).json")
        do {
            try data.write(to: url, options: .atomic)
        } catch {
            return nil
        }
        return url
    }
}
