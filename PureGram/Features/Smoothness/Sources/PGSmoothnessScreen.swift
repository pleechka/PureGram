import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import PresentationDataUtils
import PGCore

// The screen «Замер плавности»: the switch, what the recordings show, the report to share.

private struct SmoothnessRow: Equatable {
    enum Kind: Equatable {
        case header(String)
        case footer(String)
        case toggle(title: String, value: Bool)
        case value(title: String, label: String)
        case action(title: String, isDestructive: Bool)
    }

    let id: String
    let kind: Kind
}

private final class SmoothnessArguments {
    let toggle: (String, Bool) -> Void
    let tap: (String) -> Void

    init(toggle: @escaping (String, Bool) -> Void, tap: @escaping (String) -> Void) {
        self.toggle = toggle
        self.tap = tap
    }
}

private struct SmoothnessEntry: ItemListNodeEntry {
    let row: SmoothnessRow
    let sectionIndex: Int
    let index: Int

    var section: ItemListSectionId {
        return ItemListSectionId(self.sectionIndex)
    }

    var stableId: String {
        return self.row.id
    }

    static func <(lhs: SmoothnessEntry, rhs: SmoothnessEntry) -> Bool {
        return lhs.index < rhs.index
    }

    func item(presentationData: ItemListPresentationData, arguments: Any) -> ListViewItem {
        let arguments = arguments as! SmoothnessArguments
        let id = self.row.id
        switch self.row.kind {
        case let .header(text):
            return ItemListSectionHeaderItem(presentationData: presentationData, text: text.uppercased(), sectionId: self.section)
        case let .footer(text):
            return ItemListTextItem(presentationData: presentationData, text: .plain(text), sectionId: self.section)
        case let .toggle(title, value):
            return ItemListSwitchItem(presentationData: presentationData, systemStyle: .glass, title: title, value: value, sectionId: self.section, style: .blocks, updated: { value in
                arguments.toggle(id, value)
            })
        case let .value(title, label):
            return ItemListDisclosureItem(presentationData: presentationData, systemStyle: .glass, title: title, label: label, sectionId: self.section, style: .blocks, disclosureStyle: .none, action: nil)
        case let .action(title, isDestructive):
            return ItemListActionItem(presentationData: presentationData, systemStyle: .glass, title: title, kind: isDestructive ? .destructive : .generic, alignment: .natural, sectionId: self.section, style: .blocks, action: {
                arguments.tap(id)
            })
        }
    }
}

private enum SmoothnessRowID {
    static let enable = "enable"
    static let counter = "counter"
    static let share = "share"
    static let clear = "clear"
}

func pgMakeSmoothnessScreen(context: AccountContext) -> ViewController {
    let recorder = PGSmoothnessRecorder.shared
    weak var currentController: ItemListController?

    let alert: (String?, String, [TextAlertAction]) -> Void = { title, text, actions in
        currentController?.present(textAlertController(context: context, title: title, text: text, actions: actions), in: .window(.root))
    }
    let arguments = SmoothnessArguments(toggle: { id, value in
        switch id {
        case SmoothnessRowID.enable:
            recorder.setEnabled(value)
        case SmoothnessRowID.counter:
            recorder.setShowsCounter(value)
        default:
            break
        }
    }, tap: { id in
        let strings = context.sharedContext.currentPresentationData.with({ $0 }).strings
        switch id {
        case SmoothnessRowID.share:
            let failed: () -> Void = {
                alert(nil, PGStrings.Smoothness.Report.failed, [TextAlertAction(type: .defaultAction, title: strings.Common_OK, action: {})])
            }
            let actionSheet = ActionSheetController(presentationData: context.sharedContext.currentPresentationData.with({ $0 }))
            actionSheet.setItemGroups([
                ActionSheetItemGroup(items: [
                    ActionSheetButtonItem(title: PGStrings.Smoothness.Report.toChat, color: .accent, action: { [weak actionSheet] in
                        actionSheet?.dismissAnimated()
                        makeReport(completion: { url in
                            guard let url, let controller = pgReportShareScreen(context: context, report: url, mimeType: "application/json") else {
                                failed()
                                return
                            }
                            currentController?.present(controller, in: .window(.root))
                        })
                    }),
                    ActionSheetButtonItem(title: PGStrings.Smoothness.Report.toOtherApp, color: .accent, action: { [weak actionSheet] in
                        actionSheet?.dismissAnimated()
                        makeReport(completion: { url in
                            guard let url else {
                                failed()
                                return
                            }
                            presentSystemShare(controller: currentController, report: url)
                        })
                    })
                ]),
                ActionSheetItemGroup(items: [
                    ActionSheetButtonItem(title: strings.Common_Cancel, color: .accent, font: .bold, action: { [weak actionSheet] in
                        actionSheet?.dismissAnimated()
                    })
                ])
            ])
            currentController?.present(actionSheet, in: .window(.root))
        case SmoothnessRowID.clear:
            alert(PGStrings.Smoothness.Report.clear, PGStrings.Smoothness.Report.clearText, [
                TextAlertAction(type: .genericAction, title: strings.Common_Cancel, action: {}),
                TextAlertAction(type: .destructiveAction, title: strings.Common_Delete, action: {
                    recorder.removeAll()
                })
            ])
        default:
            break
        }
    })

    // What is being recorded now is written first, so the numbers are those of this minute.
    let recordings: Signal<[PGSmoothnessRecording], NoError> = recorder.changes.get()
    |> mapToSignal { _ -> Signal<[PGSmoothnessRecording], NoError> in
        return Signal { subscriber in
            Queue.concurrentDefaultQueue().async {
                subscriber.putNext(PGSmoothnessStore.recordings())
                subscriber.putCompletion()
            }
            return EmptyDisposable
        }
    }
    recorder.write(completion: {
        recorder.notifyChange()
    })

    let signal = combineLatest(queue: .mainQueue(), context.sharedContext.presentationData, PGSmoothnessSettings.isEnabled.signal, PGSmoothnessSettings.showsCounter.signal, recordings)
    |> map { presentationData, isEnabled, showsCounter, recordings -> (ItemListControllerState, (ItemListNodeState, SmoothnessArguments)) in
        var entries: [SmoothnessEntry] = []
        for (sectionIndex, rows) in makeSections(isEnabled: isEnabled, showsCounter: showsCounter, recordings: recordings).enumerated() {
            for row in rows {
                entries.append(SmoothnessEntry(row: row, sectionIndex: sectionIndex, index: entries.count))
            }
        }
        let listPresentationData = ItemListPresentationData(presentationData)
        let controllerState = ItemListControllerState(presentationData: listPresentationData, title: .text(PGStrings.Smoothness.Menu.title), leftNavigationButton: nil, rightNavigationButton: nil, backNavigationButton: ItemListBackButton(title: presentationData.strings.Common_Back), animateChanges: false)
        let listState = ItemListNodeState(presentationData: listPresentationData, entries: entries, style: .blocks, animateChanges: false)
        return (controllerState, (listState, arguments))
    }
    let controller = ItemListController(context: context, state: signal)
    currentController = controller
    return controller
}

/// What is being recorded now is written first. Nil when there is nothing to report.
private func makeReport(completion: @escaping (URL?) -> Void) {
    PGSmoothnessRecorder.shared.write(completion: {
        Queue.concurrentDefaultQueue().async {
            let url = PGSmoothnessStore.makeReport()
            Queue.mainQueue().async {
                completion(url)
            }
        }
    })
}

/// Telegram's own choice of recipients with the report as a file.
func pgReportShareScreen(context: AccountContext, report: URL, mimeType: String) -> ViewController? {
    guard let size = ((try? FileManager.default.attributesOfItem(atPath: report.path))?[.size] as? NSNumber)?.int64Value else {
        return nil
    }
    let id = Int64.random(in: Int64.min ... Int64.max)
    // The file stays where it is until it is sent; the next report replaces it.
    let resource = LocalFileReferenceMediaResource(localFilePath: report.path, randomId: id, isUniquelyReferencedTemporaryFile: false, size: size)
    let file = TelegramMediaFile(fileId: EngineMedia.Id(namespace: Namespaces.Media.LocalFile, id: id), partialReference: nil, resource: resource, previewRepresentations: [], videoThumbnails: [], immediateThumbnailData: nil, mimeType: mimeType, size: size, attributes: [.FileName(fileName: report.lastPathComponent)], alternativeRepresentations: [])
    return context.sharedContext.makeShareScreen(context: context, params: ShareControllerParams(subject: .media(.standalone(media: file), nil), externalShare: false))
}

private func presentSystemShare(controller: ViewController?, report: URL) {
    guard var presenter = controller?.view.window?.rootViewController else {
        return
    }
    while let presented = presenter.presentedViewController {
        presenter = presented
    }
    let activity = UIActivityViewController(activityItems: [report], applicationActivities: nil)
    activity.completionWithItemsHandler = { _, _, _, _ in
        try? FileManager.default.removeItem(at: report)
    }
    if let popover = activity.popoverPresentationController {
        popover.sourceView = presenter.view
        popover.sourceRect = CGRect(x: presenter.view.bounds.midX, y: presenter.view.bounds.midY, width: 0.0, height: 0.0)
        popover.permittedArrowDirections = []
    }
    presenter.present(activity, animated: true)
}

// MARK: - Rows

private func makeSections(isEnabled: Bool, showsCounter: Bool, recordings: [PGSmoothnessRecording]) -> [[SmoothnessRow]] {
    var sections: [[SmoothnessRow]] = []

    var controls = [SmoothnessRow(id: SmoothnessRowID.enable, kind: .toggle(title: PGStrings.Smoothness.Control.enable, value: isEnabled))]
    if isEnabled {
        controls.append(SmoothnessRow(id: SmoothnessRowID.counter, kind: .toggle(title: PGStrings.Smoothness.Control.counter, value: showsCounter)))
    }
    controls.append(SmoothnessRow(id: "enable.footer", kind: .footer(isEnabled ? PGStrings.Smoothness.Control.footerOn : PGStrings.Smoothness.Control.footerOff)))
    sections.append(controls)

    let total = PGSmoothness.total(recordings)
    if total.time < 1.0 {
        if !recordings.isEmpty || isEnabled {
            sections.append([SmoothnessRow(id: "empty", kind: .footer(PGStrings.Smoothness.Summary.empty))])
        }
        return sections
    }

    func value(_ id: String, _ title: String, _ label: String) -> SmoothnessRow {
        return SmoothnessRow(id: id, kind: .value(title: title, label: label))
    }

    var summary = [
        SmoothnessRow(id: "summary.header", kind: .header(PGStrings.Smoothness.Summary.header)),
        value("summary.ratio", PGStrings.Smoothness.Summary.ratio, milliseconds(PGSmoothness.ratio(total), fraction: 1)),
        value("summary.visible", PGStrings.Smoothness.Summary.visible, "\(total.visible)"),
        value("summary.lost", PGStrings.Smoothness.Summary.lost, percent(total.frames > 0 ? Double(total.lost) / Double(total.frames) : 0.0, fraction: 1)),
        value("summary.worst", PGStrings.Smoothness.Summary.worst, milliseconds(total.worst * 1000.0))
    ]
    if let maximumRate = recordings.last?.maximumRate, let atFullRate = total.rates[String(maximumRate)] {
        summary.append(value("summary.rate", PGStrings.Smoothness.Summary.fullRate(rate: "\(maximumRate)"), percent(atFullRate / total.time)))
    }
    if total.touches > 0 {
        summary.append(value("summary.touch", PGStrings.Smoothness.Summary.touch, milliseconds(total.touchDelay / Double(total.touches) * 1000.0)))
    }
    let launches = recordings.compactMap({ $0.launch?.toFrame })
    if !launches.isEmpty {
        let average = launches.reduce(0.0, +) / Double(launches.count)
        summary.append(value("summary.launch", PGStrings.Smoothness.Summary.launch, PGStrings.Smoothness.Unit.seconds(value: number(average / 1000.0, fraction: 1))))
    }
    summary.append(value("summary.waiting", PGStrings.Smoothness.Summary.waiting, percent(PGSmoothness.waitingShare(recordings))))
    summary.append(value("summary.time", PGStrings.Smoothness.Summary.time, duration(total.time)))
    summary.append(SmoothnessRow(id: "summary.footer", kind: .footer(PGStrings.Smoothness.Summary.footer)))
    sections.append(summary)

    let screens = PGSmoothness.screens(recordings).prefix(12)
    if !screens.isEmpty {
        var rows = [SmoothnessRow(id: "screens.header", kind: .header(PGStrings.Smoothness.Screens.header))]
        for stats in screens {
            rows.append(value("screens.\(stats.screen)", PGSmoothnessScreens.title(stats.screen), "\(milliseconds(PGSmoothness.ratio(stats), fraction: 1)) · \(stats.visible)"))
        }
        rows.append(SmoothnessRow(id: "screens.footer", kind: .footer(PGStrings.Smoothness.Screens.footer)))
        sections.append(rows)
    }

    let longest = PGSmoothness.longest(recordings, count: 10)
    if !longest.isEmpty {
        var rows = [SmoothnessRow(id: "longest.header", kind: .header(PGStrings.Smoothness.Longest.header))]
        for (index, hitch) in longest.enumerated() {
            rows.append(value("longest.\(index)", "\(PGSmoothnessScreens.title(hitch.screen)) · \(PGSmoothnessScreens.title(hitch.motion))", milliseconds(hitch.length)))
        }
        sections.append(rows)
    }

    let libraries = PGSmoothness.libraries(recordings).prefix(8)
    if !libraries.isEmpty {
        var rows = [SmoothnessRow(id: "libraries.header", kind: .header(PGStrings.Smoothness.Libraries.header))]
        for library in libraries {
            rows.append(value("libraries.\(library.name)", libraryTitle(library.name), percent(library.share)))
        }
        rows.append(SmoothnessRow(id: "libraries.footer", kind: .footer(PGStrings.Smoothness.Libraries.footer)))
        sections.append(rows)
    }

    sections.append([
        SmoothnessRow(id: SmoothnessRowID.share, kind: .action(title: PGStrings.Smoothness.Report.share, isDestructive: false)),
        SmoothnessRow(id: SmoothnessRowID.clear, kind: .action(title: PGStrings.Smoothness.Report.clear, isDestructive: true)),
        SmoothnessRow(id: "report.footer", kind: .footer(PGStrings.Smoothness.Report.footer))
    ])
    return sections
}

private func libraryTitle(_ name: String) -> String {
    switch name {
    case "TelegramUIFramework", "Telegram":
        return PGStrings.Smoothness.Libraries.interface
    case "TelegramCoreFramework":
        return PGStrings.Smoothness.Libraries.core
    default:
        return name
    }
}

private func number(_ value: Double, fraction: Int = 0) -> String {
    return String(format: "%.\(fraction)f", locale: Locale.current, value)
}

private func milliseconds(_ value: Double, fraction: Int = 0) -> String {
    return PGStrings.Smoothness.Unit.milliseconds(value: number(value, fraction: fraction))
}

private func percent(_ share: Double, fraction: Int = 0) -> String {
    return PGStrings.Smoothness.Unit.percent(value: number(share * 100.0, fraction: fraction))
}

private func duration(_ value: Double) -> String {
    let seconds = Int(value.rounded())
    if seconds < 60 {
        return PGStrings.Smoothness.Unit.seconds(value: "\(seconds)")
    }
    return PGStrings.Smoothness.Unit.minutes(minutes: "\(seconds / 60)", seconds: "\(seconds % 60)")
}
