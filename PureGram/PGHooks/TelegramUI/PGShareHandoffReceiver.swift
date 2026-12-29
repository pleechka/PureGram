// Compiled into TelegramUI (filegroup //PureGram/PGHooks:TelegramUIHookSources).

import Foundation
import UIKit
import UniformTypeIdentifiers
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ShareItems
import ShareItemsImpl
import OverlayStatusController
import PresentationDataUtils
import ImageCompression
import PGCore
import PGCameraPipeline

enum PGShareHandoffReceiver {
    private static let answerTimeout: Double = 15.0
    private static let directoryName = "puregram-handoff"

    private final class Cancellation {
        private let value = Atomic<Bool>(value: false)

        func cancel() {
            let _ = self.value.swap(true)
        }

        func check() -> Bool {
            return self.value.with { $0 }
        }
    }

    private final class Progress {
        weak var controller: ViewController?
    }

    static func receive(link: PGShareHandoffLink, context: AccountContext) {
        let cancellation = Cancellation()
        let root = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent(PGShareHandoffReceiver.directoryName, isDirectory: true)
        let directory = root.appendingPathComponent(UUID().uuidString, isDirectory: true)

        let progress = Progress()
        let progressTimer = SwiftSignalKit.Timer(timeout: 0.7, repeat: false, completion: {
            let presentationData = context.sharedContext.currentPresentationData.with { $0 }
            let controller = OverlayStatusController(style: presentationData.theme.overallDarkAppearance ? .dark : .light, type: .loading(cancelled: {
                cancellation.cancel()
            }))
            progress.controller = controller
            context.sharedContext.mainWindow?.present(controller, on: .root)
        }, queue: .mainQueue())
        progressTimer.start()

        DispatchQueue.global(qos: .userInitiated).async {
            PGShareHandoffReceiver.removeOld(root)
            let result = Result { try PGShareHandoff.receive(link: link, directory: directory, timeout: PGShareHandoffReceiver.answerTimeout, isCancelled: cancellation.check) }
            DispatchQueue.main.async {
                progressTimer.invalidate()
                progress.controller?.dismiss()
                switch result {
                case let .success(files):
                    PGShareHandoffReceiver.afterSystemShareSheet(context: context) {
                        PGShareHandoffReceiver.present(files, directory: directory, context: context)
                    }
                case .failure:
                    if cancellation.check() {
                        return
                    }
                    PGShareHandoffReceiver.afterSystemShareSheet(context: context) {
                        let strings = context.sharedContext.currentPresentationData.with({ $0 }).strings
                        context.sharedContext.mainWindow?.present(textAlertController(context: context, title: nil, text: PGStrings.Handoff.Receive.failed, actions: [TextAlertAction(type: .defaultAction, title: strings.Common_OK, action: {})]), on: .root)
                    }
                }
            }
        }
    }

    private static func removeOld(_ root: URL) {
        let limit = Date(timeIntervalSinceNow: -24.0 * 60.0 * 60.0)
        for url in (try? FileManager.default.contentsOfDirectory(at: root, includingPropertiesForKeys: [.creationDateKey])) ?? [] {
            if let created = (try? url.resourceValues(forKeys: [.creationDateKey]))?.creationDate, created < limit {
                try? FileManager.default.removeItem(at: url)
            }
        }
    }

    /// Shared from PureGram itself, the system's sheet and the file under it are over the app's window. The sheet
    /// closes by itself once the extension is done, the file does not.
    private static func afterSystemShareSheet(context: AccountContext, attempt: Int = 0, _ body: @escaping () -> Void) {
        guard let root = context.sharedContext.mainWindow?.hostView.containerView.window?.rootViewController, let presented = root.presentedViewController else {
            body()
            return
        }
        var isBusy = false
        var controller: UIViewController? = presented
        while let current = controller {
            isBusy = isBusy || current is UIActivityViewController || current.isBeingPresented || current.isBeingDismissed
            controller = current.presentedViewController
        }
        if isBusy && attempt < 20 {
            Queue.mainQueue().after(0.1) {
                PGShareHandoffReceiver.afterSystemShareSheet(context: context, attempt: attempt + 1, body)
            }
            return
        }
        root.dismiss(animated: true, completion: body)
    }

    private static func present(_ files: [PGShareHandoffFile], directory: URL, context: AccountContext) {
        let item = NSExtensionItem()
        item.attachments = files.compactMap(PGShareHandoffReceiver.provider)
        let count = max(1, item.attachments?.count ?? 0)
        let controller = context.sharedContext.makeShareScreen(context: context, params: ShareControllerParams(subject: .fromExternal(count, { peerIds, threadIds, requireStars, text, account, silently in
            guard let peerId = peerIds.first, let context = (account as? ShareControllerAppAccountContext)?.context else {
                return .single(.done)
            }
            return PGShareHandoffReceiver.send(item, context: context, preparedFor: peerId, to: peerIds, threadIds: threadIds, requireStars: requireStars, text: text, silently: silently)
        }), externalShare: false, dismissed: { _ in
            try? FileManager.default.removeItem(at: directory)
        }))
        context.sharedContext.mainWindow?.present(controller, on: .root)
    }

    private static func send(_ item: NSExtensionItem, context: AccountContext, preparedFor peerId: EnginePeer.Id, to peerIds: [EnginePeer.Id], threadIds: [EnginePeer.Id: Int64], requireStars: [EnginePeer.Id: StarsAmount], text: String, silently: Bool) -> Signal<ShareControllerExternalStatus, ShareControllerError> {
        func sent(_ contents: [PreparedShareItemContent]) -> Signal<ShareControllerExternalStatus, ShareControllerError> {
            let progress = sentShareItems(accountPeerId: context.account.peerId, postbox: context.account.postbox, network: context.account.network, stateManager: context.account.stateManager, auxiliaryMethods: context.account.auxiliaryMethods, to: peerIds, threadIds: threadIds, requireStars: requireStars, items: contents, silently: silently, additionalText: text)
            |> map { value -> ShareControllerExternalStatus in
                return .progress(value)
            }
            |> mapError { _ -> ShareControllerError in
                return .generic
            }
            return progress
            |> then(.single(.done))
        }

        TGItemProviderSignals.setPGPhotoMaxPixelSize(PGShareHandoffReceiver.photoMaxPixelSize())
        return preparedShareItems(postbox: context.account.postbox, network: context.account.network, to: peerId, dataItems: TGItemProviderSignals.itemSignals(forInputItems: [item]) ?? [])
        |> mapError { error -> ShareControllerError in
            switch error {
            case .generic:
                return .generic
            case let .fileTooBig(size):
                return .fileTooBig(size)
            }
        }
        |> mapToSignal { state -> Signal<ShareControllerExternalStatus, ShareControllerError> in
            switch state {
            case let .preparing(long):
                return .single(.preparing(long))
            case let .progress(value):
                return .single(.progress(value))
            case let .userInteractionRequired(contents):
                return sent(contents.compactMap(PGShareHandoffReceiver.contact))
            case let .done(contents):
                return sent(contents)
            }
        }
    }

    private static func contact(_ content: UnpreparedShareItemContent) -> PreparedShareItemContent? {
        switch content {
        case let .contact(data):
            guard let number = data.basicData.phoneNumbers.first?.value else {
                return nil
            }
            return .media(.media(.standalone(media: TelegramMediaContact(firstName: data.basicData.firstName, lastName: data.basicData.lastName, phoneNumber: number, peerId: nil, vCardData: data.serializedVCard()))))
        }
    }

    private static func photoMaxPixelSize() -> CGFloat {
        let maxSide = PGOutgoingImageHooks.maxSide(1280.0, hd: false)
        let quality = PGOutgoingImageHooks.jpegQuality(0.52, hd: false)
        if maxSide == 1280.0 && quality == 0.52 && PGPhotoWatermarkConfig.current() == nil {
            return 0.0
        }
        return maxSide
    }

    private static func provider(_ file: PGShareHandoffFile) -> NSItemProvider? {
        func provider(_ item: NSSecureCoding, _ type: UTType) -> NSItemProvider {
            return NSItemProvider(item: item, typeIdentifier: type.identifier)
        }
        switch file.item.kind {
        case .audio:
            return provider(file.url as NSURL, .audio)
        case .video:
            return provider(file.url as NSURL, .movie)
        case .image:
            return provider(file.url as NSURL, .image)
        case .file:
            return provider(file.url as NSURL, .fileURL)
        case .gif:
            guard let data = try? Data(contentsOf: file.url) else {
                return nil
            }
            return provider(data as NSData, .gif)
        case .contact:
            guard let data = try? Data(contentsOf: file.url), let contact = DeviceContactExtendedData(vcard: data), !contact.basicData.phoneNumbers.isEmpty else {
                return provider(file.url as NSURL, .fileURL)
            }
            return provider(data as NSData, .vCard)
        case .text:
            guard let text = (try? Data(contentsOf: file.url)).flatMap({ String(data: $0, encoding: .utf8) }) else {
                return nil
            }
            return provider(text as NSString, .plainText)
        case .link:
            guard let text = (try? Data(contentsOf: file.url)).flatMap({ String(data: $0, encoding: .utf8) }) else {
                return nil
            }
            guard let url = URL(string: text) else {
                return provider(text as NSString, .plainText)
            }
            return provider(url as NSURL, .url)
        }
    }
}
