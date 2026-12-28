import Foundation
import UIKit
import Display
import AppBundle
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import LocalizedPeerData
import ContextUI
import ItemListUI
import PGCore
import PGHooks
import PGSettingsUI

// Screens of the export: what to include (the choice is remembered), the progress with "Cancel",
// the result ("Save to Files", "Share ZIP", "Done" — the temporary tree is deleted
// after it was saved), and the list of exports left unfinished. Entry points: «…» of a profile and
// Messages › Chat export.

enum PGChatExportMenu {
    static let infoSection = PGMenuSectionID("messages.export.info")

    static func register() {
        PGMenuRegistry.register(PGMenuRow(
            id: "chatExport.chat",
            section: .main(of: .messagesExport),
            order: 100,
            title: { PGStrings.ChatExport.Menu.chat },
            subtitle: { PGStrings.ChatExport.Menu.chatInfo },
            icon: .bundle("Chat/Context Menu/Message"),
            kind: .action({ context in
                pgChatExportPickChat(context: context.context, push: { controller in
                    context.push(controller)
                })
            }),
            searchKeywords: { [PGStrings.ChatExport.Menu.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "chatExport.account",
            section: .main(of: .messagesExport),
            order: 200,
            title: { PGStrings.ChatExport.Menu.account },
            subtitle: { PGStrings.ChatExport.Menu.accountInfo },
            icon: .bundle("Chat/Context Menu/Archive"),
            kind: .action({ context in
                context.push(pgMakeChatExportSetupScreen(context: context.context, mode: .account, title: PGStrings.ChatExport.Setup.accountTitle))
            }),
            searchKeywords: { [PGStrings.ChatExport.Menu.keywords] }
        ))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGChatExportMenu.infoSection,
            screen: .tab(.messagesExport),
            order: 300,
            footer: { _ in PGStrings.ChatExport.Menu.footer }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "chatExport.jobs",
            section: PGChatExportMenu.infoSection,
            order: 100,
            title: { PGStrings.ChatExport.Menu.jobs },
            subtitle: { PGStrings.ChatExport.Menu.jobsInfo },
            icon: .bundle("Chat/Context Menu/Download"),
            kind: .action({ context in
                if PGChatExportManager.shared.current != nil {
                    // The screen of the current export offers «Save to Files» and «Share ZIP» once it
                    // is done: the same check as before an export starts.
                    PGChatExportAuth.authenticate(reason: PGStrings.ChatExport.Jobs.authReason, completion: { success in
                        if success {
                            context.push(pgMakeChatExportProgressScreen(context: context.context))
                        }
                    })
                } else {
                    context.push(pgMakeChatExportJobsScreen(context: context.context))
                }
            }),
            searchKeywords: { [PGStrings.ChatExport.Menu.keywords] }
        ))

        PGPeerInfoHooks.menuItems.register({ peerInfo in
            if peerInfo.isSettings {
                return []
            }
            let context = peerInfo.context
            let peer = peerInfo.chatPeer ?? peerInfo.peer
            weak let controller = peerInfo.controller
            return [.action(ContextMenuActionItem(text: PGStrings.ChatExport.Menu.profileItem, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Download"), color: theme.contextMenu.primaryColor)
            }, action: { contextController, _ in
                contextController?.dismiss(completion: nil)
                let presentationData = context.sharedContext.currentPresentationData.with { $0 }
                let title = peer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder)
                controller?.push(pgMakeChatExportSetupScreen(context: context, mode: .chat(peer.id.pgKey), title: title))
            }))]
        })
    }
}

private func pgChatExportPickChat(context: AccountContext, push: @escaping (ViewController) -> Void) {
    let picker = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.doNotSearchMessages], hasContactSelector: false, title: PGStrings.ChatExport.Menu.chat))
    picker.peerSelected = { [weak picker] peer, _ in
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let title = peer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder)
        let setup = pgMakeChatExportSetupScreen(context: context, mode: .chat(peer.id.pgKey), title: title)
        if let navigationController = picker?.navigationController as? NavigationController {
            navigationController.replaceTopController(setup, animated: true)
        } else {
            push(setup)
        }
    }
    push(picker)
}

private func pgChatExportSizeLabel(_ value: String) -> String {
    if value == "0" {
        return PGStrings.ChatExport.Setup.sizeUnlimited
    }
    return PGStrings.ChatExport.Setup.sizeMegabytes(size: value)
}

private func pgChatExportErrorText(_ code: String?) -> String {
    switch code {
    case "noSpace":
        return PGStrings.ChatExport.Progress.errorNoSpace
    case "chatNotFound":
        return PGStrings.ChatExport.Progress.errorChatNotFound
    default:
        return PGStrings.ChatExport.Progress.errorWrite
    }
}

// MARK: - Setup

func pgMakeChatExportSetupScreen(context: AccountContext, mode: PGChatExportMode, title: String) -> ViewController {
    weak var controllerRef: ItemListController?

    let model = combineLatest(queue: .mainQueue(), PGSettingsStore.shared.revision, PGLocalization.shared.languageCodeSignal)
    |> map { _, _ -> PGPEScreenModel in
        var model = PGPEScreenModel(title: PGStrings.ChatExport.Setup.title)
        let options = PGChatExportSettings.currentOptions()

        model.sections.append([
            PGPERow(id: "target", kind: .header(PGStrings.ChatExport.Setup.target)),
            PGPERow(id: "targetName", kind: .info(title))
        ])

        let toggles: [(String, String, PGSetting<Bool>)] = [
            ("photos", PGStrings.ChatExport.Setup.photos, PGChatExportSettings.photos),
            ("videos", PGStrings.ChatExport.Setup.videos, PGChatExportSettings.videos),
            ("voice", PGStrings.ChatExport.Setup.voiceMessages, PGChatExportSettings.voiceMessages),
            ("round", PGStrings.ChatExport.Setup.videoMessages, PGChatExportSettings.videoMessages),
            ("stickers", PGStrings.ChatExport.Setup.stickers, PGChatExportSettings.stickers),
            ("gifs", PGStrings.ChatExport.Setup.gifs, PGChatExportSettings.gifs),
            ("files", PGStrings.ChatExport.Setup.files, PGChatExportSettings.files)
        ]
        var mediaRows: [PGPERow] = [PGPERow(id: "mediaHeader", kind: .header(PGStrings.ChatExport.Setup.mediaHeader))]
        for (id, label, setting) in toggles {
            mediaRows.append(PGPERow(id: id, kind: .check(title: label, subtitle: nil, checked: setting.value)))
            model.tap[id] = {
                setting.set(!setting.value)
            }
        }
        if options.includesMedia {
            mediaRows.append(PGPERow(id: "size", kind: .disclosure(title: PGStrings.ChatExport.Setup.sizeLimit, label: pgChatExportSizeLabel(PGChatExportSettings.sizeLimit.value), icon: nil, enabled: true)))
            model.tap["size"] = {
                pgPEPresentActionSheet(context: context, from: controllerRef, buttons: PGChatExportSettings.sizeLimitValues.map { value in
                    return (title: pgChatExportSizeLabel(value), isDestructive: false, action: {
                        PGChatExportSettings.sizeLimit.set(value)
                    })
                })
            }
        }
        mediaRows.append(PGPERow(id: "mediaFooter", kind: .footer(PGStrings.ChatExport.Setup.mediaFooter)))
        model.sections.append(mediaRows)

        let format = PGChatExportSettings.format.value
        model.sections.append([
            PGPERow(id: "formatHeader", kind: .header(PGStrings.ChatExport.Setup.formatHeader)),
            PGPERow(id: "formatHTML", kind: .check(title: PGStrings.ChatExport.Setup.formatHtml, subtitle: nil, checked: format == "html")),
            PGPERow(id: "formatJSON", kind: .check(title: PGStrings.ChatExport.Setup.formatJson, subtitle: nil, checked: format == "json")),
            PGPERow(id: "formatBoth", kind: .check(title: PGStrings.ChatExport.Setup.formatBoth, subtitle: nil, checked: format != "html" && format != "json"))
        ])
        model.tap["formatHTML"] = {
            PGChatExportSettings.format.set("html")
        }
        model.tap["formatJSON"] = {
            PGChatExportSettings.format.set("json")
        }
        model.tap["formatBoth"] = {
            PGChatExportSettings.format.set("both")
        }

        var startFooter = PGStrings.ChatExport.Setup.startFooter
        if case .account = mode {
            startFooter = PGStrings.ChatExport.Setup.accountFooter
        }
        if let free = PGChatExportJob.freeSpace() {
            startFooter += "\n" + PGStrings.ChatExport.Setup.freeSpace(size: PGChatExportFormat.fileSize(free))
        }
        model.sections.append([
            PGPERow(id: "start", kind: .action(title: PGStrings.ChatExport.Setup.start, destructive: false, enabled: true)),
            PGPERow(id: "startFooter", kind: .footer(startFooter))
        ])
        model.tap["start"] = {
            guard let controller = controllerRef else {
                return
            }
            if PGChatExportManager.shared.isBusy {
                pgPEPresentToast(context: context, from: controller, text: PGStrings.ChatExport.Setup.alreadyRunning)
                return
            }
            if let free = PGChatExportJob.freeSpace(), free < PGChatExportJob.minimumFreeSpace {
                pgPEPresentToast(context: context, from: controller, text: PGStrings.ChatExport.Progress.errorNoSpace)
                return
            }
            PGChatExportAuth.authenticate(reason: PGStrings.ChatExport.Setup.authReason, completion: { success in
                guard success, let controller = controllerRef else {
                    return
                }
                if PGChatExportManager.shared.start(context: context, mode: mode, title: title) {
                    if let navigationController = controller.navigationController as? NavigationController {
                        navigationController.replaceTopController(pgMakeChatExportProgressScreen(context: context), animated: true)
                    }
                } else {
                    pgPEPresentToast(context: context, from: controller, text: PGStrings.ChatExport.Setup.alreadyRunning)
                }
            })
        }
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller
    return controller
}

// MARK: - Progress and result

private final class PGChatExportPickerDelegate: NSObject, UIDocumentPickerDelegate {
    let completed: () -> Void

    init(completed: @escaping () -> Void) {
        self.completed = completed
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        self.completed()
    }
}

/// Keeps the document picker's delegate alive as long as the screen.
private final class PGChatExportDelegateHolder {
    var delegate: PGChatExportPickerDelegate?
}

private func pgPEPresentNative(_ controller: UIViewController, from presenter: ViewController?) {
    guard var top = presenter?.view.window?.rootViewController else {
        return
    }
    while let presented = top.presentedViewController {
        top = presented
    }
    if let popover = controller.popoverPresentationController {
        popover.sourceView = top.view
        popover.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.midY, width: 0.0, height: 0.0)
        popover.permittedArrowDirections = []
    }
    top.present(controller, animated: true)
}

func pgMakeChatExportProgressScreen(context: AccountContext) -> ViewController {
    weak var controllerRef: ItemListController?
    let pickerDelegate = PGChatExportDelegateHolder()
    let archiving = ValuePromise<Float?>(nil, ignoreRepeated: true)
    let archiveDisposable = MetaDisposable()

    let model = combineLatest(queue: .mainQueue(), PGChatExportManager.shared.progress, archiving.get(), PGLocalization.shared.languageCodeSignal)
    |> map { progress, archiveProgress, _ -> PGPEScreenModel in
        var model = PGPEScreenModel(title: PGStrings.ChatExport.Progress.title)
        guard let progress = progress, let job = PGChatExportManager.shared.current else {
            model.sections.append([PGPERow(id: "none", kind: .info(PGStrings.ChatExport.Progress.none))])
            return model
        }
        let jobId = progress.jobId

        var status: String
        switch progress.stage {
        case .planning:
            status = PGStrings.ChatExport.Progress.planning
        case .sections:
            status = PGStrings.ChatExport.Progress.sections
        case .chats:
            status = PGStrings.ChatExport.Progress.chat(index: "\(min(progress.chatIndex + 1, progress.chatCount))", count: progress.chatCount, name: progress.chatName ?? "")
        case .finished:
            status = PGStrings.ChatExport.Progress.finished
        case .failed:
            status = PGStrings.ChatExport.Progress.failed(reason: pgChatExportErrorText(progress.errorCode))
        }
        let stats = PGStrings.ChatExport.Progress.stats(messages: "\(progress.messages)", files: "\(progress.files)", size: PGChatExportFormat.fileSize(progress.bytes))
        model.sections.append([
            PGPERow(id: "header", kind: .header(progress.title)),
            PGPERow(id: "status", kind: .info(status + "\n" + stats))
        ])

        switch progress.stage {
        case .finished:
            var rows: [PGPERow] = [
                PGPERow(id: "saveFiles", kind: .action(title: PGStrings.ChatExport.Progress.saveToFiles, destructive: false, enabled: archiveProgress == nil)),
                PGPERow(id: "shareZip", kind: .action(title: archiveProgress.map { PGStrings.ChatExport.Progress.archiving(percent: "\(Int($0 * 100.0))") } ?? PGStrings.ChatExport.Progress.shareZip, destructive: false, enabled: archiveProgress == nil)),
                PGPERow(id: "done", kind: .action(title: PGStrings.ChatExport.Progress.done, destructive: true, enabled: true))
            ]
            rows.append(PGPERow(id: "doneFooter", kind: .footer(PGStrings.ChatExport.Progress.doneFooter)))
            model.sections.append(rows)
            let finish = {
                archiveDisposable.set(nil)
                PGChatExportManager.shared.discard(jobId: jobId)
                controllerRef?.dismiss()
            }
            model.tap["saveFiles"] = {
                let picker = UIDocumentPickerViewController(forExporting: [job.resultURL], asCopy: true)
                let delegate = PGChatExportPickerDelegate(completed: finish)
                pickerDelegate.delegate = delegate
                picker.delegate = delegate
                pgPEPresentNative(picker, from: controllerRef)
            }
            model.tap["shareZip"] = {
                archiving.set(0.0)
                archiveDisposable.set((PGChatExportManager.shared.archive(folder: job.resultURL)
                |> deliverOnMainQueue).start(next: { value, url in
                    archiving.set(url == nil && value < 1.0 ? value : nil)
                    if let url = url {
                        let activity = UIActivityViewController(activityItems: [url], applicationActivities: nil)
                        activity.completionWithItemsHandler = { _, completed, _, _ in
                            if completed {
                                finish()
                            }
                        }
                        pgPEPresentNative(activity, from: controllerRef)
                    } else if value >= 1.0, let controller = controllerRef {
                        pgPEPresentToast(context: context, from: controller, text: PGStrings.ChatExport.Progress.zipFailed)
                    }
                }))
            }
            model.tap["done"] = finish
        case .failed:
            model.sections.append([
                PGPERow(id: "retry", kind: .action(title: PGStrings.ChatExport.Progress.retry, destructive: false, enabled: true)),
                PGPERow(id: "delete", kind: .action(title: PGStrings.ChatExport.Progress.delete, destructive: true, enabled: true))
            ])
            model.tap["retry"] = {
                if let free = PGChatExportJob.freeSpace(), free < PGChatExportJob.minimumFreeSpace, let controller = controllerRef {
                    pgPEPresentToast(context: context, from: controller, text: PGStrings.ChatExport.Progress.errorNoSpace)
                    return
                }
                PGChatExportManager.shared.retry()
            }
            model.tap["delete"] = {
                PGChatExportManager.shared.discard(jobId: jobId)
                controllerRef?.dismiss()
            }
        case .planning, .sections, .chats:
            model.sections.append([
                PGPERow(id: "cancel", kind: .action(title: PGStrings.ChatExport.Progress.cancel, destructive: true, enabled: true)),
                PGPERow(id: "cancelFooter", kind: .footer(PGStrings.ChatExport.Progress.runningFooter))
            ])
            model.tap["cancel"] = {
                pgPEConfirmDestructive(context: context, from: controllerRef, title: PGStrings.ChatExport.Progress.cancelTitle, text: PGStrings.ChatExport.Progress.cancelText, confirm: PGStrings.ChatExport.Progress.cancel, action: {
                    PGChatExportManager.shared.cancel()
                    controllerRef?.dismiss()
                })
            }
        }
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller

    // The screen does not lock while it shows a running export.
    let idleDisposable = MetaDisposable()
    controller.didAppear = { _ in
        idleDisposable.set((PGChatExportManager.shared.progress
        |> deliverOnMainQueue).start(next: { progress in
            UIApplication.shared.isIdleTimerDisabled = progress?.isRunning == true
        }))
    }
    controller.didDisappear = { _ in
        idleDisposable.set(nil)
        UIApplication.shared.isIdleTimerDisabled = false
    }
    return controller
}

// MARK: - Unfinished exports

func pgMakeChatExportJobsScreen(context: AccountContext) -> ViewController {
    weak var controllerRef: ItemListController?
    let format = PGChatExportFormat(languageCode: PGLocalization.shared.languageCode)

    let model = combineLatest(queue: .mainQueue(), PGChatExportManager.shared.storedJobs(accountId: context.account.id.int64), PGLocalization.shared.languageCodeSignal)
    |> map { journals, _ -> PGPEScreenModel in
        var model = PGPEScreenModel(title: PGStrings.ChatExport.Jobs.title)
        var rows: [PGPERow] = [PGPERow(id: "header", kind: .header(PGStrings.ChatExport.Jobs.header))]
        if journals.isEmpty {
            rows.append(PGPERow(id: "empty", kind: .info(PGStrings.ChatExport.Jobs.empty)))
        }
        for journal in journals {
            let id = "job" + journal.id
            let state: String
            switch journal.stage {
            case .finished:
                state = PGStrings.ChatExport.Jobs.finished
            case .failed:
                state = pgChatExportErrorText(journal.errorCode)
            case .planning, .sections, .chats:
                state = PGStrings.ChatExport.Jobs.paused(index: "\(journal.chatIndex)", count: journal.chats.count)
            }
            rows.append(PGPERow(id: id, kind: .disclosure(title: journal.title, label: format.full(journal.createdAt) + " · " + state, icon: nil, enabled: true)))
            model.tap[id] = {
                var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
                if journal.stage != .finished {
                    buttons.append((title: PGStrings.ChatExport.Jobs.resume, isDestructive: false, action: {
                        PGChatExportAuth.authenticate(reason: PGStrings.ChatExport.Setup.authReason, completion: { success in
                            guard success, let controller = controllerRef else {
                                return
                            }
                            if PGChatExportManager.shared.resume(context: context, journal: journal) {
                                controller.push(pgMakeChatExportProgressScreen(context: context))
                            } else {
                                pgPEPresentToast(context: context, from: controller, text: PGStrings.ChatExport.Setup.alreadyRunning)
                            }
                        })
                    }))
                } else {
                    buttons.append((title: PGStrings.ChatExport.Jobs.open, isDestructive: false, action: {
                        // A finished export can be saved or shared from its screen: Face ID first, as
                        // before it was made.
                        PGChatExportAuth.authenticate(reason: PGStrings.ChatExport.Jobs.authReason, completion: { success in
                            guard success, let controller = controllerRef else {
                                return
                            }
                            if PGChatExportManager.shared.resume(context: context, journal: journal) {
                                controller.push(pgMakeChatExportProgressScreen(context: context))
                            }
                        })
                    }))
                }
                buttons.append((title: PGStrings.ChatExport.Jobs.delete, isDestructive: true, action: {
                    PGChatExportManager.shared.discard(jobId: journal.id)
                }))
                pgPEPresentActionSheet(context: context, from: controllerRef, title: journal.title, buttons: buttons)
            }
        }
        rows.append(PGPERow(id: "footer", kind: .footer(PGStrings.ChatExport.Jobs.footer)))
        model.sections.append(rows)
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller
    return controller
}
