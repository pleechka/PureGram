import Foundation
import UIKit
import Display
import TelegramCore
import AccountContext
import PGCore
import PGSettingsUI
import PGFeaturesShared

// Menu rows of «Сообщения › Удалённые и изменённые», the «Сообщения» preview and the bookmark rows
// in «Меню и жесты». One place per setting; titles are computed at display time.

extension PGMenuTabID {
    static let antiDeleteFeed = PGMenuTabID("antiDelete.feed")
    static let antiDeleteHistory = PGMenuTabID("antiDelete.history")
    static let antiDeleteExclusions = PGMenuTabID("antiDelete.exclusions")
    static let bookmarksAll = PGMenuTabID("bookmarks.all")
}

extension PGMenuSectionID {
    static let antiDeleteEdits = PGMenuSectionID("antiDelete.edits")
    static let antiDeleteStorage = PGMenuSectionID("antiDelete.storage")
}

enum PGAntiDeleteMenu {
    private static var capturesAnything: Bool {
        return PGAntiDeleteSettings.enabled.value || PGAntiDeleteSettings.keepOwn.value || PGAntiDeleteSettings.keepSelfDestructing.value
    }

    private static func percent(_ value: Double) -> String {
        return PGStrings.AntiDelete.Menu.percent(value: "\(Int(value.rounded()))")
    }

    static func register() {
        let main = PGMenuSectionID.main(of: .messagesAntiDelete)

        // MARK: Previews

        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.categoryPreview",
            section: .messagesPreview,
            order: 100,
            title: { "" },
            kind: .preview(.miniChat(PGMiniChatConfiguration(scope: "antiDelete", height: 300.0, content: { context in
                return PGAntiDeleteMenu.previewContent(context)
            })))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.preview",
            section: .preview(of: .messagesAntiDelete),
            order: 100,
            title: { "" },
            kind: .preview(.miniChat(PGMiniChatConfiguration(scope: "antiDelete", height: 300.0, content: { context in
                return PGAntiDeleteMenu.previewContent(context)
            })))
        ))

        // MARK: Deleted messages

        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.enabled",
            section: main,
            order: 100,
            title: { PGStrings.AntiDelete.Menu.enabled },
            subtitle: { PGStrings.AntiDelete.Menu.enabledInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.enabled)),
            searchKeywords: { [PGStrings.AntiDelete.Menu.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.keepOwn",
            section: main,
            order: 200,
            title: { PGStrings.AntiDelete.Menu.keepOwn },
            subtitle: { PGStrings.AntiDelete.Menu.keepOwnInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.keepOwn))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.keepSelfDestructing",
            section: main,
            order: 300,
            title: { PGStrings.AntiDelete.Menu.keepSelfDestructing },
            subtitle: { PGStrings.AntiDelete.Menu.keepSelfDestructingInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.keepSelfDestructing))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.secretChats",
            section: main,
            order: 400,
            title: { PGStrings.AntiDelete.Menu.secretChats },
            subtitle: { PGStrings.AntiDelete.Menu.secretChatsInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.secretChats)),
            isVisible: { _ in PGAntiDeleteMenu.capturesAnything || PGAntiDeleteSettings.editHistory.value }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.keepMedia",
            section: main,
            order: 500,
            title: { PGStrings.AntiDelete.Menu.keepMedia },
            subtitle: { PGStrings.AntiDelete.Menu.keepMediaInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.keepMedia)),
            isVisible: { _ in PGAntiDeleteMenu.capturesAnything }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.transparency",
            section: main,
            order: 600,
            title: { PGStrings.AntiDelete.Menu.transparency },
            kind: .slider(.global(PGAntiDeleteSettings.transparency), range: PGAntiDeleteSettings.transparencyRange, step: 5.0, format: { value in
                return PGAntiDeleteMenu.percent(value)
            })
        ))
        // A reply to a deleted message needs no setting: it always goes as AyuGram's pseudo-reply
        // (an ordinary message with the quote on top) — the preview and «Сохранять удалённые» say so.

        // MARK: Edits and local edits — one section (owner, 2026-10-27: «сожмём вкладку»)

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .antiDeleteEdits, screen: .tab(.messagesAntiDelete), order: 300, header: { PGStrings.AntiDelete.Menu.editsHeader }, footer: { _ in PGStrings.AntiDelete.Menu.editsFooter }))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.editHistory",
            section: .antiDeleteEdits,
            order: 100,
            title: { PGStrings.AntiDelete.Menu.editHistory },
            subtitle: { PGStrings.AntiDelete.Menu.editHistoryInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.editHistory)),
            searchKeywords: { [PGStrings.AntiDelete.Menu.editKeywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.editHistoryInline",
            section: .antiDeleteEdits,
            order: 200,
            title: { PGStrings.AntiDelete.Menu.editHistoryInline },
            subtitle: { PGStrings.AntiDelete.Menu.editHistoryInlineInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.editHistoryInline)),
            isVisible: { _ in PGAntiDeleteSettings.editHistory.value }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.versionsTransparency",
            section: .antiDeleteEdits,
            order: 300,
            title: { PGStrings.AntiDelete.Menu.versionsTransparency },
            kind: .slider(.global(PGAntiDeleteSettings.versionsTransparency), range: PGAntiDeleteSettings.transparencyRange, step: 5.0, format: { value in
                return PGAntiDeleteMenu.percent(value)
            }),
            isVisible: { _ in PGAntiDeleteSettings.editHistory.value && PGAntiDeleteSettings.editHistoryInline.value }
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.localEdit",
            section: .antiDeleteEdits,
            order: 500,
            title: { PGStrings.AntiDelete.Menu.localEdit },
            subtitle: { PGStrings.AntiDelete.Menu.localEditInfo },
            kind: .toggle(.global(PGAntiDeleteSettings.localEdit))
        ))

        // MARK: Storage

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .antiDeleteStorage, screen: .tab(.messagesAntiDelete), order: 600, header: { PGStrings.AntiDelete.Menu.storageHeader }))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .antiDeleteFeed,
                parent: .tab(.messagesAntiDelete),
                title: { PGStrings.AntiDelete.Feed.title },
                makeScreen: { context in
                    return pgMakeDeletedFeedController(context: context.context)
                },
                searchKeywords: { [PGStrings.AntiDelete.Menu.feedKeywords] }
            ),
            linkIn: .antiDeleteStorage,
            order: 50,
            subtitle: { PGStrings.AntiDelete.Menu.feedInfo },
            icon: .bundle("Chat/Context Menu/Delete")
        )
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.showsFeedInSettings",
            section: .antiDeleteStorage,
            order: 60,
            title: { PGStrings.AntiDelete.Menu.feedInSettings },
            subtitle: { PGStrings.AntiDelete.Menu.feedInSettingsInfo },
            icon: .bundle("Chat/Context Menu/Settings"),
            kind: .toggle(.global(PGAntiDeleteSettings.showsFeedInSettings))
        ))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .antiDeleteHistory,
                parent: .tab(.messagesAntiDelete),
                title: { PGStrings.AntiDelete.History.title },
                makeScreen: { context in
                    return pgMakeAntiDeleteHistoryController(context: context.context, kind: .deleted)
                },
                searchKeywords: { [PGStrings.AntiDelete.Menu.historyKeywords] }
            ),
            linkIn: .antiDeleteStorage,
            order: 100,
            subtitle: { PGStrings.AntiDelete.Menu.historyInfo },
            icon: .bundle("Chat/Context Menu/Time"),
            label: { context in
                let deleted = PGAntiDeleteAccounts.shared.summary(account: context.context.account.id, kind: .deleted).totalCount
                let edited = PGAntiDeleteAccounts.shared.summary(account: context.context.account.id, kind: .edited).totalCount
                if deleted + edited == 0 {
                    return nil
                }
                return "\(deleted + edited)"
            }
        )
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .antiDeleteExclusions,
                parent: .tab(.messagesAntiDelete),
                title: { PGStrings.AntiDelete.Exclusions.title },
                makeScreen: { context in
                    return pgMakeAntiDeleteExclusionsController(context: context.context)
                },
                searchKeywords: { [PGStrings.AntiDelete.Menu.exclusionsKeywords] }
            ),
            linkIn: .antiDeleteStorage,
            order: 200,
            subtitle: { PGStrings.AntiDelete.Menu.exclusionsInfo },
            icon: .bundle("Chat/Context Menu/Ban"),
            label: { context in
                let account = context.accountID
                var count = PGAntiDeleteSettings.excludedPeers.value(for: account).count + PGAntiDeleteSettings.excludedFolders.value(for: account).count
                for setting in [PGAntiDeleteSettings.excludeGroups, PGAntiDeleteSettings.excludeBots, PGAntiDeleteSettings.excludeChannels] where setting.value {
                    count += 1
                }
                return count == 0 ? nil : "\(count)"
            }
        )
        // The filters, the order and the auto-clear of the list.
        PGDeletedFeedMenu.register()

        // MARK: Bookmarks («Меню и жесты»)

        let gestures = PGMenuSectionID.main(of: .messagesMenuGestures)
        PGMenuRegistry.register(PGMenuRow(
            id: "bookmarks.enabled",
            section: gestures,
            order: 800,
            title: { PGStrings.Bookmarks.Menu.enabled },
            subtitle: { PGStrings.Bookmarks.Menu.enabledInfo },
            icon: .bundle("Chat/Context Menu/Tag"),
            kind: .toggle(.global(PGBookmarkSettings.enabled)),
            searchKeywords: { [PGStrings.Bookmarks.Menu.keywords] }
        ))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .bookmarksAll,
                parent: .tab(.messagesMenuGestures),
                title: { PGStrings.Bookmarks.All.title },
                makeScreen: { context in
                    return pgMakeBookmarksController(context: context.context, peerId: nil)
                },
                searchKeywords: { [PGStrings.Bookmarks.Menu.keywords] }
            ),
            linkIn: gestures,
            order: 900,
            subtitle: { PGStrings.Bookmarks.Menu.allInfo },
            icon: .bundle("Chat/Context Menu/ReadingList")
        )
    }

    static func retentionTitle(_ retention: PGAntiDeleteRetention) -> String {
        switch retention {
        case .never:
            return PGStrings.AntiDelete.AutoClear.never
        case .day:
            return PGStrings.AntiDelete.AutoClear.day
        case .week:
            return PGStrings.AntiDelete.AutoClear.week
        case .month:
            return PGStrings.AntiDelete.AutoClear.month
        case .quarter:
            return PGStrings.AntiDelete.AutoClear.quarter
        case .year:
            return PGStrings.AntiDelete.AutoClear.year
        }
    }

    /// The «Сообщения» preview, as the chat shows it with the current switches: while deleted
    /// messages are kept, a deleted one with the current transparency and a reply to it exactly as
    /// it is sent — AyuGram's pseudo-reply, the quote on top (no author line: a one-to-one chat with
    /// that author); with them off neither exists, as in Telegram. The edited message carries the
    /// history mark only while the history is kept.
    static func previewContent(_ context: PGMenuContext) -> PGMiniChatContent {
        let keepsDeleted = PGAntiDeleteSettings.enabled.value
        let deletedText = PGStrings.AntiDelete.Preview.deletedText
        let transparency = context.displayValue(.global(PGAntiDeleteSettings.transparency))
        var messages: [PGPreviewMessage] = []
        messages.append(PGPreviewMessage(id: 1, isOutgoing: false, text: PGStrings.AntiDelete.Preview.firstText, ageSeconds: 900))
        if keepsDeleted {
            messages.append(PGPreviewMessage(id: 2, isOutgoing: false, text: deletedText, alpha: PGAntiDeleteSettings.alpha(forTransparency: transparency), mark: PGPreviewMark(statusText: PGAntiDeleteDecorations.deletedMark), ageSeconds: 840))
        }
        let historyMark: PGPreviewMark? = PGAntiDeleteSettings.editHistory.value ? PGPreviewMark(statusText: PGAntiDeleteDecorations.historyMark(versionCount: 1)) : nil
        messages.append(PGPreviewMessage(id: 3, isOutgoing: false, text: PGStrings.AntiDelete.Preview.editedText, isEdited: true, mark: historyMark, ageSeconds: 600))
        if keepsDeleted {
            messages.append(PGPreviewMessage(id: 4, isOutgoing: true, text: PGStrings.AntiDelete.Preview.replyText, quote: deletedText, ageSeconds: 300))
        }
        return PGMiniChatContent(header: PGMiniChatContent.sampleHeader(), messages: messages)
    }
}
