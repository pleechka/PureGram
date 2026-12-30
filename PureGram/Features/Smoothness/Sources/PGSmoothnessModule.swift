import Foundation
import PGCore
import PGSettingsUI

enum PGSmoothnessSettings {
    /// «Замер плавности»: off until the user turns it on.
    static let isEnabled = PGSetting<Bool>("smoothness.isEnabled", default: false, flags: [.noExport])
    /// Seconds since 1970: a forgotten measurement ends by itself.
    static let enabledAt = PGSetting<Double>("smoothness.enabledAt", default: 0.0, flags: [.noExport])
    /// «Кадры на экране»: the counter under the cutout.
    static let showsCounter = PGSetting<Bool>("smoothness.showsCounter", default: false, flags: [.noExport])

    /// Two days: long enough for the system's daily report to come.
    static let maximumDuration: Double = 2.0 * 24.0 * 60.0 * 60.0

    static func declare() {
        let _ = PGSmoothnessSettings.isEnabled
        let _ = PGSmoothnessSettings.enabledAt
        let _ = PGSmoothnessSettings.showsCounter
    }
}

/// Entry point of the feature module PGSmoothness: «Замер плавности».
public enum PGSmoothnessModule {
    /// Called once on the main thread from `PGFeatures.registerAll()`, right after the menu's skeleton: a
    /// measurement that is on sees the start of every other feature.
    public static func register() {
        assert(Thread.isMainThread)
        PGSmoothnessSettings.declare()
        PGSmoothnessRecorder.shared.register()
        PGCrashReports.register()

        PGMenuRegistry.register(tab: PGMenuTabDescriptor(
            id: PGMenuTabID("more.puregramSettings.smoothness"),
            parent: .tab(.morePureGramSettings),
            title: { PGStrings.Smoothness.Menu.title },
            makeScreen: { context in
                return pgMakeSmoothnessScreen(context: context.context)
            },
            searchKeywords: { [PGStrings.Smoothness.Menu.keywords] }
        ), linkIn: .main(of: .morePureGramSettings), order: 500, subtitle: { PGStrings.Smoothness.Menu.info }, icon: .bundle("Chat/Context Menu/Speed"), label: { _ in
            return PGSmoothnessSettings.isEnabled.value ? PGStrings.Smoothness.Menu.isOn : nil
        })
    }
}
