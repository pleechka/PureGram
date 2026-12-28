import AppIntents
import Foundation

// What iOS itself can ask PureGram for: the Focus filter («Настройки» ▸ «Фокусирование» ▸ a Focus ▸ «Фильтры
// фокусирования» ▸ PureGram) and the «Режим призрака» action of Shortcuts and its automations. No entitlement
// is needed, so both work in a sideloaded app. Linked into the app's executable (iOS looks intents up by the
// metadata of the app itself), apart from the features: a request goes through `PGGhostIntentInbox`
// (GhostScheduleRunner.swift), which repeats the names below. The texts are in <language>.lproj/PureGramIntents.strings.

private enum PureGramIntentRequest: String {
    case focus = "PureGramIntents.focus"
    case ghostMode = "PureGramIntents.ghostMode"

    @MainActor
    func send(_ isOn: Bool) {
        UserDefaults.standard.set(isOn, forKey: self.rawValue)
        NotificationCenter.default.post(name: Notification.Name("PureGramIntentsDidChange"), object: nil)
    }
}

/// iOS runs it with the chosen values when the Focus comes on and with the default ones when it goes off:
/// the default must be "off".
@available(iOS 16.0, *)
struct PureGramFocusFilter: SetFocusFilterIntent {
    static let title: LocalizedStringResource = LocalizedStringResource("Ghost Mode", table: "PureGramIntents")
    static let description: IntentDescription? = IntentDescription(LocalizedStringResource("Turns ghost mode on in PureGram while this Focus is on.", table: "PureGramIntents"))

    @Parameter(title: LocalizedStringResource("Turn On Ghost Mode", table: "PureGramIntents"), default: false)
    var isOn: Bool

    var displayRepresentation: DisplayRepresentation {
        if self.isOn {
            return DisplayRepresentation(title: LocalizedStringResource("Ghost Mode: On", table: "PureGramIntents"))
        } else {
            return DisplayRepresentation(title: LocalizedStringResource("Ghost Mode: Not Changed", table: "PureGramIntents"))
        }
    }

    func perform() async throws -> some IntentResult {
        await PureGramIntentRequest.focus.send(self.isOn)
        return .result()
    }
}

@available(iOS 16.0, *)
struct PureGramGhostModeIntent: AppIntent {
    static let title: LocalizedStringResource = LocalizedStringResource("Set Ghost Mode", table: "PureGramIntents")
    static let description: IntentDescription? = IntentDescription(LocalizedStringResource("Turns ghost mode on or off in all accounts of PureGram.", table: "PureGramIntents"))

    @Parameter(title: LocalizedStringResource("Ghost Mode", table: "PureGramIntents"), default: true)
    var isOn: Bool

    func perform() async throws -> some IntentResult {
        await PureGramIntentRequest.ghostMode.send(self.isOn)
        return .result()
    }
}
