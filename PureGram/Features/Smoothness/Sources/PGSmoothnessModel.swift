import Foundation

// What «Замер плавности» writes down. Foundation only: the rules here are tested on a Mac.

/// What the user was doing when a frame was due.
enum PGSmoothnessMotion: String, Codable, CaseIterable {
    /// The first seconds after the app was started.
    case launch
    /// A screen was being opened or closed.
    case opening
    /// A list moved, under the finger or by itself.
    case scroll
    /// A finger was down without a list moving: swipes, the keyboard, a long press.
    case finger
    /// Right after a touch: animations that follow it.
    case settling
    /// Nothing moved. Only long pauses are written down: they delay the answer to the next touch.
    case idle
}

/// Counts frames from the display's ticks.
///
/// A tick carries the time of the refresh it belongs to. When the main thread is held up, the next tick
/// comes with a later refresh, and the difference is what the eye saw: the same picture for longer.
struct PGSmoothnessFrameCounter {
    struct Step: Equatable {
        /// Frames the display had time for, the late ones included.
        var frames: Int
        var lost: Int
        /// From refresh to refresh, and how much of that was too long. Seconds.
        var duration: Double
        var late: Double
        var interval: Double
    }

    private var last: Double?
    private var lastInterval: Double = 0.0

    /// After a pause: the next tick only starts the count.
    mutating func reset() {
        self.last = nil
    }

    mutating func tick(timestamp: Double, interval: Double) -> Step? {
        guard interval > 0.0 else {
            return nil
        }
        defer {
            self.last = timestamp
            self.lastInterval = interval
        }
        guard let last = self.last, timestamp > last else {
            return nil
        }
        // The display changes its rate by itself: a step to a slower rate is not a lost frame.
        let expected = max(interval, self.lastInterval)
        let duration = timestamp - last
        let frames = max(1, Int((duration / expected).rounded()))
        let late = frames > 1 ? duration - expected : 0.0
        return Step(frames: frames, lost: frames - 1, duration: duration, late: late, interval: expected)
    }
}

/// Totals for one screen and one kind of motion.
struct PGSmoothnessStats: Codable, Equatable {
    var screen: String
    var motion: PGSmoothnessMotion
    /// Seconds in which frames were due.
    var time: Double = 0.0
    var frames: Int = 0
    var lost: Int = 0
    /// Seconds by which frames were late: Apple's «hitch time».
    var late: Double = 0.0
    var hitches: Int = 0
    /// Hitches of at least `PGSmoothness.visible`.
    var visible: Int = 0
    var worst: Double = 0.0
    /// Seconds at each refresh rate, by its rounded number («120», «80», «60»).
    var rates: [String: Double] = [:]
    /// Touches, and how long the app took to notice each. Seconds.
    var touches: Int = 0
    var touchDelay: Double = 0.0
    var worstTouchDelay: Double = 0.0
    /// Processor time of the main thread and of the whole app while frames were due. Seconds.
    var mainCPU: Double = 0.0
    var processCPU: Double = 0.0

    init(screen: String, motion: PGSmoothnessMotion) {
        self.screen = screen
        self.motion = motion
    }

    mutating func add(_ step: PGSmoothnessFrameCounter.Step, mainCPU: Double, processCPU: Double) {
        self.time += step.duration
        self.frames += step.frames
        self.lost += step.lost
        self.late += step.late
        self.mainCPU += mainCPU
        self.processCPU += processCPU
        self.rates[PGSmoothness.rateName(step.interval), default: 0.0] += step.duration
        if step.lost > 0 {
            self.hitches += 1
            self.worst = max(self.worst, step.late)
            if step.late >= PGSmoothness.visible {
                self.visible += 1
            }
        }
    }

    /// A pause with nothing moving: no frame was due, so it does not count as lost time.
    mutating func addPause(_ duration: Double) {
        self.hitches += 1
        self.worst = max(self.worst, duration)
        if duration >= PGSmoothness.visible {
            self.visible += 1
        }
    }

    mutating func addTouch(delay: Double) {
        self.touches += 1
        self.touchDelay += delay
        self.worstTouchDelay = max(self.worstTouchDelay, delay)
    }

    mutating func merge(_ other: PGSmoothnessStats) {
        self.time += other.time
        self.frames += other.frames
        self.lost += other.lost
        self.late += other.late
        self.hitches += other.hitches
        self.visible += other.visible
        self.worst = max(self.worst, other.worst)
        self.touches += other.touches
        self.touchDelay += other.touchDelay
        self.worstTouchDelay = max(self.worstTouchDelay, other.worstTouchDelay)
        self.mainCPU += other.mainCPU
        self.processCPU += other.processCPU
        for (rate, time) in other.rates {
            self.rates[rate, default: 0.0] += time
        }
    }
}

/// One late frame, or one long pause.
struct PGSmoothnessHitch: Codable, Equatable {
    /// Seconds since the recording began.
    var at: Double
    var screen: String
    /// The screen before, when it changed during the hitch or right before it.
    var from: String?
    var motion: PGSmoothnessMotion
    /// Milliseconds: how long the picture stood, and how long a frame lasts at this rate.
    var length: Double
    var interval: Double
    var lost: Int
    /// Milliseconds of processor time in that while: the main thread's own, and the whole app's. A main
    /// thread that worked less than the hitch lasted was waiting for something.
    var mainCPU: Double
    var processCPU: Double
    /// The same moments: samples of the main thread, and how many of them caught it waiting.
    var samples: Int = 0
    var waiting: Int = 0
    /// [stack, how many samples], the most frequent first.
    var stacks: [[Int]] = []
    /// 0 normal, 1 fair, 2 serious, 3 critical.
    var thermal: Int = 0
    var lowPower: Bool = false
    var memory: Int = 0
    /// Milliseconds the main thread's turns took, and [from the hitch's start, length] of each noticeable one.
    var busy: Double?
    var turns: [[Double]]?
    /// The clock on another thread: its ticks during the hitch and the longest pause between them, milliseconds.
    var clockTicks: Int?
    var clockPause: Double?
    var layers: [String: Int]?
}

/// One start of the app while the measurement was on.
struct PGSmoothnessRecording: Codable {
    struct Image: Codable, Equatable {
        var name: String
        var uuid: String
    }

    /// The first screen, milliseconds after the process was started.
    struct Launch: Codable, Equatable {
        var toModules: Double
        var toRoot: Double?
        var toFrame: Double?
    }

    static let currentVersion = 1

    var version: Int = PGSmoothnessRecording.currentVersion
    var started: Double
    var app: String
    var build: String
    var system: String
    var device: String
    var maximumRate: Int
    var cores: Int
    /// Memory of the phone, MB.
    var memory: Int
    var launch: Launch?
    /// Seconds with the app on the screen.
    var foreground: Double = 0.0
    var stats: [PGSmoothnessStats] = []
    /// The longest ones, in the order they came.
    var hitches: [PGSmoothnessHitch] = []
    /// Hitches that did not fit.
    var droppedHitches: Int = 0
    var stacks = PGSmoothnessStacks()

    init(started: Double, app: String, build: String, system: String, device: String, maximumRate: Int, cores: Int, memory: Int) {
        self.started = started
        self.app = app
        self.build = build
        self.system = system
        self.device = device
        self.maximumRate = maximumRate
        self.cores = cores
        self.memory = memory
    }

    mutating func add(_ hitch: PGSmoothnessHitch) {
        self.hitches.append(hitch)
        if self.hitches.count > PGSmoothness.maximumHitches {
            // The shortest goes: what matters is what was seen.
            if let index = self.hitches.indices.min(by: { self.hitches[$0].length < self.hitches[$1].length }) {
                self.hitches.remove(at: index)
            }
            self.droppedHitches += 1
        }
    }
}

/// The main thread's stacks, each frame and each stack written down once.
struct PGSmoothnessStacks: Codable {
    var images: [PGSmoothnessRecording.Image] = []
    /// [image, offset from its start]; image −1 with a whole address when no image holds it.
    var frames: [[Int]] = []
    /// Names the system gives for its own code: its symbols are not in the app's build.
    var names: [Int: String] = [:]
    /// Frames, the innermost first.
    var stacks: [[Int]] = []
    /// Samples of late frames by «screen|motion»: [stack, how many].
    var profile: [String: [[Int]]] = [:]
    /// Samples that did not fit.
    var dropped: Int = 0
}

/// Fills `PGSmoothnessStacks` from raw addresses.
final class PGSmoothnessStackTable {
    struct LoadedImage {
        var start: UInt64
        var end: UInt64
        var name: String
        var uuid: String
        var isSystem: Bool
    }

    private let loadImages: () -> [LoadedImage]
    private let symbol: (UInt64) -> String?
    private var loaded: [LoadedImage] = []
    private var imageIndices: [UInt64: Int] = [:]
    private var frameIndices: [UInt64: Int] = [:]
    private var stackIndices: [[Int]: Int] = [:]
    private var profile: [String: [Int: Int]] = [:]
    private var table = PGSmoothnessStacks()
    private let maximumStacks: Int

    init(maximumStacks: Int = PGSmoothness.maximumStacks, loadImages: @escaping () -> [LoadedImage], symbol: @escaping (UInt64) -> String?) {
        self.maximumStacks = maximumStacks
        self.loadImages = loadImages
        self.symbol = symbol
    }

    /// The stack's index; nil when the table is full.
    func add(addresses: [UInt64], key: String) -> Int? {
        let frames = addresses.map(self.frame)
        let index: Int
        if let known = self.stackIndices[frames] {
            index = known
        } else {
            if self.table.stacks.count >= self.maximumStacks {
                self.table.dropped += 1
                return nil
            }
            index = self.table.stacks.count
            self.table.stacks.append(frames)
            self.stackIndices[frames] = index
        }
        self.profile[key, default: [:]][index, default: 0] += 1
        return index
    }

    func snapshot() -> PGSmoothnessStacks {
        var result = self.table
        result.profile = self.profile.mapValues { counts in
            return counts.sorted(by: { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }).map { [$0.key, $0.value] }
        }
        return result
    }

    private func frame(_ address: UInt64) -> Int {
        if let known = self.frameIndices[address] {
            return known
        }
        let index = self.table.frames.count
        if let image = self.image(holding: address) {
            self.table.frames.append([self.index(of: image), Int(address - image.start)])
            if image.isSystem, let name = self.symbol(address) {
                self.table.names[index] = name
            }
        } else {
            self.table.frames.append([-1, Int(address)])
        }
        self.frameIndices[address] = index
        return index
    }

    private func image(holding address: UInt64) -> LoadedImage? {
        if let image = self.find(address) {
            return image
        }
        // Loaded since the list was made.
        self.loaded = self.loadImages().sorted(by: { $0.start < $1.start })
        return self.find(address)
    }

    private func find(_ address: UInt64) -> LoadedImage? {
        var low = 0
        var high = self.loaded.count
        while low < high {
            let middle = (low + high) / 2
            if self.loaded[middle].start <= address {
                low = middle + 1
            } else {
                high = middle
            }
        }
        if low == 0 {
            return nil
        }
        let image = self.loaded[low - 1]
        return address < image.end ? image : nil
    }

    private func index(of image: LoadedImage) -> Int {
        if let known = self.imageIndices[image.start] {
            return known
        }
        let index = self.table.images.count
        self.table.images.append(PGSmoothnessRecording.Image(name: image.name, uuid: image.uuid))
        self.imageIndices[image.start] = index
        return index
    }
}

enum PGSmoothness {
    /// A frame late by this much is seen as a jerk. Seconds.
    static let visible: Double = 0.025
    /// A pause this long is written down even when nothing moves. Seconds.
    static let pause: Double = 0.05
    static let maximumHitches = 400

    static func gaps(times: [UInt64], from: UInt64, to: UInt64) -> (count: Int, longest: Double) {
        var last = from
        var count = 0
        var longest: UInt64 = 0
        for time in times where time > from && time < to {
            count += 1
            longest = max(longest, time - last)
            last = time
        }
        if to > last {
            longest = max(longest, to - last)
        }
        return (count, Double(longest) / 1_000_000_000.0)
    }

    static let maximumStacks = 4000

    static func rateName(_ interval: Double) -> String {
        return String(Int((1.0 / interval / 5.0).rounded()) * 5)
    }

    /// Milliseconds of late frames per second of motion, Apple's measure: under 5 is smooth, from 10 the
    /// jerks are plain to see.
    static func ratio(_ stats: PGSmoothnessStats) -> Double {
        return stats.time > 0.0 ? stats.late * 1000.0 / stats.time : 0.0
    }

    /// One total for all recordings, screens and kinds of motion.
    static func total(_ recordings: [PGSmoothnessRecording]) -> PGSmoothnessStats {
        var result = PGSmoothnessStats(screen: "", motion: .scroll)
        for stats in recordings.flatMap({ $0.stats }) where stats.motion != .idle {
            result.merge(stats)
        }
        return result
    }

    /// Totals by screen, the least smooth first. Screens seen for a moment say nothing and are left out.
    static func screens(_ recordings: [PGSmoothnessRecording], minimumTime: Double = 1.0) -> [PGSmoothnessStats] {
        var result: [String: PGSmoothnessStats] = [:]
        for stats in recordings.flatMap({ $0.stats }) where stats.motion != .idle {
            result[stats.screen, default: PGSmoothnessStats(screen: stats.screen, motion: .scroll)].merge(stats)
        }
        return result.values.filter({ $0.time >= minimumTime }).sorted(by: { lhs, rhs in
            let left = PGSmoothness.ratio(lhs)
            let right = PGSmoothness.ratio(rhs)
            return left != right ? left > right : lhs.screen < rhs.screen
        })
    }

    static func longest(_ recordings: [PGSmoothnessRecording], count: Int) -> [PGSmoothnessHitch] {
        return Array(recordings.flatMap({ $0.hitches }).sorted(by: { $0.length > $1.length }).prefix(count))
    }

    /// Libraries that only carry the work of others: the first one above them is named instead.
    private static let carriers: Set<String> = [
        "libobjc.A.dylib", "libsystem_kernel.dylib", "libsystem_platform.dylib", "libsystem_pthread.dylib", "libsystem_malloc.dylib",
        "libsystem_c.dylib", "libdispatch.dylib", "libswiftCore.dylib", "libswiftDispatch.dylib", "libswift_Concurrency.dylib",
        "libc++.1.dylib", "libc++abi.dylib", "libdyld.dylib", "dyld", "libsystem_blocks.dylib", "libsystem_trace.dylib"
    ]

    /// Whose code the late frames were spent in: shares of the samples by library, the largest first.
    static func libraries(_ recordings: [PGSmoothnessRecording]) -> [(name: String, share: Double)] {
        var counts: [String: Int] = [:]
        var total = 0
        for recording in recordings {
            let table = recording.stacks
            for entry in table.profile.values.flatMap({ $0 }) where entry.count == 2 && table.stacks.indices.contains(entry[0]) {
                var name: String?
                for frame in table.stacks[entry[0]] {
                    let image = table.frames[frame][0]
                    guard image >= 0 else {
                        continue
                    }
                    let candidate = table.images[image].name
                    if name == nil {
                        name = candidate
                    }
                    if !PGSmoothness.carriers.contains(candidate) {
                        name = candidate
                        break
                    }
                }
                if let name {
                    counts[name, default: 0] += entry[1]
                    total += entry[1]
                }
            }
        }
        if total == 0 {
            return []
        }
        return counts.sorted(by: { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }).map { ($0.key, Double($0.value) / Double(total)) }
    }

    /// Share of the samples that caught the main thread waiting instead of working.
    static func waitingShare(_ recordings: [PGSmoothnessRecording]) -> Double {
        let hitches = recordings.flatMap({ $0.hitches })
        let samples = hitches.reduce(0, { $0 + $1.samples })
        return samples > 0 ? Double(hitches.reduce(0, { $0 + $1.waiting })) / Double(samples) : 0.0
    }
}
