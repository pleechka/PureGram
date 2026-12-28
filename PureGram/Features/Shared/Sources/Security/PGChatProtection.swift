import Foundation
import Postbox
import TelegramCore
import PGCore

/// Which chats are protected — configuration only (the app's unlock state is PGSecurity's). One
/// answer for every place that must not show a protected chat's content: the chat list preview and
/// the search (app), the push text (notification service), in-app banners, the widget and Siri.
public enum PGChatProtection {
    /// The chat is protected by «Пароль на чаты» or belongs to the locked-away secret folder.
    /// Snapshot reads only: layout paths, signal maps, the extensions.
    public static func isProtected(account: PGAccountID, peerId: PeerId) -> Bool {
        let key = peerId.pgKey
        if PGSecuritySharedSettings.chatLockEnabled.value {
            if PGSecuritySharedSettings.chatLockAllChats.value {
                return PGChatProtection.isLockable(peerId)
            }
            if PGSecuritySharedSettings.chatLockPeers.value(for: account).contains(key) {
                return true
            }
        }
        return PGSecuritySharedSettings.secretFolderPeers.value(for: account).contains(key)
    }

    /// «Все чаты» means every chat except Telegram's service notifications (777000): login codes must
    /// stay readable in their pushes.
    public static func isLockable(_ peerId: PeerId) -> Bool {
        if peerId.namespace == Namespaces.Peer.CloudUser && peerId.id._internalGetInt64Value() == 777000 {
            return false
        }
        return true
    }

    /// Notification service, Siri, in-app banners, widget (PGContentPrivacyHooks.hidesContent) and the
    /// push text (PGNotificationServiceHooks.content).
    static func register() {
        PGContentPrivacyHooks.hidesContent.register({ accountId, peerId in
            return PGChatProtection.isProtected(account: accountId.pg, peerId: peerId)
        })
        PGNotificationServiceHooks.content.register({ content, context in
            guard let accountId = context.accountId, let peerId = context.peerId, !content.isHidden else {
                return
            }
            if !PGChatProtection.isProtected(account: accountId.pg, peerId: peerId) {
                return
            }
            PGChatProtection.adoptAppLanguage()
            content.body = PGStrings.Security.Notifications.hiddenText
            content.hidesAttachments = true
        }, order: 10000)
    }

    /// The extension does not learn Telegram's language from a PresentationData; the app leaves it in
    /// `extensionLanguage` (the user's manual PureGram language still wins inside PGLocalization).
    private static func adoptAppLanguage() {
        if PGCore.environment?.process.isApp ?? true {
            return
        }
        let code = PGSecuritySharedSettings.extensionLanguage.value
        if !code.isEmpty {
            PGLocalization.shared.setTelegramLanguageCode(code)
        }
    }
}
