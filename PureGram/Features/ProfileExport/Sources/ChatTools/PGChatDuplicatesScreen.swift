import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import ItemListUI
import TinyThumbnail
import PGCore
import PGFeaturesShared

private struct PGDuplicatesSnapshot {
    var state: PGHistoryWalk.State = .running
    var scanned = 0
    var groups: [PGDuplicateGroup] = []
    var skipped = Set<Int32>()
    var isDeleting = false
}

private final class PGChatDuplicatesModel {
    private final class Counter {
        var finder = PGDuplicateFinder()
        var publishedAt: Double = 0.0
    }

    let context: AccountContext
    let peer: EnginePeer
    private let counter = Counter()
    private var walk: PGHistoryWalk?
    private(set) var snapshot = PGDuplicatesSnapshot()
    private let promise = Promise<PGDuplicatesSnapshot>()
    private var icons: [Int32: PGPEImage] = [:]

    var signal: Signal<PGDuplicatesSnapshot, NoError> {
        return self.promise.get()
    }

    init(context: AccountContext, peer: EnginePeer) {
        self.context = context
        self.peer = peer
        self.promise.set(.single(self.snapshot))
        let counter = self.counter
        let publish: (PGHistoryWalk.State?) -> Void = { [weak self] state in
            let scanned = counter.finder.scanned
            let groups = counter.finder.duplicates
            Queue.mainQueue().async {
                self?.update { snapshot in
                    snapshot.scanned = scanned
                    snapshot.groups = groups
                    if let state {
                        snapshot.state = state
                    }
                }
            }
        }
        let walk = PGHistoryWalk(postbox: context.account.postbox, peerId: peer.id, tag: .photoOrVideo, received: { messages in
            for message in messages {
                if let item = PGChatDuplicatesModel.item(message, peer: peer) {
                    counter.finder.add(item)
                }
            }
            let now = CFAbsoluteTimeGetCurrent()
            if now - counter.publishedAt > 0.5 {
                counter.publishedAt = now
                publish(nil)
            }
            return true
        }, stateUpdated: { state in
            publish(state)
        })
        self.walk = walk
        walk.start()
    }

    private func update(_ f: (inout PGDuplicatesSnapshot) -> Void) {
        f(&self.snapshot)
        self.promise.set(.single(self.snapshot))
    }

    func toggle() {
        if self.snapshot.state == .running {
            self.walk?.pause()
        } else {
            self.walk?.start()
        }
    }

    func toggleGroup(_ group: PGDuplicateGroup) {
        self.update { snapshot in
            if snapshot.skipped.remove(group.original.messageId) == nil {
                snapshot.skipped.insert(group.original.messageId)
            }
        }
    }

    var selected: [PGDuplicateItem] {
        return self.snapshot.groups.filter { !self.snapshot.skipped.contains($0.original.messageId) }.flatMap { $0.removable }
    }

    func icon(_ item: PGDuplicateItem) -> PGPEImage? {
        if let icon = self.icons[item.messageId] {
            return icon
        }
        guard let preview = item.fingerprint.preview, let data = decodeTinyThumbnail(data: preview), let source = UIImage(data: data) else {
            return nil
        }
        let size = CGSize(width: 30.0, height: 30.0)
        let image = UIGraphicsImageRenderer(size: size).image { _ in
            let bounds = CGRect(origin: CGPoint(), size: size)
            UIBezierPath(roundedRect: bounds, cornerRadius: 6.0).addClip()
            let scale = max(size.width / max(1.0, source.size.width), size.height / max(1.0, source.size.height))
            let fitted = CGSize(width: source.size.width * scale, height: source.size.height * scale)
            source.draw(in: CGRect(x: (size.width - fitted.width) / 2.0, y: (size.height - fitted.height) / 2.0, width: fitted.width, height: fitted.height))
        }
        let icon = PGPEImage(image: image)
        self.icons[item.messageId] = icon
        return icon
    }

    func messageId(_ item: PGDuplicateItem) -> EngineMessage.Id {
        return EngineMessage.Id(peerId: self.peer.id, namespace: Namespaces.Message.Cloud, id: item.messageId)
    }

    func delete(_ items: [PGDuplicateItem], type: InteractiveMessagesDeletionType, completion: @escaping () -> Void) {
        self.update { $0.isDeleting = true }
        var signal: Signal<Void, NoError> = .complete()
        for start in stride(from: 0, to: items.count, by: 100) {
            let ids = items[start ..< min(items.count, start + 100)].map { self.messageId($0) }
            signal = signal |> then(self.context.engine.messages.deleteMessagesInteractively(messageIds: ids, type: type))
        }
        let counter = self.counter
        let queue = self.walk?.queue ?? Queue.concurrentDefaultQueue()
        let _ = (signal |> deliverOn(queue)).start(completed: { [weak self] in
            counter.finder.remove(Set(items.map { $0.messageId }))
            let groups = counter.finder.duplicates
            Queue.mainQueue().async {
                self?.update { snapshot in
                    snapshot.groups = groups
                    snapshot.isDeleting = false
                }
                completion()
            }
        })
    }

    private static func item(_ message: Message, peer: EnginePeer) -> PGDuplicateItem? {
        if message.id.namespace != Namespaces.Message.Cloud || message.containsSecretMedia {
            return nil
        }
        var canDelete = true
        if case let .channel(channel) = peer {
            canDelete = channel.hasPermission(.deleteAllMessages) || (!message.flags.contains(.Incoming) && channel.hasPermission(.sendSomething))
        }
        for media in message.media {
            if let image = media as? TelegramMediaImage, let id = image.id, let representation = largestImageRepresentation(image.representations) {
                return PGDuplicateItem(messageId: message.id.id, timestamp: message.timestamp, mediaId: id.id, fingerprint: PGDuplicateItem.Fingerprint(isVideo: false, width: Int(representation.dimensions.width), height: Int(representation.dimensions.height), bytes: representation.resource.size ?? 0, duration: 0, preview: image.immediateThumbnailData), canDelete: canDelete)
            }
            if let file = media as? TelegramMediaFile, let id = file.id, file.isVideo, !file.isInstantVideo, !file.isAnimated {
                return PGDuplicateItem(messageId: message.id.id, timestamp: message.timestamp, mediaId: id.id, fingerprint: PGDuplicateItem.Fingerprint(isVideo: true, width: Int(file.dimensions?.width ?? 0), height: Int(file.dimensions?.height ?? 0), bytes: file.size ?? file.resource.size ?? 0, duration: file.duration.flatMap { Int($0) } ?? 0, preview: file.immediateThumbnailData), canDelete: canDelete)
            }
        }
        return nil
    }
}

func pgMakeChatDuplicatesScreen(context: AccountContext, peer: EnginePeer) -> ViewController {
    weak var controllerRef: ItemListController?
    let duplicates = PGChatDuplicatesModel(context: context, peer: peer)
    let model = combineLatest(queue: .mainQueue(), duplicates.signal, PGLocalization.shared.languageCodeSignal)
    |> map { snapshot, languageCode -> PGPEScreenModel in
        let format = PGChatExportFormat(languageCode: languageCode)
        var model = PGPEScreenModel(title: PGStrings.ChatTools.Duplicates.title)

        var statusRows: [PGPERow] = []
        let footer: String
        switch snapshot.state {
        case .running:
            statusRows.append(PGPERow(id: "toggle", kind: .action(title: PGStrings.ChatTools.Progress.pause, destructive: false, enabled: true)))
            footer = PGStrings.ChatTools.Duplicates.scanning(count: snapshot.scanned)
        case .paused, .failed:
            statusRows.append(PGPERow(id: "toggle", kind: .action(title: PGStrings.ChatTools.Progress.resume, destructive: false, enabled: true)))
            footer = snapshot.state == .failed ? PGStrings.ChatTools.Progress.failed : PGStrings.ChatTools.Progress.paused
        case .finished:
            footer = snapshot.groups.isEmpty ? PGStrings.ChatTools.Duplicates.empty : PGStrings.ChatTools.Duplicates.scanned(count: snapshot.scanned)
        }
        statusRows.append(PGPERow(id: "statusFooter", kind: .footer(footer)))
        model.sections.append(statusRows)
        model.tap["toggle"] = {
            duplicates.toggle()
        }
        if snapshot.groups.isEmpty {
            return model
        }

        let selected = duplicates.selected
        let bytes = selected.reduce(Int64(0), { $0 + $1.fingerprint.bytes })
        model.sections.append([
            PGPERow(id: "delete", kind: .action(title: PGStrings.ChatTools.Duplicates.delete(count: selected.count), destructive: true, enabled: !selected.isEmpty && !snapshot.isDeleting)),
            PGPERow(id: "deleteFooter", kind: .footer(PGStrings.ChatTools.Duplicates.deleteFooter(size: PGChatExportFormat.fileSize(bytes))))
        ])
        model.tap["delete"] = {
            pgConfirmDuplicatesDeletion(selected, model: duplicates, from: controllerRef)
        }

        var rows: [PGPERow] = [PGPERow(id: "groupsHeader", kind: .header(PGStrings.ChatTools.Duplicates.groups(count: snapshot.groups.count)))]
        for group in snapshot.groups {
            let id = "group.\(group.original.messageId)"
            let isSelected = !snapshot.skipped.contains(group.original.messageId) && !group.removable.isEmpty
            let kind = group.original.fingerprint.isVideo ? PGStrings.ChatTools.Duplicates.video : PGStrings.ChatTools.Duplicates.photo
            let label = PGStrings.ChatTools.Duplicates.copies(count: group.items.count - 1) + (isSelected ? " ✓" : "")
            rows.append(PGPERow(id: id, kind: .disclosure(title: "\(kind), \(format.fileDay(group.original.timestamp))", label: label, icon: duplicates.icon(group.original), enabled: true)))
            model.tap[id] = {
                pgShowDuplicateActions(group, isSelected: isSelected, model: duplicates, from: controllerRef)
            }
        }
        rows.append(PGPERow(id: "groupsFooter", kind: .footer(PGStrings.ChatTools.Duplicates.groupsFooter)))
        model.sections.append(rows)
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller
    return controller
}

private func pgShowDuplicateActions(_ group: PGDuplicateGroup, isSelected: Bool, model: PGChatDuplicatesModel, from controller: ViewController?) {
    weak let presenter = controller
    var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
    buttons.append((title: PGStrings.ChatTools.Duplicates.openOriginal, isDestructive: false, action: {
        PGMessageById.open(context: model.context, peer: model.peer, messageId: model.messageId(group.original), from: presenter)
    }))
    if let copy = group.items.last {
        buttons.append((title: PGStrings.ChatTools.Duplicates.openCopy, isDestructive: false, action: {
            PGMessageById.open(context: model.context, peer: model.peer, messageId: model.messageId(copy), from: presenter)
        }))
    }
    if !group.removable.isEmpty {
        buttons.append((title: isSelected ? PGStrings.ChatTools.Duplicates.keepAll : PGStrings.ChatTools.Duplicates.select, isDestructive: false, action: {
            model.toggleGroup(group)
        }))
    }
    pgPEPresentActionSheet(context: model.context, from: controller, title: group.removable.isEmpty ? PGStrings.ChatTools.Duplicates.noRights : nil, buttons: buttons)
}

private func pgConfirmDuplicatesDeletion(_ items: [PGDuplicateItem], model: PGChatDuplicatesModel, from controller: ViewController?) {
    weak let presenter = controller
    let context = model.context
    let ids = Set(items.map { model.messageId($0) })
    let _ = (context.sharedContext.chatAvailableMessageActions(engine: context.engine, accountPeerId: context.account.peerId, messageIds: ids, keepUpdated: false)
    |> take(1)
    |> deliverOnMainQueue).start(next: { actions in
        let run: (InteractiveMessagesDeletionType) -> Void = { type in
            model.delete(items, type: type, completion: {
                pgPEPresentToast(context: context, from: presenter, text: PGStrings.ChatTools.Duplicates.deleted(count: items.count))
            })
        }
        var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
        if actions.options.contains(.deleteGlobally) {
            buttons.append((title: PGStrings.ChatTools.Duplicates.deleteForEveryone, isDestructive: true, action: { run(.forEveryone) }))
        }
        if actions.options.contains(.deleteLocally) {
            buttons.append((title: PGStrings.ChatTools.Duplicates.deleteForMe, isDestructive: true, action: { run(.forLocalPeer) }))
        }
        if buttons.isEmpty {
            pgPEPresentToast(context: context, from: presenter, text: PGStrings.ChatTools.Duplicates.noRights)
            return
        }
        pgPEPresentActionSheet(context: context, from: presenter, title: PGStrings.ChatTools.Duplicates.confirm(count: items.count), buttons: buttons)
    })
}
