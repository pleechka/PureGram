import Foundation
import UIKit
import SwiftSignalKit
import DeviceModel
import PGCore
import PGUsageConfig

enum PGUsageSettings {
    static let isEnabled = PGSetting<Bool>("usage.isEnabled", default: true, flags: [.noExport])
    static let installId = PGSetting<String>("usage.installId", default: "", flags: [.noExport])

    static let server = PGUsageServer(setting: PGUsageServerSetting())
}

final class PGUsageReporter {
    static let shared = PGUsageReporter()

    private static let firstDelay = 5.0
    private static let interval = 120.0

    private var observers: [NSObjectProtocol] = []
    private var timer: SwiftSignalKit.Timer?
    private var isActive = false
    private var isCounted = false
    private var settingDisposable: Disposable?

    func start() {
        assert(Thread.isMainThread)
        guard PGUsageSettings.server != nil, self.observers.isEmpty else {
            return
        }
        self.observers = [
            NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main, using: { [weak self] _ in
                self?.setIsActive(true)
            }),
            NotificationCenter.default.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main, using: { [weak self] _ in
                self?.setIsActive(false)
            })
        ]
        self.settingDisposable = (PGUsageSettings.isEnabled.signal |> deliverOnMainQueue).start(next: { [weak self] isEnabled in
            self?.update(isEnabled: isEnabled)
        })
    }

    private func setIsActive(_ value: Bool) {
        if self.isActive != value {
            self.isActive = value
            self.update(isEnabled: PGUsageSettings.isEnabled.value)
        }
    }

    private func update(isEnabled: Bool) {
        if self.isActive && isEnabled {
            if self.timer == nil {
                self.schedule(after: PGUsageReporter.firstDelay)
            }
        } else {
            self.timer?.invalidate()
            self.timer = nil
            if self.isCounted {
                self.isCounted = false
                self.send(isLeaving: true)
            }
        }
        if !isEnabled {
            PGUsageSettings.installId.reset()
        }
    }

    private func schedule(after delay: Double) {
        let timer = SwiftSignalKit.Timer(timeout: delay, repeat: false, completion: { [weak self] in
            guard let self else {
                return
            }
            self.isCounted = true
            self.send(isLeaving: false)
            self.schedule(after: PGUsageReporter.interval)
        }, queue: .mainQueue())
        self.timer = timer
        timer.start()
    }

    private func send(isLeaving: Bool) {
        guard let server = PGUsageSettings.server else {
            return
        }
        if PGUsageSettings.installId.value.isEmpty {
            PGUsageSettings.installId.set(PGUsagePing.makeId())
        }
        let ping = PGUsagePing(
            id: PGUsageSettings.installId.value,
            build: (Bundle.main.infoDictionary?["CFBundleVersion"] as? String) ?? "",
            system: UIDevice.current.systemVersion,
            device: DeviceModel.currentModelCode(),
            language: PGLocalization.shared.languageCode,
            isLeaving: isLeaving
        )
        guard let body = try? JSONEncoder().encode(ping) else {
            return
        }
        let request = PGNetworkRequest(url: server.url.appendingPathComponent("v1/ping"), maxBytes: 1024, body: body, pinnedCertificate: server.certificate)
        let _ = PGNetwork.shared.fetch(request).startStandalone()
    }
}
