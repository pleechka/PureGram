import Foundation
import UIKit
import UIKit.UIGestureRecognizerSubclass
import Display
import SwiftSignalKit
import AccountContext
import PGCore
import PGHooks
import PGSmoothnessSampler

/// Watches the main thread and the display while «Замер плавности» is on.
///
/// Frames are counted only while something moves: a finger is down, a list runs on, a screen opens. The
/// rest of the time the display link stands still, so the phone may lower the display's rate as usual, and
/// only long pauses of the main thread are written down. What is not visible from here is the drawing in
/// the system's process; `PGSmoothnessMetrics` brings the system's own numbers for it.
///
/// Main thread only.
final class PGSmoothnessRecorder: NSObject {
    static let shared = PGSmoothnessRecorder()

    /// How long frames are counted after a touch, a list's last movement, a change of screen and a return
    /// to the app. Seconds.
    private static let afterTouch: Double = 1.5
    private static let afterScroll: Double = 0.4
    private static let afterScreen: Double = 1.0
    private static let afterReturn: Double = 5.0
    /// Animations of a new screen belong to its opening for this long.
    private static let opening: Double = 0.7
    private static let launch: Double = 3.0
    private static let writeInterval: Double = 20.0
    /// Samples begin when a turn of the run loop has taken this much, before a frame at 120 Hz is late.
    private static let sampleAfter: UInt64 = 6_000_000
    private static let sampleInterval: UInt64 = 2_000_000

    private struct Key: Equatable {
        var screen: String
        var motion: PGSmoothnessMotion
    }

    private(set) var isRunning = false
    /// Raised when the recordings on disk changed.
    let changes = ValuePromise<Int>(0, ignoreRepeated: false)
    private var changeCount = 0

    private var writer: PGSmoothnessWriter?
    private var link: CADisplayLink?
    private var observers: [CFRunLoopObserver] = []
    private weak var navigation: NavigationController?
    private weak var window: Window1?
    private var touchObserver: PGSmoothnessTouchObserver?
    private var counterView: PGSmoothnessCounterView?

    // The clock is the sampler's: nanoseconds, the same time `CACurrentMediaTime()` counts.
    private var startedAt: UInt64 = 0
    private var activeUntil: UInt64 = 0
    private var writtenAt: UInt64 = 0
    private var trimmedAt: UInt64 = 0
    private var lastTick: UInt64 = 0
    private var lastMainCPU: UInt64 = 0
    private var lastProcessCPU: UInt64 = 0
    private var turnStart: UInt64 = 0
    private var sawTimers = false
    private var turns: [(start: UInt64, end: UInt64)] = []
    private var secondClock: PGSmoothnessSecondClock?
    private var layersCountedAt: UInt64 = 0

    private var counter = PGSmoothnessFrameCounter()
    private var stats: [PGSmoothnessStats] = []
    private var statsKey: Key?
    private var statsIndex = 0

    private var isAppActive = true
    private var activeSince: UInt64?
    private var foreground: Double = 0.0

    private var launchInfo: PGSmoothnessRecording.Launch?
    private var launchUntil: UInt64 = 0
    private var processStart: Double = 0.0

    private var screen = PGSmoothnessScreens.start
    private var previousScreen: String?
    private var screenChangedAt: UInt64 = 0
    private weak var topController: UIViewController?
    private weak var tabs: TabBarController?
    private var overlay: String?
    private var ticksToOverlay = 0

    private var isFingerDown = false
    private weak var scrollView: UIScrollView?

    private override init() {
        super.init()
    }

    // MARK: - From the app

    /// Called once at launch, before the app's first screen.
    func register() {
        PGLifecycleHooks.rootControllersDidLoad.register({ context, navigationController in
            PGSmoothnessRecorder.shared.rootControllersDidLoad(context: context, navigationController: navigationController)
        })
        PGLifecycleHooks.applicationDidBecomeActive.register({
            PGSmoothnessRecorder.shared.setAppActive(true)
        })
        PGLifecycleHooks.applicationWillResignActive.register({
            PGSmoothnessRecorder.shared.setAppActive(false)
        })
        // Started in the background, or the first moments of a usual start: «active» comes a little later.
        self.isAppActive = UIApplication.shared.applicationState == .active
        if PGSmoothnessSettings.isEnabled.value {
            if self.isOverdue {
                PGSmoothnessSettings.isEnabled.set(false)
            } else {
                self.start(atLaunch: true)
            }
        }
    }

    func setEnabled(_ value: Bool) {
        if value == PGSmoothnessSettings.isEnabled.value {
            return
        }
        PGSmoothnessSettings.isEnabled.set(value)
        if value {
            PGSmoothnessSettings.enabledAt.set(Date().timeIntervalSince1970)
            self.start(atLaunch: false)
        } else {
            self.stop()
        }
    }

    func setShowsCounter(_ value: Bool) {
        PGSmoothnessSettings.showsCounter.set(value)
        self.updateCounterView()
    }

    /// The user cleared the recordings: the current one starts over.
    func removeAll() {
        let wasRunning = self.isRunning
        if wasRunning {
            self.stop()
        }
        PGSmoothnessStore.removeAll()
        if wasRunning {
            self.start(atLaunch: false)
        }
        self.notifyChange()
    }

    /// Writes what there is so far; the completion is called on the main thread.
    func write(completion: @escaping () -> Void) {
        guard let writer = self.writer else {
            completion()
            return
        }
        let now = pg_smoothness_now()
        self.writtenAt = now
        writer.write(stats: self.stats, launch: self.launchInfo, foreground: self.foregroundTime(now), completion: {
            Queue.mainQueue().async {
                completion()
            }
        })
    }

    private var isOverdue: Bool {
        return Date().timeIntervalSince1970 - PGSmoothnessSettings.enabledAt.value > PGSmoothnessSettings.maximumDuration
    }

    func notifyChange() {
        self.changeCount += 1
        self.changes.set(self.changeCount)
    }

    private func rootControllersDidLoad(context: AccountContext, navigationController: NavigationController) {
        guard context.sharedContext.applicationBindings.isMainApp else {
            return
        }
        self.navigation = navigationController
        self.window = context.sharedContext.mainWindow
        if self.isRunning {
            if self.launchInfo != nil && self.launchInfo?.toRoot == nil {
                self.launchInfo?.toRoot = self.sinceProcessStart()
            }
            self.attachToWindow()
        }
    }

    private func setAppActive(_ value: Bool) {
        if value == self.isAppActive {
            return
        }
        self.isAppActive = value
        guard self.isRunning else {
            return
        }
        let now = pg_smoothness_now()
        if value {
            self.activeSince = now
            self.extendActivity(now, by: PGSmoothnessRecorder.afterReturn)
        } else {
            self.foreground = self.foregroundTime(now)
            self.activeSince = nil
            self.isFingerDown = false
            self.pauseLink()
            self.write(completion: { [weak self] in
                self?.notifyChange()
            })
        }
    }

    private func foregroundTime(_ now: UInt64) -> Double {
        return self.foreground + (self.activeSince.map { seconds(now, since: $0) } ?? 0.0)
    }

    // MARK: - Start and stop

    private func start(atLaunch: Bool) {
        if self.isRunning {
            return
        }
        let date = Date().timeIntervalSince1970
        guard let url = PGSmoothnessStore.newRecording(started: date) else {
            return
        }
        let info = Bundle.main.infoDictionary
        let device = UIDevice.current
        let processInfo = ProcessInfo.processInfo
        let recording = PGSmoothnessRecording(
            started: date,
            app: (info?["CFBundleShortVersionString"] as? String) ?? "",
            build: (info?["CFBundleVersion"] as? String) ?? "",
            system: device.systemVersion,
            device: PGSmoothnessRecorder.modelIdentifier(),
            maximumRate: UIScreen.main.maximumFramesPerSecond,
            cores: processInfo.processorCount,
            memory: Int(processInfo.physicalMemory / (1024 * 1024))
        )
        self.writer = PGSmoothnessWriter(url: url, recording: recording)
        self.isRunning = true

        let now = pg_smoothness_now()
        self.startedAt = now
        self.writtenAt = now
        self.trimmedAt = now
        self.lastTick = now
        self.lastMainCPU = pg_smoothness_thread_cpu()
        self.lastProcessCPU = pg_smoothness_process_cpu()
        self.counter.reset()
        self.stats = []
        self.statsKey = nil
        self.foreground = 0.0
        self.activeSince = self.isAppActive ? now : nil
        self.launchInfo = nil
        self.launchUntil = 0
        self.previousScreen = nil
        self.screenChangedAt = 0
        self.screen = PGSmoothnessScreens.start

        self.processStart = pg_smoothness_process_start()
        // iOS may start the process long before the user opens the app; such a start says nothing.
        if atLaunch, self.processStart > 0.0, processInfo.environment["ActivePrewarm"] != "1" {
            let toModules = self.sinceProcessStart()
            if toModules >= 0.0 && toModules < 30_000.0 {
                self.launchInfo = PGSmoothnessRecording.Launch(toModules: toModules, toRoot: nil, toFrame: nil)
                self.launchUntil = now + nanoseconds(30.0)
            }
        }

        let _ = pg_smoothness_sampler_start(PGSmoothnessRecorder.sampleAfter, PGSmoothnessRecorder.sampleInterval)
        self.addObservers()
        self.beginTurn(now)

        let link = CADisplayLink(target: PGSmoothnessLinkTarget { [weak self] link in
            self?.tick(link)
        }, selector: #selector(PGSmoothnessLinkTarget.tick(_:)))
        // The rate the app's own lists and animations ask for.
        link.preferredFrameRateRange = CAFrameRateRange(minimum: 80.0, maximum: 120.0, preferred: 120.0)
        link.add(to: .main, forMode: .common)
        self.link = link
        let secondClock = PGSmoothnessSecondClock()
        secondClock.start()
        self.secondClock = secondClock
        self.activeUntil = now
        self.extendActivity(now, by: atLaunch ? 10.0 : PGSmoothnessRecorder.afterReturn)

        self.attachToWindow()
        PGSmoothnessMetrics.shared.start()
        Queue.concurrentBackgroundQueue().async {
            PGSmoothnessStore.removeOldest()
        }
    }

    private func stop() {
        guard self.isRunning else {
            return
        }
        self.write(completion: { [weak self] in
            self?.notifyChange()
        })
        self.isRunning = false
        self.writer = nil
        self.link?.invalidate()
        self.link = nil
        self.secondClock?.stop()
        self.secondClock = nil
        self.turns = []
        for observer in self.observers {
            CFRunLoopRemoveObserver(CFRunLoopGetMain(), observer, .commonModes)
        }
        self.observers = []
        pg_smoothness_sampler_stop()
        self.turnStart = 0
        if let touchObserver = self.touchObserver {
            touchObserver.view?.removeGestureRecognizer(touchObserver)
            self.touchObserver = nil
        }
        self.isFingerDown = false
        self.updateCounterView()
        PGSmoothnessMetrics.shared.stop()
    }

    private func attachToWindow() {
        guard self.isRunning, let window = self.window else {
            return
        }
        if self.touchObserver == nil {
            let touchObserver = PGSmoothnessTouchObserver(changed: { [weak self] phase, touch in
                self?.touched(phase, touch)
            })
            window.hostView.eventView.addGestureRecognizer(touchObserver)
            self.touchObserver = touchObserver
        }
        self.updateCounterView()
    }

    private func updateCounterView() {
        if self.isRunning && PGSmoothnessSettings.showsCounter.value, let window = self.window {
            if self.counterView == nil {
                let container = window.hostView.containerView
                let counterView = PGSmoothnessCounterView(frame: container.bounds)
                container.addSubview(counterView)
                self.counterView = counterView
            }
        } else if let counterView = self.counterView {
            self.counterView = nil
            counterView.removeFromSuperview()
        }
    }

    private static func modelIdentifier() -> String {
        var info = utsname()
        uname(&info)
        return withUnsafeBytes(of: &info.machine) { bytes in
            return String(decoding: bytes.prefix(while: { $0 != 0 }), as: UTF8.self)
        }
    }

    /// Milliseconds.
    private func sinceProcessStart() -> Double {
        return rounded((Date().timeIntervalSince1970 - self.processStart) * 1000.0)
    }

    // MARK: - Turns of the run loop

    private func addObservers() {
        // First after the wake-up, last before sleep: the turn holds everything in between, the commit of
        // the layers included.
        let began = CFRunLoopObserverCreateWithHandler(kCFAllocatorDefault, CFRunLoopActivity.afterWaiting.rawValue | CFRunLoopActivity.beforeTimers.rawValue, true, CFIndex.min, { [weak self] _, activity in
            guard let self else {
                return
            }
            if activity == .beforeTimers {
                // A loop with work left does not sleep: its next round is a turn of its own.
                let isNextRound = self.sawTimers
                self.sawTimers = true
                if self.turnStart != 0 && !isNextRound {
                    return
                }
            } else {
                self.sawTimers = false
            }
            let now = pg_smoothness_now()
            self.endTurn(now)
            self.beginTurn(now)
        })
        let ended = CFRunLoopObserverCreateWithHandler(kCFAllocatorDefault, CFRunLoopActivity.beforeWaiting.rawValue, true, CFIndex.max, { [weak self] _, _ in
            guard let self else {
                return
            }
            self.sawTimers = false
            self.endTurn(pg_smoothness_now())
            pg_smoothness_turn_ended()
        })
        for observer in [began, ended] {
            if let observer {
                CFRunLoopAddObserver(CFRunLoopGetMain(), observer, .commonModes)
                self.observers.append(observer)
            }
        }
    }

    private func beginTurn(_ now: UInt64) {
        self.turnStart = now
        pg_smoothness_turn_began(now)
    }

    private func endTurn(_ now: UInt64) {
        let start = self.turnStart
        self.turnStart = 0
        guard start != 0 else {
            return
        }
        if self.link?.isPaused == false && now - start >= 200_000 && self.turns.count < 256 {
            self.turns.append((start, now))
        }
        if self.link?.isPaused == true && self.isAppActive && seconds(now, since: start) >= PGSmoothness.pause && UIApplication.shared.applicationState != .background {
            self.recordPause(from: start, to: now)
        }
        if seconds(now, since: self.trimmedAt) > 1.0 {
            self.trimmedAt = now
            // The hitch that is not over yet still needs its samples.
            self.writer?.trim(before: min(start, self.lastTick))
        }
    }

    private func recordPause(from: UInt64, to: UInt64) {
        self.updateScreen(to, checkOverlay: true)
        let duration = seconds(to, since: from)
        self.withStats(motion: .idle) { stats in
            stats.addPause(duration)
        }
        self.addHitch(motion: .idle, length: duration, interval: 0.0, lost: 0, mainCPU: nil, processCPU: nil, from: from, to: to)
    }

    // MARK: - Frames

    private func extendActivity(_ now: UInt64, by duration: Double) {
        self.activeUntil = max(self.activeUntil, now + nanoseconds(duration))
        if let link = self.link, link.isPaused, self.isAppActive {
            self.counter.reset()
            self.turns = []
            link.isPaused = false
            self.secondClock?.setPaused(false)
        }
    }

    private func pauseLink() {
        self.link?.isPaused = true
        self.secondClock?.setPaused(true)
        self.counter.reset()
        self.counterView?.pause()
    }

    private func tick(_ link: CADisplayLink) {
        let now = pg_smoothness_now()
        let mainCPU = pg_smoothness_thread_cpu()
        let processCPU = pg_smoothness_process_cpu()
        self.updateScreen(now, checkOverlay: false)
        let isScrolling = self.isScrolling
        let motion = self.motion(now, isScrolling: isScrolling)

        if self.launchInfo != nil && now < self.launchUntil {
            self.launchTick(now)
        }
        if let step = self.counter.tick(timestamp: link.timestamp, interval: link.targetTimestamp - link.timestamp) {
            let mainTime = Double(mainCPU - self.lastMainCPU) / 1_000_000_000.0
            let processTime = Double(processCPU - self.lastProcessCPU) / 1_000_000_000.0
            self.withStats(motion: motion) { stats in
                stats.add(step, mainCPU: mainTime, processCPU: processTime)
            }
            if step.lost > 0 {
                self.addHitch(motion: motion, length: step.duration, interval: step.interval, lost: step.lost, mainCPU: mainTime, processCPU: processTime, from: self.lastTick, to: now)
            }
            self.counterView?.add(step)
        }
        self.lastTick = now
        self.turns = []
        self.lastMainCPU = mainCPU
        self.lastProcessCPU = processCPU

        if isScrolling {
            self.extendActivity(now, by: PGSmoothnessRecorder.afterScroll)
        }
        if now > self.activeUntil && !self.isFingerDown {
            self.pauseLink()
        }
        if seconds(now, since: self.writtenAt) > PGSmoothnessRecorder.writeInterval && !isScrolling && !self.isFingerDown {
            self.write(completion: { [weak self] in
                self?.notifyChange()
            })
            if self.isOverdue {
                self.setEnabled(false)
            }
        }
    }

    /// The first frames: the time before them is a hitch of its own, with the longest stacks of all.
    private func launchTick(_ now: UInt64) {
        if self.launchInfo?.toRoot != nil && self.launchInfo?.toFrame == nil {
            self.launchInfo?.toFrame = self.sinceProcessStart()
            self.launchUntil = now + nanoseconds(PGSmoothnessRecorder.launch)
        }
        if self.lastTick == self.startedAt {
            self.addHitch(motion: .launch, length: seconds(now, since: self.startedAt), interval: 0.0, lost: 0, mainCPU: nil, processCPU: nil, from: self.startedAt, to: now)
        }
    }

    private func addHitch(motion: PGSmoothnessMotion, length: Double, interval: Double, lost: Int, mainCPU: Double?, processCPU: Double?, from: UInt64, to: UInt64) {
        let screenChanged = self.screenChangedAt != 0 && seconds(to, since: self.screenChangedAt) < PGSmoothnessRecorder.opening
        var hitch = PGSmoothnessHitch(
            at: rounded(seconds(to, since: self.startedAt)),
            screen: self.screen,
            from: screenChanged ? self.previousScreen : nil,
            motion: motion,
            length: rounded(length * 1000.0),
            interval: rounded(interval * 1000.0),
            lost: lost,
            mainCPU: rounded((mainCPU ?? 0.0) * 1000.0),
            processCPU: rounded((processCPU ?? 0.0) * 1000.0)
        )
        hitch.thermal = ProcessInfo.processInfo.thermalState.rawValue
        hitch.lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
        if interval > 0.0 {
            self.addDetails(&hitch, from: from, to: to)
        }
        self.writer?.add(hitch, from: from, to: to)
    }

    private func addDetails(_ hitch: inout PGSmoothnessHitch, from: UInt64, to: UInt64) {
        var turns = self.turns
        if self.turnStart != 0 && self.turnStart < to {
            turns.append((self.turnStart, to))
        }
        let parts = turns.map { (start: max($0.start, from), end: min($0.end, to)) }.filter { $0.end > $0.start }
        hitch.busy = rounded(parts.reduce(0.0) { $0 + seconds($1.end, since: $1.start) } * 1000.0)
        hitch.turns = parts.filter { $0.end - $0.start >= 1_000_000 }.prefix(24).map { part in
            return [rounded(seconds(part.start, since: from) * 1000.0), rounded(seconds(part.end, since: part.start) * 1000.0)]
        }
        if let clock = self.secondClock?.ticks(from: from, to: to) {
            hitch.clockTicks = clock.count
            hitch.clockPause = rounded(clock.longest * 1000.0)
        }
        // Counting takes milliseconds itself.
        if hitch.length >= 80.0, seconds(to, since: self.layersCountedAt) > 3.0, let window = self.window {
            self.layersCountedAt = to
            hitch.layers = PGSmoothnessLayers.count(in: window.hostView.containerView.layer)
        }
    }

    private func withStats(motion: PGSmoothnessMotion, _ update: (inout PGSmoothnessStats) -> Void) {
        let key = Key(screen: self.screen, motion: motion)
        if self.statsKey != key {
            self.statsKey = key
            if let index = self.stats.firstIndex(where: { $0.screen == key.screen && $0.motion == key.motion }) {
                self.statsIndex = index
            } else {
                self.statsIndex = self.stats.count
                self.stats.append(PGSmoothnessStats(screen: key.screen, motion: key.motion))
            }
        }
        update(&self.stats[self.statsIndex])
    }

    // MARK: - What moves, and where

    private var isScrolling: Bool {
        guard let scrollView = self.scrollView else {
            return false
        }
        return scrollView.isDragging || scrollView.isDecelerating
    }

    private func motion(_ now: UInt64, isScrolling: Bool) -> PGSmoothnessMotion {
        if self.launchInfo != nil && now < self.launchUntil {
            return .launch
        }
        if self.screenChangedAt != 0 && seconds(now, since: self.screenChangedAt) < PGSmoothnessRecorder.opening {
            return .opening
        }
        if isScrolling {
            return .scroll
        }
        return self.isFingerDown ? .finger : .settling
    }

    private func updateScreen(_ now: UInt64, checkOverlay: Bool) {
        guard let navigation = self.navigation else {
            return
        }
        let top = navigation.topViewController
        if top !== self.topController {
            self.topController = top
            self.tabs = top as? TabBarController
        }
        self.ticksToOverlay -= 1
        if checkOverlay || self.ticksToOverlay <= 0 {
            // Media, menus and sheets lie above the screens. The lists are made anew on every call.
            self.ticksToOverlay = 6
            self.overlay = PGSmoothnessScreens.overlay(navigation.overlayControllers + navigation.globalOverlayControllers)
        }
        let screen: String
        if let overlay = self.overlay {
            screen = overlay
        } else if let tabs = self.tabs {
            screen = tabs.currentController.map { PGSmoothnessScreens.name($0, isTab: true) } ?? PGSmoothnessScreens.start
        } else if let top {
            screen = PGSmoothnessScreens.name(top, isTab: false)
        } else {
            return
        }
        if screen != self.screen {
            self.previousScreen = self.screen
            self.screen = screen
            self.screenChangedAt = now
            self.extendActivity(now, by: PGSmoothnessRecorder.afterScreen)
        }
    }

    private func touched(_ phase: PGSmoothnessTouchObserver.Phase, _ touch: UITouch?) {
        let now = pg_smoothness_now()
        switch phase {
        case .began:
            self.isFingerDown = true
            if let touch {
                self.scrollView = touch.view.flatMap(PGSmoothnessRecorder.scrollView(over:))
                let delay = Double(now) / 1_000_000_000.0 - touch.timestamp
                if delay >= 0.0 && delay < 10.0 {
                    self.updateScreen(now, checkOverlay: true)
                    self.withStats(motion: .finger) { stats in
                        stats.addTouch(delay: delay)
                    }
                }
            }
        case .moved:
            break
        case .ended:
            self.isFingerDown = false
        }
        self.extendActivity(now, by: PGSmoothnessRecorder.afterTouch)
    }

    /// The list under a finger. Telegram's lists keep the scroll view beside their rows and only lend its pan
    /// gesture to the view around both.
    private static func scrollView(over view: UIView) -> UIScrollView? {
        var current: UIView? = view
        while let view = current {
            if let scrollView = view as? UIScrollView {
                return scrollView
            }
            if let recognizers = view.gestureRecognizers {
                for subview in view.subviews {
                    if let scrollView = subview as? UIScrollView, recognizers.contains(scrollView.panGestureRecognizer) {
                        return scrollView
                    }
                }
            }
            current = view.superview
        }
        return nil
    }
}

private func seconds(_ time: UInt64, since start: UInt64) -> Double {
    return time > start ? Double(time - start) / 1_000_000_000.0 : 0.0
}

private func nanoseconds(_ seconds: Double) -> UInt64 {
    return UInt64(seconds * 1_000_000_000.0)
}

/// To a hundredth: the report is read by people too.
private func rounded(_ value: Double) -> Double {
    return (value * 100.0).rounded() / 100.0
}

/// A display link holds its target.
private final class PGSmoothnessLinkTarget: NSObject {
    private let action: (CADisplayLink) -> Void

    init(_ action: @escaping (CADisplayLink) -> Void) {
        self.action = action
        super.init()
    }

    @objc func tick(_ link: CADisplayLink) {
        self.action(link)
    }
}

/// Sees touches and takes no part in them: it never begins, so it neither stops nor waits for another
/// recognizer.
final class PGSmoothnessTouchObserver: UIGestureRecognizer, UIGestureRecognizerDelegate {
    enum Phase {
        case began
        case moved
        case ended
    }

    private let changed: (Phase, UITouch?) -> Void

    init(changed: @escaping (Phase, UITouch?) -> Void) {
        self.changed = changed
        super.init(target: nil, action: nil)
        self.cancelsTouchesInView = false
        self.delaysTouchesBegan = false
        self.delaysTouchesEnded = false
        self.delegate = self
    }

    override func canPrevent(_ preventedGestureRecognizer: UIGestureRecognizer) -> Bool {
        return false
    }

    override func canBePrevented(by preventingGestureRecognizer: UIGestureRecognizer) -> Bool {
        return false
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
        return true
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesBegan(touches, with: event)
        self.changed(.began, touches.first)
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesMoved(touches, with: event)
        self.changed(.moved, touches.first)
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesEnded(touches, with: event)
        self.finishIfNeeded(event)
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesCancelled(touches, with: event)
        self.finishIfNeeded(event)
    }

    private func finishIfNeeded(_ event: UIEvent) {
        let isOver = event.touches(for: self)?.allSatisfy({ $0.phase == .ended || $0.phase == .cancelled }) ?? true
        if isOver {
            self.changed(.ended, nil)
            self.state = .failed
        }
    }
}
