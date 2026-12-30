import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramPresentationData
import AccountContext
import ItemListUI
import PresentationDataUtils
import DeviceModel
import PGCore
import PGSettingsUI

private let refreshInterval = 15.0
private let longestGroup = 8

private struct UsageRow: Equatable {
    enum Kind: Equatable {
        case header(String)
        case footer(String)
        case online(value: String, title: String)
        case chart([PGUsageBar])
        case value(title: String, label: String)
        case code(String)
        case action(title: String, isDestructive: Bool, isEnabled: Bool)
    }

    let id: String
    let kind: Kind
}

private final class UsageArguments {
    let setCode: (String) -> Void
    let tap: (String) -> Void

    init(setCode: @escaping (String) -> Void, tap: @escaping (String) -> Void) {
        self.setCode = setCode
        self.tap = tap
    }
}

private struct UsageEntry: ItemListNodeEntry {
    let row: UsageRow
    let section: ItemListSectionId
    let index: Int

    var stableId: String {
        return self.row.id
    }

    static func <(lhs: UsageEntry, rhs: UsageEntry) -> Bool {
        return lhs.index < rhs.index
    }

    func item(presentationData: ItemListPresentationData, arguments: Any) -> ListViewItem {
        let arguments = arguments as! UsageArguments
        let id = self.row.id
        switch self.row.kind {
        case let .header(text):
            return ItemListSectionHeaderItem(presentationData: presentationData, text: text.uppercased(), sectionId: self.section)
        case let .footer(text):
            return ItemListTextItem(presentationData: presentationData, text: .plain(text), sectionId: self.section)
        case let .online(value, title):
            return pgMakeViewItem(presentationData: presentationData, sectionId: self.section, height: PGUsageOnlineView.height, make: { PGUsageOnlineView() }, update: { view in
                (view as? PGUsageOnlineView)?.update(theme: presentationData.theme, value: value, title: title)
            })
        case let .chart(bars):
            return pgMakeViewItem(presentationData: presentationData, sectionId: self.section, height: PGUsageChartView.height, make: { PGUsageChartView() }, update: { view in
                (view as? PGUsageChartView)?.update(theme: presentationData.theme, bars: bars, number: UsageFormat.number)
            })
        case let .value(title, label):
            return ItemListDisclosureItem(presentationData: presentationData, systemStyle: .glass, title: title, label: label, sectionId: self.section, style: .blocks, disclosureStyle: .none, action: nil)
        case let .code(text):
            return ItemListSingleLineInputItem(presentationData: presentationData, systemStyle: .glass, title: NSAttributedString(), text: text, placeholder: PGStrings.Usage.Pair.placeholder, type: .regular(capitalization: false, autocorrection: false), clearType: .always, maxLength: 20, sectionId: self.section, textUpdated: { value in
                arguments.setCode(value)
            }, action: {
                arguments.tap(UsageRowID.pair)
            })
        case let .action(title, isDestructive, isEnabled):
            return ItemListActionItem(presentationData: presentationData, systemStyle: .glass, title: title, kind: isDestructive ? .destructive : (isEnabled ? .generic : .disabled), alignment: .natural, sectionId: self.section, style: .blocks, action: {
                arguments.tap(id)
            })
        }
    }
}

private enum UsageRowID {
    static let pair = "pair"
    static let refresh = "refresh"
    static let unpair = "unpair"
}

private struct UsageState: Equatable {
    var isPaired: Bool
    var code = ""
    var isPairing = false
    var report: PGUsageReport?
    var error: PGUsageAdminError?
}

private final class UsageAdminModel {
    let state: ValuePromise<UsageState>
    private var value: UsageState
    private let disposable = MetaDisposable()
    private var timer: SwiftSignalKit.Timer?

    init() {
        self.value = UsageState(isPaired: PGUsageAdmin.token() != nil)
        self.state = ValuePromise(self.value, ignoreRepeated: true)
    }

    deinit {
        self.disposable.dispose()
        self.timer?.invalidate()
    }

    private func update(_ change: (inout UsageState) -> Void) {
        change(&self.value)
        self.state.set(self.value)
    }

    func setIsVisible(_ isVisible: Bool) {
        self.timer?.invalidate()
        self.timer = nil
        guard isVisible else {
            return
        }
        self.refresh()
        let timer = SwiftSignalKit.Timer(timeout: refreshInterval, repeat: true, completion: { [weak self] in
            self?.refresh()
        }, queue: .mainQueue())
        self.timer = timer
        timer.start()
    }

    func setCode(_ code: String) {
        self.update { $0.code = code }
    }

    func refresh() {
        guard self.value.isPaired else {
            return
        }
        self.disposable.set((PGUsageAdmin.report() |> deliverOnMainQueue).start(next: { [weak self] report in
            self?.update { state in
                state.report = report
                state.error = nil
            }
        }, error: { [weak self] error in
            if error == .notPaired {
                let _ = PGUsageAdmin.setToken(nil)
            }
            self?.update { state in
                state.error = error
                if error == .notPaired {
                    state.isPaired = false
                    state.report = nil
                }
            }
        }))
    }

    func pair() {
        guard !self.value.isPairing, !self.value.code.isEmpty else {
            return
        }
        self.update { state in
            state.isPairing = true
            state.error = nil
        }
        self.disposable.set((PGUsageAdmin.pair(code: self.value.code) |> deliverOnMainQueue).start(error: { [weak self] error in
            self?.update { state in
                state.isPairing = false
                state.error = error
            }
        }, completed: { [weak self] in
            self?.update { $0 = UsageState(isPaired: true) }
            self?.refresh()
        }))
    }

    func unpair() {
        self.disposable.set(nil)
        let _ = PGUsageAdmin.setToken(nil)
        self.update { $0 = UsageState(isPaired: false) }
    }
}

func pgMakeUsageAdminScreen(context: AccountContext) -> ViewController {
    let model = UsageAdminModel()
    weak var currentController: ItemListController?

    let arguments = UsageArguments(setCode: { text in
        model.setCode(text)
    }, tap: { id in
        switch id {
        case UsageRowID.pair:
            currentController?.view.endEditing(true)
            model.pair()
        case UsageRowID.refresh:
            model.refresh()
        case UsageRowID.unpair:
            let strings = context.sharedContext.currentPresentationData.with({ $0 }).strings
            currentController?.present(textAlertController(context: context, title: PGStrings.Usage.Unpair.title, text: PGStrings.Usage.Unpair.text, actions: [
                TextAlertAction(type: .genericAction, title: strings.Common_Cancel, action: {}),
                TextAlertAction(type: .destructiveAction, title: PGStrings.Usage.Unpair.action, action: {
                    model.unpair()
                })
            ]), in: .window(.root))
        default:
            break
        }
    })

    let signal = combineLatest(queue: .mainQueue(), context.sharedContext.presentationData, model.state.get())
    |> map { presentationData, state -> (ItemListControllerState, (ItemListNodeState, UsageArguments)) in
        var entries: [UsageEntry] = []
        for (section, rows) in makeSections(state).enumerated() {
            for row in rows {
                entries.append(UsageEntry(row: row, section: ItemListSectionId(section), index: entries.count))
            }
        }
        let listPresentationData = ItemListPresentationData(presentationData)
        let controllerState = ItemListControllerState(presentationData: listPresentationData, title: .text(PGStrings.Usage.Menu.admin), leftNavigationButton: nil, rightNavigationButton: nil, backNavigationButton: ItemListBackButton(title: presentationData.strings.Common_Back), animateChanges: false)
        let listState = ItemListNodeState(presentationData: listPresentationData, entries: entries, style: .blocks, animateChanges: false)
        return (controllerState, (listState, arguments))
    }
    let controller = ItemListController(context: context, state: signal)
    controller.didAppear = { _ in
        model.setIsVisible(true)
    }
    controller.didDisappear = { _ in
        model.setIsVisible(false)
    }
    currentController = controller
    return controller
}

// MARK: - Rows

private func message(_ error: PGUsageAdminError) -> String {
    switch error {
    case .offline:
        return PGStrings.Usage.Problem.offline
    case .wrongCode:
        return PGStrings.Usage.Problem.wrongCode
    case .tooOften:
        return PGStrings.Usage.Problem.tooOften
    case .notPaired:
        return PGStrings.Usage.Problem.notPaired
    }
}

private func makeSections(_ state: UsageState) -> [[UsageRow]] {
    guard state.isPaired else {
        var rows = [
            UsageRow(id: "pair.header", kind: .header(PGStrings.Usage.Pair.header)),
            UsageRow(id: "pair.code", kind: .code(state.code)),
            UsageRow(id: UsageRowID.pair, kind: .action(title: state.isPairing ? PGStrings.Usage.Pair.waiting : PGStrings.Usage.Pair.action, isDestructive: false, isEnabled: !state.isPairing && !state.code.isEmpty)),
            UsageRow(id: "pair.footer", kind: .footer(PGStrings.Usage.Pair.footer))
        ]
        if let error = state.error {
            rows.append(UsageRow(id: "pair.error", kind: .footer(message(error))))
        }
        return [rows]
    }

    var sections: [[UsageRow]] = []
    let format = UsageFormat()
    let report = state.report
    sections.append([
        UsageRow(id: "online", kind: .online(value: report.map { UsageFormat.number($0.online) } ?? "—", title: PGStrings.Usage.Online.title)),
        UsageRow(id: "online.footer", kind: .footer(state.error.map(message) ?? report.map { PGStrings.Usage.Online.updated(time: format.time($0.time)) } ?? PGStrings.Usage.Online.loading))
    ])
    if let report {
        var people = [
            UsageRow(id: "people.header", kind: .header(PGStrings.Usage.People.header)),
            UsageRow(id: "people.today", kind: .value(title: PGStrings.Usage.People.today, label: format.count(report.today, new: report.newToday))),
            UsageRow(id: "people.week", kind: .value(title: PGStrings.Usage.People.week, label: format.count(report.week, new: report.newWeek))),
            UsageRow(id: "people.month", kind: .value(title: PGStrings.Usage.People.month, label: UsageFormat.number(report.month))),
            UsageRow(id: "people.total", kind: .value(title: PGStrings.Usage.People.total, label: UsageFormat.number(report.total)))
        ]
        if let badges = report.badges {
            people.append(UsageRow(id: "people.badges", kind: .value(title: PGStrings.Usage.People.badges, label: UsageFormat.number(badges))))
        }
        people += [
            UsageRow(id: "people.peak", kind: .value(title: PGStrings.Usage.People.peak, label: "\(UsageFormat.number(report.peak.count)) · \(format.day(report.peak.date))")),
            UsageRow(id: "people.footer", kind: .footer(PGStrings.Usage.People.footer))
        ]
        sections.append(people)
        sections.append([
            UsageRow(id: "days.header", kind: .header(PGStrings.Usage.Chart.days)),
            UsageRow(id: "days", kind: .chart(report.days.map { PGUsageBar(title: format.day($0.date), value: $0.active) }))
        ])
        sections.append([
            UsageRow(id: "hours.header", kind: .header(PGStrings.Usage.Chart.hours)),
            UsageRow(id: "hours", kind: .chart(report.hours.map { PGUsageBar(title: format.time($0.time), value: $0.peak) }))
        ])
        for (id, title, groups, name) in [
            ("builds", PGStrings.Usage.Groups.builds, report.builds, format.build),
            ("systems", PGStrings.Usage.Groups.systems, report.systems, format.system),
            ("devices", PGStrings.Usage.Groups.devices, report.devices, format.device),
            ("languages", PGStrings.Usage.Groups.languages, report.languages, format.language)
        ] as [(String, String, [PGUsageReport.Group], (PGUsageReport.Group) -> String)] where !groups.isEmpty {
            sections.append([UsageRow(id: "\(id).header", kind: .header(title))] + groups.prefix(longestGroup).map { group in
                return UsageRow(id: "\(id).\(group.platform).\(group.name)", kind: .value(title: name(group), label: UsageFormat.number(group.count)))
            })
        }
        sections.append([
            UsageRow(id: "server.header", kind: .header(PGStrings.Usage.Server.header)),
            UsageRow(id: "server.uptime", kind: .value(title: PGStrings.Usage.Server.uptime, label: format.duration(report.server.uptime))),
            UsageRow(id: "server.size", kind: .value(title: PGStrings.Usage.Server.size, label: ByteCountFormatter.string(fromByteCount: report.server.bytes, countStyle: .file)))
        ])
    }
    sections.append([
        UsageRow(id: UsageRowID.refresh, kind: .action(title: PGStrings.Usage.Online.refresh, isDestructive: false, isEnabled: true)),
        UsageRow(id: UsageRowID.unpair, kind: .action(title: PGStrings.Usage.Unpair.action, isDestructive: true, isEnabled: true))
    ])
    return sections
}

private struct UsageFormat {
    private let locale = Locale(identifier: PGLocalization.shared.languageCode)
    private let source: DateFormatter
    private let days: DateFormatter
    private let times: DateFormatter

    init() {
        self.source = DateFormatter()
        self.source.locale = Locale(identifier: "en_US_POSIX")
        self.source.dateFormat = "yyyy-MM-dd"
        self.days = DateFormatter()
        self.days.locale = self.locale
        self.days.setLocalizedDateFormatFromTemplate("dMMM")
        self.times = DateFormatter()
        self.times.locale = self.locale
        self.times.dateFormat = "HH:mm"
    }

    static func number(_ value: Int) -> String {
        return NumberFormatter.localizedString(from: NSNumber(value: value), number: .decimal)
    }

    func count(_ value: Int, new: Int) -> String {
        let text = UsageFormat.number(value)
        return new == 0 ? text : "\(text) · " + PGStrings.Usage.People.new(count: new)
    }

    func day(_ text: String) -> String {
        return self.source.date(from: text).map(self.days.string) ?? text
    }

    func time(_ value: Double) -> String {
        return self.times.string(from: Date(timeIntervalSince1970: value))
    }

    func duration(_ value: Double) -> String {
        let formatter = DateComponentsFormatter()
        var calendar = Calendar.current
        calendar.locale = self.locale
        formatter.calendar = calendar
        formatter.allowedUnits = [.day, .hour, .minute]
        formatter.maximumUnitCount = 2
        formatter.unitsStyle = .short
        return formatter.string(from: value) ?? ""
    }

    private func platform(_ group: PGUsageReport.Group) -> String {
        return group.platform == "android" ? "Android" : "iOS"
    }

    func build(_ group: PGUsageReport.Group) -> String {
        return "\(self.platform(group)) · \(group.name)"
    }

    func system(_ group: PGUsageReport.Group) -> String {
        return "\(self.platform(group)) \(group.name)"
    }

    func device(_ group: PGUsageReport.Group) -> String {
        return DeviceModel.allCases.first(where: { $0.modelId.contains(group.name) })?.modelName ?? group.name
    }

    func language(_ group: PGUsageReport.Group) -> String {
        guard let name = self.locale.localizedString(forLanguageCode: group.name) else {
            return group.name
        }
        return name.prefix(1).uppercased() + name.dropFirst()
    }
}
