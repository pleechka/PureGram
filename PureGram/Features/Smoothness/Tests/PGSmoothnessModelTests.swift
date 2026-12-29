import Foundation
import XCTest

// Compiled together with PGSmoothnessModel.swift.

final class PGSmoothnessModelTests: XCTestCase {
    private let frame = 1.0 / 120.0

    func testSteadyFramesLoseNothing() {
        var counter = PGSmoothnessFrameCounter()
        XCTAssertNil(counter.tick(timestamp: 1.0, interval: self.frame))
        for index in 1 ... 10 {
            let step = counter.tick(timestamp: 1.0 + Double(index) * self.frame, interval: self.frame)
            XCTAssertEqual(step?.frames, 1)
            XCTAssertEqual(step?.lost, 0)
            XCTAssertEqual(step?.late, 0.0)
        }
    }

    func testLateFrame() throws {
        var counter = PGSmoothnessFrameCounter()
        let _ = counter.tick(timestamp: 1.0, interval: self.frame)
        let step = try XCTUnwrap(counter.tick(timestamp: 1.0 + 6.0 * self.frame, interval: self.frame))
        XCTAssertEqual(step.frames, 6)
        XCTAssertEqual(step.lost, 5)
        XCTAssertEqual(step.late, 5.0 * self.frame, accuracy: 0.0001)
    }

    func testSlowerRateIsNotALoss() {
        var counter = PGSmoothnessFrameCounter()
        let _ = counter.tick(timestamp: 1.0, interval: self.frame)
        // The display went from 120 to 60 Hz, and back.
        XCTAssertEqual(counter.tick(timestamp: 1.0 + 1.0 / 60.0, interval: 1.0 / 60.0)?.lost, 0)
        XCTAssertEqual(counter.tick(timestamp: 1.0 + 2.0 / 60.0, interval: self.frame)?.lost, 0)
    }

    func testPauseIsNotCounted() {
        var counter = PGSmoothnessFrameCounter()
        let _ = counter.tick(timestamp: 1.0, interval: self.frame)
        counter.reset()
        XCTAssertNil(counter.tick(timestamp: 60.0, interval: self.frame))
        XCTAssertNil(counter.tick(timestamp: 60.0, interval: self.frame))
        XCTAssertNil(counter.tick(timestamp: 61.0, interval: 0.0))
    }

    private func stats(_ screen: String, _ motion: PGSmoothnessMotion, frames: Int, late: [Int]) -> PGSmoothnessStats {
        var result = PGSmoothnessStats(screen: screen, motion: motion)
        for _ in 0 ..< frames {
            result.add(PGSmoothnessFrameCounter.Step(frames: 1, lost: 0, duration: self.frame, late: 0.0, interval: self.frame), mainCPU: 0.001, processCPU: 0.002)
        }
        for lost in late {
            result.add(PGSmoothnessFrameCounter.Step(frames: lost + 1, lost: lost, duration: Double(lost + 1) * self.frame, late: Double(lost) * self.frame, interval: self.frame), mainCPU: 0.001, processCPU: 0.002)
        }
        return result
    }

    private func recording(_ stats: [PGSmoothnessStats]) -> PGSmoothnessRecording {
        var result = PGSmoothnessRecording(started: 0.0, app: "1", build: "1", system: "26.4", device: "iPhone18,2", maximumRate: 120, cores: 6, memory: 12000)
        result.stats = stats
        return result
    }

    func testTotals() {
        let list = self.stats("List", .scroll, frames: 1190, late: [1, 9])
        XCTAssertEqual(list.frames, 1202)
        XCTAssertEqual(list.lost, 10)
        XCTAssertEqual(list.hitches, 2)
        XCTAssertEqual(list.visible, 1)
        XCTAssertEqual(list.worst, 0.075, accuracy: 0.0001)
        XCTAssertEqual(list.rates.keys.sorted(), ["120"])
        XCTAssertEqual(PGSmoothness.ratio(list), 10.0 / 1202.0 * 1000.0, accuracy: 0.001)

        var idle = PGSmoothnessStats(screen: "List", motion: .idle)
        idle.addPause(0.4)
        let recordings = [self.recording([list, idle]), self.recording([self.stats("List", .finger, frames: 600, late: []), self.stats("Chat", .scroll, frames: 600, late: [4, 4]), self.stats("Blink", .scroll, frames: 1, late: [9])])]
        let total = PGSmoothness.total(recordings)
        // Pauses without motion are not lost frames.
        XCTAssertEqual(total.lost, 27)
        XCTAssertEqual(total.worst, 0.075, accuracy: 0.0001)

        let screens = PGSmoothness.screens(recordings)
        XCTAssertEqual(screens.map({ $0.screen }), ["Chat", "List"])
        XCTAssertEqual(screens.last?.frames, 1802)
    }

    func testShortestHitchGoesFirst() {
        var recording = self.recording([])
        for index in 0 ..< PGSmoothness.maximumHitches + 5 {
            recording.add(PGSmoothnessHitch(at: Double(index), screen: "List", from: nil, motion: .scroll, length: index == 3 ? 1000.0 : Double(20 + index), interval: 8.33, lost: 2, mainCPU: 1.0, processCPU: 1.0))
        }
        XCTAssertEqual(recording.hitches.count, PGSmoothness.maximumHitches)
        XCTAssertEqual(recording.droppedHitches, 5)
        XCTAssertEqual(PGSmoothness.longest([recording], count: 1).first?.at, 3.0)
        XCTAssertFalse(recording.hitches.contains(where: { $0.at == 0.0 }))
    }

    func testStacks() throws {
        let kernel = PGSmoothnessStackTable.LoadedImage(start: 0x2000, end: 0x3000, name: "libsystem_kernel.dylib", uuid: "K", isSystem: true)
        let app = PGSmoothnessStackTable.LoadedImage(start: 0x1000, end: 0x1800, name: "App", uuid: "A", isSystem: false)
        var loads = 0
        let table = PGSmoothnessStackTable(maximumStacks: 2, loadImages: {
            loads += 1
            return [kernel, app]
        }, symbol: { "name \($0)" })
        XCTAssertEqual(table.add(addresses: [0x2010, 0x1004], key: "List|scroll"), 0)
        XCTAssertEqual(table.add(addresses: [0x2010, 0x1004], key: "List|scroll"), 0)
        XCTAssertEqual(table.add(addresses: [0x1004, 0x9000], key: "List|scroll"), 1)
        XCTAssertNil(table.add(addresses: [0x1008], key: "List|scroll"))
        let result = table.snapshot()
        XCTAssertEqual(result.images.map({ $0.name }), ["libsystem_kernel.dylib", "App"])
        // 0x1008 was seen, though its stack did not fit.
        XCTAssertEqual(result.frames, [[0, 0x10], [1, 0x4], [-1, 0x9000], [1, 0x8]])
        XCTAssertEqual(result.names, [0: "name \(0x2010)"])
        XCTAssertEqual(result.stacks, [[0, 1], [1, 2]])
        XCTAssertEqual(result.profile, ["List|scroll": [[0, 2], [1, 1]]])
        XCTAssertEqual(result.dropped, 1)
        XCTAssertEqual(loads, 2)

        var recording = self.recording([])
        recording.stacks = result
        // Waiting in the kernel is the work of whoever called it.
        let libraries = PGSmoothness.libraries([recording])
        XCTAssertEqual(libraries.map({ $0.name }), ["App"])
        XCTAssertEqual(libraries.first?.share, 1.0)

        let decoded = try JSONDecoder().decode(PGSmoothnessRecording.self, from: JSONEncoder().encode(recording))
        XCTAssertEqual(decoded.stacks.names, result.names)
        XCTAssertEqual(decoded.stacks.profile, result.profile)
    }

    func testGaps() {
        let millisecond: UInt64 = 1_000_000
        let times = [5, 13, 21, 100, 108].map { UInt64($0) * millisecond }
        let steady = PGSmoothness.gaps(times: times, from: 5 * millisecond, to: 25 * millisecond)
        XCTAssertEqual(steady.count, 2)
        XCTAssertEqual(steady.longest, 0.008, accuracy: 0.0001)
        let held = PGSmoothness.gaps(times: times, from: 13 * millisecond, to: 108 * millisecond)
        XCTAssertEqual(held.count, 2)
        XCTAssertEqual(held.longest, 0.079, accuracy: 0.0001)
        XCTAssertEqual(PGSmoothness.gaps(times: [], from: 0, to: 50 * millisecond).longest, 0.05, accuracy: 0.0001)
    }

    func testOldRecordingIsRead() throws {
        let hitch = PGSmoothnessHitch(at: 1.0, screen: "List", from: nil, motion: .scroll, length: 100.0, interval: 8.33, lost: 11, mainCPU: 1.0, processCPU: 1.0)
        var object = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(hitch)) as? [String: Any])
        for key in ["busy", "turns", "clockTicks", "clockPause", "layers"] {
            object[key] = nil
        }
        let decoded = try JSONDecoder().decode(PGSmoothnessHitch.self, from: JSONSerialization.data(withJSONObject: object))
        XCTAssertEqual(decoded, hitch)
    }

    func testNoRecordings() {
        XCTAssertEqual(PGSmoothness.total([]).time, 0.0)
        XCTAssertEqual(PGSmoothness.ratio(PGSmoothness.total([])), 0.0)
        XCTAssertTrue(PGSmoothness.libraries([]).isEmpty)
        XCTAssertEqual(PGSmoothness.waitingShare([]), 0.0)
    }
}
