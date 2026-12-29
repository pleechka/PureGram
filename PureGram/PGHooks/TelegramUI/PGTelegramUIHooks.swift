// Compiled into TelegramUI (filegroup //PureGram/PGHooks:TelegramUIHookSources): launch of
// PureGram in the app and the call-site helpers of the UI points that need TelegramUI's
// internal types (ChatControllerImpl, ChatControllerNode). No feature logic here.

import Foundation
import UIKit
import ObjectiveC
import AsyncDisplayKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import ContextUI
import ChatInterfaceState
import ChatPresentationInterfaceState
import SettingsUI
import UIKitRuntimeUtils
import PGCore
import PGHooks
import PGSettingsUI
import PGFeatures

// MARK: - Launch and lifecycle (FOUNDATION_SPEC §2)

/// PureGram: where the app keeps its data when the system gives it no App Group (a sideloaded copy whose
/// signature lost the entitlement). Application Support survives updates and is never purged.
func pgPrivateContainerUrl() -> URL? {
    guard let url = try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true) else {
        return nil
    }
    let container = url.appendingPathComponent("PrivateContainer", isDirectory: true)
    guard (try? FileManager.default.createDirectory(at: container, withIntermediateDirectories: true, attributes: nil)) != nil else {
        return nil
    }
    return container
}

private var pgApplicationLaunched = false

/// PURE hook target: AppDelegate, as soon as the App Group path is known and before the
/// AccountManager and the accounts exist.
func pgApplicationDidLaunch(appGroupPath: String) {
    assert(Thread.isMainThread)
    if pgApplicationLaunched {
        return
    }
    pgApplicationLaunched = true
    PGCore.bootstrap(PGCoreEnvironment(appGroupPath: appGroupPath, process: .app))
    // Screens PGSettingsUI can not link itself (it sits below SettingsUI).
    PGSettingsUIEnvironment.shared.makeTelegramLanguageController = { context in
        return LocalizationListController(context: context)
    }
    // `puregram://settings` / `pg://settings` open the PureGram menu (features may claim other links).
    PGLifecycleHooks.openURL.register({ url, context, navigationController in
        guard let scheme = url.scheme?.lowercased(), scheme == "puregram" || scheme == "pg" else {
            return false
        }
        // «Поделиться» → PureGram, when the share extension can not reach the accounts itself.
        if let link = PGShareHandoffLink(url: url) {
            PGShareHandoffReceiver.receive(link: link, context: context)
            return true
        }
        if url.host?.lowercased() == "settings" {
            navigationController.pushViewController(pgMakeSettingsController(context: context))
            return true
        }
        return false
    }, order: 1000)
    // A double tap that edits a message (PGMessageGestureHooks) reaches the chat's input panel.
    PGMessageGestureHooks.editMessage = { chatNode, messageId in
        guard let chatNode = chatNode as? ChatControllerNode, let interfaceInteraction = chatNode.interfaceInteraction else {
            return false
        }
        interfaceInteraction.setupEditMessage(messageId, { _ in })
        return true
    }
    // «В начало чата» of the quick buttons: the first message, not the newest one (performScrollToTop).
    PGChatScreenHooks.scrollToStartOfHistory = { controller in
        (controller as? ChatControllerImpl)?.scrollToStartOfHistory()
    }
    PGFeatures.registerAll()
    PGCore.runGlobalMigrations()
    PGHookRegistry.freeze()
}

func pgApplicationDidBecomeActive() {
    PGForegroundTaskScheduler.shared.applicationDidBecomeActive()
    PGLifecycleHooks.notifyDidBecomeActive()
}

func pgApplicationWillResignActive() {
    PGForegroundTaskScheduler.shared.applicationWillResignActive()
    PGSettingsStore.shared.flush()
    PGLifecycleHooks.notifyWillResignActive()
}

func pgApplicationDidEnterBackground() {
    PGForegroundTaskScheduler.shared.applicationWillResignActive()
    PGSettingsStore.shared.flush()
    PGLifecycleHooks.notifyDidEnterBackground()
}

/// PURE hook target: SharedAccountContext, whenever the app's PresentationData strings change.
func pgTelegramLanguageDidChange(_ presentationData: PresentationData) {
    // A custom language pack has its own code; its base language decides then (not English).
    PGLocalization.shared.setTelegramLanguageCode(presentationData.strings.primaryComponent.languageCode, baseCode: presentationData.strings.baseLanguageCode)
}

// MARK: - Chat screen

func pgChatScreen(_ controller: ChatControllerImpl) -> PGChatScreen {
    var isPreview = false
    if case .standard(.previewing) = controller.presentationInterfaceState.mode {
        isPreview = true
    }
    return PGChatScreen(context: controller.context, chatLocation: controller.chatLocation, controller: controller, isPreview: isPreview)
}

private var pgChatOverlaysKey: UInt8 = 0

private final class PGChatOverlaysBox: NSObject {
    let overlays: [PGChatOverlay]

    init(overlays: [PGChatOverlay]) {
        self.overlays = overlays
    }
}

/// PURE hook target: ChatControllerNode.init, after the wallpaper and the history are added.
func pgInstallChatOverlays(_ node: ChatControllerNode, context: AccountContext, chatLocation: ChatLocation, controller: ChatControllerImpl?) {
    if PGChatScreenHooks.overlays.isEmpty {
        return
    }
    var isPreview = false
    if let controller, case .standard(.previewing) = controller.presentationInterfaceState.mode {
        isPreview = true
    }
    let overlays = PGChatScreenHooks.makeOverlays(PGChatScreen(context: context, chatLocation: chatLocation, controller: controller, isPreview: isPreview))
    if overlays.isEmpty {
        return
    }
    for overlay in overlays {
        switch overlay.placement {
        case .aboveWallpaper:
            node.backgroundNode.supernode?.insertSubnode(overlay.node, aboveSubnode: node.backgroundNode)
        case .aboveHistory:
            node.historyNodeContainer.supernode?.insertSubnode(overlay.node, aboveSubnode: node.historyNodeContainer)
        }
    }
    objc_setAssociatedObject(node, &pgChatOverlaysKey, PGChatOverlaysBox(overlays: overlays), .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
}

/// PURE hook target: ChatControllerNode.containerLayoutUpdated, next to the wallpaper frame.
func pgLayoutChatOverlays(_ node: ChatControllerNode, bounds: CGRect, insets: UIEdgeInsets, transition: ContainedViewLayoutTransition) {
    guard let box = objc_getAssociatedObject(node, &pgChatOverlaysKey) as? PGChatOverlaysBox else {
        return
    }
    for overlay in box.overlays {
        transition.updateFrame(node: overlay.node, frame: bounds)
        overlay.updateLayout(bounds: bounds, insets: insets, transition: transition)
    }
}

private var pgChatChromeCaptureKey: UInt8 = 0

/// PURE hook target: ChatControllerNode.containerLayoutUpdated, after upstream's own capture
/// protection. Hides the chat's chrome (header, input panel, the panels over it, navigation buttons,
/// overlays above the history) from screenshots and recordings while a feature asks for it
/// (PGChatScreenHooks.hidesChromeFromCapture). The layers are only touched when the answer changes.
func pgUpdateChatChromeCaptureProtection(_ node: ChatControllerNode) {
    if PGChatScreenHooks.hidesChromeFromCapture.isEmpty {
        return
    }
    let hides = PGChatScreenHooks.hidesChromeFromCapture(context: node.context, chatLocation: node.chatLocation)
    let applied = (objc_getAssociatedObject(node, &pgChatChromeCaptureKey) as? NSNumber)?.boolValue ?? false
    if hides == applied {
        return
    }
    objc_setAssociatedObject(node, &pgChatChromeCaptureKey, NSNumber(value: hides), .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
    var layers: [CALayer] = [node.inputPanelContainerNode.layer, node.inputContextPanelContainer.layer, node.navigateButtons.layer]
    if let navigationBar = node.navigationBar {
        layers.append(navigationBar.layer)
    }
    if let box = objc_getAssociatedObject(node, &pgChatOverlaysKey) as? PGChatOverlaysBox {
        for overlay in box.overlays where overlay.placement == .aboveHistory {
            layers.append(overlay.node.layer)
        }
    }
    for layer in layers {
        setLayerDisableScreenshots(layer, hides)
    }
}

/// PURE hook target: ChatControllerNode.shouldAnimateMessageTransition — no send animation while the
/// chrome is hidden from capture (the animation carries the typed text through unprotected layers).
func pgChatChromeHiddenFromCapture(_ node: ChatControllerNode) -> Bool {
    return (objc_getAssociatedObject(node, &pgChatChromeCaptureKey) as? NSNumber)?.boolValue ?? false
}

/// PURE hook target: ChatControllerNode.sendCurrentMessage. `true` = a feature took over the send.
func pgInterceptSendCurrentMessage(_ node: ChatControllerNode, proceed: @escaping () -> Void) -> Bool {
    if PGChatScreenHooks.willSendText.isEmpty {
        return false
    }
    guard let textInputPanelNode = node.textInputPanelNode else {
        return false
    }
    return PGChatScreenHooks.interceptSend(owner: node, request: PGComposedTextRequest(
        context: node.context,
        chatLocation: node.chatLocation,
        state: textInputPanelNode.inputTextState,
        replace: { [weak node] state in
            node?.interfaceInteraction?.updateTextInputStateAndMode({ _, mode in
                return (state, mode)
            })
        },
        isEditing: node.chatPresentationInterfaceState.interfaceState.editMessage != nil,
        replyToMessageId: node.chatPresentationInterfaceState.interfaceState.replyMessageSubject?.messageId,
        clearReply: { [weak node] in
            node?.interfaceInteraction?.setupReplyMessage(nil, nil, { _, completion in
                completion()
            })
        }
    ), proceed: proceed)
}

/// PURE hook target: ChatMessageDisplaySendMessageOptions — features' items at the end of the
/// Send button's menu (PGChatScreenHooks.sendMenuItems).
func pgSendMenuItems(_ selfController: ChatControllerImpl) -> [ContextMenuItem] {
    guard let peerId = selfController.chatLocation.peerId else {
        return []
    }
    return PGChatScreenHooks.sendMenuItems(PGSendMenuContext(
        context: selfController.context,
        peerId: peerId,
        predictedLanguage: selfController.contentData?.state.translationState?.fromLang,
        inputText: selfController.presentationInterfaceState.interfaceState.effectiveInputState.inputText,
        replaceInput: { [weak selfController] text in
            selfController?.updateChatPresentationInterfaceState(animated: true, interactive: true, { state in
                return state.updatedInterfaceState { interfaceState in
                    return interfaceState.withUpdatedComposeInputState(ChatTextInputState(inputText: text))
                }
            })
        },
        dismiss: { [weak selfController] in
            selfController?.sendMessageActionsController?.dismiss()
        },
        present: { [weak selfController] controller in
            selfController?.present(controller, in: .window(.root))
        }
    ))
}

/// PURE hook target: OpenChatMessage — a downloaded document a feature may open itself
/// (PGChatScreenHooks.openDocument). nil when the file is not downloaded or has no name.
func pgOpenDocumentRequest(_ params: OpenChatMessageParams, file: TelegramMediaFile) -> PGOpenDocumentRequest? {
    guard let fileName = file.fileName, let path = params.context.account.postbox.mediaBox.completedResourcePath(file.resource) else {
        return nil
    }
    return PGOpenDocumentRequest(context: params.context, fileName: fileName, path: path, controller: params.navigationController?.topViewController as? ViewController)
}

// MARK: - Message decoration redraws

private var pgHistoryRedrawKey: UInt8 = 0

private final class PGHistoryRedrawSubscription {
    let disposable: Disposable

    init(disposable: Disposable) {
        self.disposable = disposable
    }

    deinit {
        self.disposable.dispose()
    }
}

/// PURE hook target: ChatHistoryListNodeImpl.init. Re-lays out the bubbles a feature asked for
/// with PGMessageDecorationHooks.redraw(messageIds:), and every visible bubble after a settings
/// change (a chat under the settings screen must not keep stale decorations until its history
/// updates). The subscriptions live as long as the node.
func pgObserveMessageDecorationRedraws(_ node: ChatHistoryListNodeImpl) {
    if !PGMessageDecorationHooks.needsRedraws {
        return
    }
    let disposables = DisposableSet()
    disposables.add((PGMessageDecorationHooks.redrawRequests
    |> deliverOnMainQueue).start(next: { [weak node] messageIds in
        guard let node else {
            return
        }
        for messageId in messageIds {
            node.requestMessageUpdate(messageId)
        }
    }))
    // The first value is the current revision (the node was just created): skip it. Bursts of
    // changes (a slider, an import, `redrawAll()`) re-lay out once, 0.3 s after the last one.
    let pendingRedraw = MetaDisposable()
    disposables.add(pendingRedraw)
    let scheduleRedrawOfVisibleMessages: () -> Void = { [weak node] in
        pendingRedraw.set((Signal<Void, NoError>.single(Void())
        |> delay(0.3, queue: Queue.mainQueue())).start(next: { _ in
            guard let node else {
                return
            }
            var messageIds: [EngineMessage.Id] = []
            node.forEachVisibleMessageItemNode { itemNode in
                if let item = itemNode.item {
                    messageIds.append(item.message.id)
                }
            }
            for messageId in messageIds {
                node.requestMessageUpdate(messageId)
            }
        }))
    }
    var isFirstRevision = true
    disposables.add((PGMessageDecorationHooks.settingsRevisions
    |> deliverOnMainQueue).start(next: { _ in
        if isFirstRevision {
            isFirstRevision = false
            return
        }
        scheduleRedrawOfVisibleMessages()
    }))
    disposables.add((PGMessageDecorationHooks.redrawAllRequests
    |> deliverOnMainQueue).start(next: { _ in
        scheduleRedrawOfVisibleMessages()
    }))
    objc_setAssociatedObject(node, &pgHistoryRedrawKey, PGHistoryRedrawSubscription(disposable: disposables), .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
}
