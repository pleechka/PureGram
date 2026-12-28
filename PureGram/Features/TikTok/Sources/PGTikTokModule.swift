import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGSettingsUI
import PGExtrasHooks

enum PGTikTokSettings {
    /// «Скачивать видео из TikTok»: a TikTok link sent to a chat downloads the post without the
    /// watermark; a link in any message gets «Скачать без водяного знака» in its menu.
    static let isEnabled = PGSetting<Bool>("tikTok.isEnabled", default: false)
    /// A link sent from the composer is followed by the video itself, sent to the same chat as soon as it
    /// is downloaded (owner 2026-11-09: «скачивались сразу видео и отправлялись»).
    static let autoSend = PGSetting<Bool>("tikTok.autoSend", default: false)
    /// The downloaded post is also added to Photos (owner 2026-11-09: «и не отправлялись в фото»: off by
    /// default). «Скачать без водяного знака» from a link's menu always adds it: that is what it is for.
    static let saveToPhotos = PGSetting<Bool>("tikTok.saveToPhotos", default: false)

    static func declare() {
        let _ = PGTikTokSettings.isEnabled
        let _ = PGTikTokSettings.autoSend
        let _ = PGTikTokSettings.saveToPhotos
    }
}

/// Entry point of the PGTikTok feature module: downloading TikTok posts by link.
public enum PGTikTokModule {
    /// Declares settings, menu rows and hook handlers. Called once on the main thread from
    /// `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        assert(Thread.isMainThread)
        PGTikTokSettings.declare()
        PGTikTokMenu.register()
        PGTikTokDownloads.shared.removeStaleFiles()

        // A link sent from the composer. With «Отправлять видео в чат» the send is taken over (owner
        // 2026-11-09: «ссылка должна перехватываться и сразу отправляться видео»): the composer is cleared and
        // the video goes in the message's place, with the rest of its text as the caption and its reply; if
        // the post cannot be downloaded, the message goes as written. Without it the link is sent as usual and
        // the post only downloads. Edits are never touched. Early, so a feature that rewrites the text first
        // (translation) does not hide the link.
        PGChatScreenHooks.willSendText.register({ request, _ in
            guard PGTikTokSettings.isEnabled.value, !request.isEditing else {
                return false
            }
            let text = request.state.inputText.string
            if text.range(of: "tiktok", options: .caseInsensitive) == nil {
                return false
            }
            let links = PGTikTokLinks.links(in: text)
            if links.isEmpty {
                return false
            }
            guard PGTikTokSettings.autoSend.value, let peerId = request.chatLocation.peerId else {
                PGTikTokDownloads.shared.start(text: text, context: request.context, peerId: request.chatLocation.peerId, threadId: request.chatLocation.threadId)
                return false
            }
            let caption = PGTikTokLinks.removingLinks(from: text)
            request.replace(ChatTextInputState())
            request.clearReply()
            PGTikTokDownloads.shared.startInPlaceOfMessage(links: links, text: text, caption: caption, context: request.context, peerId: peerId, threadId: request.chatLocation.threadId, replyToMessageId: request.replyToMessageId)
            return true
        }, order: -1000)

        // Any link's long-press menu.
        PGExtrasUIHooks.linkActions.register({ link in
            guard PGTikTokSettings.isEnabled.value, let tikTokLink = PGTikTokLinks.link(fromString: link.url) else {
                return []
            }
            let context = link.context
            return [
                PGExtrasLinkAction(title: PGStrings.TikTok.Link.download, iconName: "Chat/Context Menu/Download", action: {
                    let chat = pgTikTokTopChat(context: context)
                    PGTikTokDownloads.shared.start(link: tikTokLink, context: context, peerId: chat?.peerId, threadId: chat?.threadId)
                })
            ]
        })

        // The strip under the chat's pinned panel.
        PGChatScreenHooks.overlays.register({ screen in
            guard PGTikTokSettings.isEnabled.value, !screen.isPreview, screen.chatLocation.peerId != nil else {
                return []
            }
            return [PGTikTokStrip(screen: screen)]
        }, order: 600)
    }
}

/// The chat on top of the account's stack (a link menu does not say which chat it was opened in).
func pgTikTokTopChat(context: AccountContext) -> ChatLocation? {
    guard let navigationController = context.sharedContext.mainWindow?.viewController as? NavigationController else {
        return nil
    }
    for controller in navigationController.viewControllers.reversed() {
        if let chat = controller as? ChatController {
            return chat.chatLocation
        }
    }
    return nil
}

enum PGTikTokMenu {
    static let section = PGMenuSectionID("tikTok.main")

    static func register() {
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGTikTokMenu.section, screen: .tab(.mediaDownloads), order: 350, header: { PGStrings.TikTok.Menu.header }, footer: { _ in PGStrings.TikTok.Menu.footer }))
        PGMenuRegistry.register(PGMenuRow(
            id: "tikTok.isEnabled",
            section: PGTikTokMenu.section,
            order: 100,
            title: { PGStrings.TikTok.Menu.enable },
            subtitle: { PGStrings.TikTok.Menu.enableInfo },
            kind: .toggle(.global(PGTikTokSettings.isEnabled)),
            searchKeywords: { [PGStrings.TikTok.Menu.keywords] }
        ))
        let isEnabled: (PGMenuContext) -> Bool = { _ in PGTikTokSettings.isEnabled.value }
        PGMenuRegistry.register(PGMenuRow(
            id: "tikTok.autoSend",
            section: PGTikTokMenu.section,
            order: 200,
            title: { PGStrings.TikTok.Menu.autoSend },
            subtitle: { PGStrings.TikTok.Menu.autoSendInfo },
            kind: .toggle(.global(PGTikTokSettings.autoSend)),
            isVisible: isEnabled
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "tikTok.saveToPhotos",
            section: PGTikTokMenu.section,
            order: 300,
            title: { PGStrings.TikTok.Menu.saveToPhotos },
            subtitle: { PGStrings.TikTok.Menu.saveToPhotosInfo },
            kind: .toggle(.global(PGTikTokSettings.saveToPhotos)),
            isVisible: isEnabled
        ))
    }
}
