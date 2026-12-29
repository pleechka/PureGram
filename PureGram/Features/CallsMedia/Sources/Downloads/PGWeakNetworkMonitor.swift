import CoreTelephony
import Foundation
import Network
import PGCore

/// Low Data Mode, 2G or 3G.
final class PGWeakNetworkMonitor {
    static let shared = PGWeakNetworkMonitor()

    private let queue = DispatchQueue(label: "org.puregram.weak-network")
    private let monitor = NWPathMonitor()
    private let telephony = CTTelephonyNetworkInfo()
    private var observer: NSObjectProtocol?

    static func register() {
        let _ = PGWeakNetwork.mode
        PGWeakNetworkMonitor.shared.start()
    }

    private func start() {
        self.monitor.pathUpdateHandler = { [weak self] path in
            self?.update(path)
        }
        self.observer = NotificationCenter.default.addObserver(forName: .CTServiceRadioAccessTechnologyDidChange, object: nil, queue: nil, using: { [weak self] _ in
            self?.queue.async {
                if let self {
                    self.update(self.monitor.currentPath)
                }
            }
        })
        self.monitor.start(queue: self.queue)
    }

    private func update(_ path: NWPath) {
        PGWeakNetwork.update(isConnectionWeak: path.isConstrained || (path.usesInterfaceType(.cellular) && self.isSlowRadio()))
    }

    private func isSlowRadio() -> Bool {
        let radios = self.telephony.serviceCurrentRadioAccessTechnology ?? [:]
        guard let radio = self.telephony.dataServiceIdentifier.flatMap({ radios[$0] }) ?? radios.values.first else {
            return false
        }
        return radio != CTRadioAccessTechnologyLTE && radio != CTRadioAccessTechnologyNR && radio != CTRadioAccessTechnologyNRNSA
    }
}
