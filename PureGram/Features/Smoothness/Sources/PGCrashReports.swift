import Foundation
import SwiftSignalKit
import Display
import AccountContext
import PresentationDataUtils
import CrashReporting
import PGCore
import PGHooks
import PGSettingsUI

/// «Отчёт о вылете»: iOS tells after a crash where it happened (`CrashReportCollector`). The report is offered once at
/// the next start and stays in «О PureGram»; it leaves the phone only when it is sent by hand.
enum PGCrashReports {
    // Main thread only.
    private static let latest = ValuePromise<CrashReport?>(nil, ignoreRepeated: true)
    private static var latestValue: CrashReport?
    private static var isStarted = false
    private static var isOffered = false
    private static var offerDisposable: Disposable?

    /// iOS hands over the crashes of earlier builds too: they stay in «О PureGram» without an offer.
    private static let currentBuild = Bundle.main.infoDictionary?["CFBundleVersion"] as? String

    static func register() {
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGCrashReports.start(context: context)
        })
        PGMenuRegistry.register(PGMenuRow(
            id: "crashReport.latest",
            section: .aboutInfo,
            order: 200,
            title: { PGStrings.CrashReport.Menu.title },
            subtitle: { PGStrings.CrashReport.Menu.info },
            icon: .bundle("Chat/Context Menu/Info"),
            kind: .action({ menuContext in
                if let report = PGCrashReports.latestValue {
                    PGCrashReports.share(report, context: menuContext.context)
                }
            }),
            isVisible: { _ in
                return PGCrashReports.latestValue != nil
            }
        ))
    }

    private static func start(context: AccountContext) {
        if !PGCrashReports.isStarted {
            PGCrashReports.isStarted = true
            NotificationCenter.default.addObserver(forName: CrashReportStore.didChange, object: nil, queue: nil, using: { _ in
                PGCrashReports.reload()
            })
            PGCrashReports.reload()
        }
        if PGCrashReports.isOffered {
            return
        }
        PGCrashReports.offerDisposable?.dispose()
        PGCrashReports.offerDisposable = (combineLatest(queue: .mainQueue(), PGCrashReports.latest.get(), context.sharedContext.applicationBindings.applicationIsActive, context.sharedContext.appLockContext.isPasscodeLocked)
        |> mapToSignal { report, isActive, isLocked -> Signal<CrashReport, NoError> in
            guard let report, !report.wasPresented, report.metadata.buildVersion == PGCrashReports.currentBuild, isActive, !isLocked else {
                return .never()
            }
            return Signal<CrashReport, NoError>.single(report) |> delay(2.0, queue: .mainQueue())
        }
        |> take(1)
        |> deliverOnMainQueue).start(next: { report in
            PGCrashReports.offer(report, context: context)
        })
    }

    private static func reload() {
        Queue.concurrentBackgroundQueue().async {
            let report = (try? CrashReportStore.shared.reports())?.first
            Queue.mainQueue().async {
                PGCrashReports.latestValue = report
                PGCrashReports.latest.set(report)
            }
        }
    }

    private static func offer(_ report: CrashReport, context: AccountContext) {
        PGCrashReports.isOffered = true
        Queue.concurrentBackgroundQueue().async {
            let ids = (try? CrashReportStore.shared.reports())?.map(\.id) ?? []
            try? CrashReportStore.shared.markPresented(ids: Set(ids))
        }
        context.sharedContext.mainWindow?.present(textAlertController(context: context, title: PGStrings.CrashReport.Offer.title, text: PGStrings.CrashReport.Offer.text, actions: [
            TextAlertAction(type: .genericAction, title: PGStrings.CrashReport.Offer.later, action: {}),
            TextAlertAction(type: .defaultAction, title: PGStrings.CrashReport.Offer.send, action: {
                PGCrashReports.share(report, context: context)
            })
        ]), on: .root)
    }

    private static func share(_ report: CrashReport, context: AccountContext) {
        let build = report.metadata.buildVersion.filter { $0.isASCII && $0.isNumber }
        let url = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("PureGram-crash-\(build)-\(report.id.prefix(8)).txt")
        guard (try? Data(report.text.utf8).write(to: url, options: .atomic)) != nil, let controller = pgReportShareScreen(context: context, report: url, mimeType: "text/plain") else {
            return
        }
        context.sharedContext.mainWindow?.present(controller, on: .root)
    }
}
