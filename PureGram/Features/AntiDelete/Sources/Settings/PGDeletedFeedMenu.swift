import Foundation
import Display
import TelegramCore
import AccountContext
import PGCore
import PGSettingsUI
import PGFeaturesShared

extension PGMenuTabID {
    static let antiDeleteFeedSettings = PGMenuTabID("antiDelete.feedSettings")
}

extension PGMenuSectionID {
    static let antiDeleteFeedKinds = PGMenuSectionID("antiDelete.feed.kinds")
    static let antiDeleteFeedStates = PGMenuSectionID("antiDelete.feed.states")
    static let antiDeleteFeedOnly = PGMenuSectionID("antiDelete.feed.only")
    static let antiDeleteFeedHidden = PGMenuSectionID("antiDelete.feed.hidden")
    static let antiDeleteFeedMessages = PGMenuSectionID("antiDelete.feed.messages")
    static let antiDeleteFeedOrder = PGMenuSectionID("antiDelete.feed.order")
    static let antiDeleteFeedAutoClear = PGMenuSectionID("antiDelete.feed.autoClear")
    static let antiDeleteFeedReset = PGMenuSectionID("antiDelete.feed.reset")
}

/// «Фильтры и автоочистка» of «Удалённые сообщения»: which chats and messages the list shows, in which order,
/// and how long they are kept. Opened from «Хранение» and by the button in the list itself.
enum PGDeletedFeedMenu {
    static func register() {
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .antiDeleteFeedSettings,
                parent: .tab(.messagesAntiDelete),
                title: { PGStrings.AntiDelete.FeedMenu.title },
                searchKeywords: { [PGStrings.AntiDelete.FeedMenu.keywords, PGStrings.AntiDelete.Menu.feedKeywords] }
            ),
            linkIn: .antiDeleteStorage,
            order: 55,
            subtitle: { PGStrings.AntiDelete.FeedMenu.info },
            icon: .bundle("Chat/Context Menu/Settings")
        )

        // MARK: Chats

        // The chosen chats are shown whatever the switches say: these two sections have no effect then.
        let hasNoChosenChats: (PGMenuContext) -> Bool = { context in
            return PGAntiDeleteSettings.feedOnlyPeers.value(for: context.accountID).isEmpty
        }
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedKinds,
            screen: .tab(.antiDeleteFeedSettings),
            order: 300,
            header: { PGStrings.AntiDelete.FeedMenu.chatsHeader },
            isVisible: hasNoChosenChats
        ))
        for (index, kind) in PGDeletedFeedChatKind.allCases.enumerated() {
            PGMenuRegistry.register(PGMenuRow(
                id: "antiDelete.feed.kind.\(kind.rawValue)",
                section: .antiDeleteFeedKinds,
                order: (index + 1) * 100,
                title: { PGDeletedFeedMenu.chatTitle(kind) },
                kind: .toggle(.global(PGAntiDeleteSettings.feedShows(kind)))
            ))
        }
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedStates,
            screen: .tab(.antiDeleteFeedSettings),
            order: 400,
            footer: { _ in PGStrings.AntiDelete.FeedMenu.chatsFooter },
            isVisible: hasNoChosenChats
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.muted",
            section: .antiDeleteFeedStates,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.muted },
            kind: .toggle(.global(PGAntiDeleteSettings.feedShowsMuted))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.archived",
            section: .antiDeleteFeedStates,
            order: 200,
            title: { PGStrings.AntiDelete.FeedMenu.archived },
            kind: .toggle(.global(PGAntiDeleteSettings.feedShowsArchived))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.nonContacts",
            section: .antiDeleteFeedStates,
            order: 300,
            title: { PGStrings.AntiDelete.FeedMenu.nonContacts },
            kind: .toggle(.global(PGAntiDeleteSettings.feedShowsNonContacts))
        ))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedOnly,
            screen: .tab(.antiDeleteFeedSettings),
            order: 500,
            header: { PGStrings.AntiDelete.FeedMenu.onlyHeader },
            footer: { _ in PGStrings.AntiDelete.FeedMenu.onlyFooter }
        ))
        PGMenuRegistry.register(peerList: PGMenuPeerList(
            id: "antiDelete.feedOnly",
            setting: PGAntiDeleteSettings.feedOnlyPeers,
            section: .antiDeleteFeedOnly,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.choose },
            icon: .bundle("Chat/Context Menu/AddUser"),
            pickerTitle: { PGStrings.AntiDelete.FeedMenu.onlyHeader }
        ))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedHidden,
            screen: .tab(.antiDeleteFeedSettings),
            order: 600,
            header: { PGStrings.AntiDelete.FeedMenu.hiddenHeader },
            footer: { _ in PGStrings.AntiDelete.FeedMenu.hiddenFooter }
        ))
        PGMenuRegistry.register(peerList: PGMenuPeerList(
            id: "antiDelete.feedHidden",
            setting: PGAntiDeleteSettings.feedHiddenPeers,
            section: .antiDeleteFeedHidden,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.choose },
            icon: .bundle("Chat/Context Menu/AddUser"),
            pickerTitle: { PGStrings.AntiDelete.FeedMenu.hiddenHeader }
        ))

        // MARK: Messages

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedMessages,
            screen: .tab(.antiDeleteFeedSettings),
            order: 700,
            header: { PGStrings.AntiDelete.FeedMenu.messagesHeader }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.sender",
            section: .antiDeleteFeedMessages,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.sender },
            kind: .choice(.global(PGAntiDeleteSettings.feedSender), options: PGDeletedFeedSender.allCases.map { sender in
                return PGMenuChoiceOption(value: sender.rawValue, title: { PGDeletedFeedMenu.title(sender) })
            })
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.period",
            section: .antiDeleteFeedMessages,
            order: 200,
            title: { PGStrings.AntiDelete.FeedMenu.period },
            kind: .choice(.global(PGAntiDeleteSettings.feedPeriod), options: PGDeletedFeedPeriod.allCases.map { period in
                return PGMenuChoiceOption(value: period.rawValue, title: { PGDeletedFeedMenu.title(period) })
            })
        ))
        var messageKinds: [PGMenuRow] = []
        for (index, kind) in PGDeletedFeedMessageKind.allCases.enumerated() {
            messageKinds.append(PGMenuRow(
                id: "antiDelete.feed.message.\(kind.rawValue)",
                section: .antiDeleteFeedMessages,
                order: (index + 1) * 100,
                title: { PGDeletedFeedMenu.messageTitle(kind) },
                kind: .toggle(.global(PGAntiDeleteSettings.feedShows(kind)))
            ))
        }
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.messageKinds",
            section: .antiDeleteFeedMessages,
            order: 300,
            title: { PGStrings.AntiDelete.FeedMenu.messageKinds },
            kind: .expandableList(children: messageKinds, summary: { count in
                if count.selected == count.total {
                    return PGStrings.AntiDelete.FeedMenu.everyone
                }
                return PGStrings.AntiDelete.FeedMenu.kindsShown(shown: "\(count.selected)", total: "\(count.total)")
            })
        ))

        // MARK: Order

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedOrder,
            screen: .tab(.antiDeleteFeedSettings),
            order: 800,
            header: { PGStrings.AntiDelete.FeedMenu.orderHeader },
            footer: { _ in PGStrings.AntiDelete.FeedMenu.orderFooter }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.sort",
            section: .antiDeleteFeedOrder,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.sort },
            kind: .choice(.global(PGAntiDeleteSettings.feedSort), options: PGDeletedFeedSort.allCases.map { sort in
                return PGMenuChoiceOption(value: sort.rawValue, title: { PGDeletedFeedMenu.title(sort) })
            })
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.newestFirst",
            section: .antiDeleteFeedOrder,
            order: 200,
            title: { PGStrings.AntiDelete.FeedMenu.newestFirst },
            kind: .toggle(.global(PGAntiDeleteSettings.feedNewestFirst))
        ))

        // MARK: Auto-clear

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedAutoClear,
            screen: .tab(.antiDeleteFeedSettings),
            order: 900,
            header: { PGStrings.AntiDelete.Menu.autoClear },
            footer: { _ in PGStrings.AntiDelete.Menu.autoClearFooter }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.autoClear",
            section: .antiDeleteFeedAutoClear,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.autoClear },
            icon: .bundle("Chat/Context Menu/Timer"),
            kind: .choice(.global(PGAntiDeleteSettings.autoClear), options: PGAntiDeleteRetention.allCases.map { retention in
                return PGMenuChoiceOption(value: retention.rawValue, title: { PGAntiDeleteMenu.retentionTitle(retention) })
            }),
            searchKeywords: { [PGStrings.AntiDelete.Menu.autoClear] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.clearNow",
            section: .antiDeleteFeedAutoClear,
            order: 200,
            title: { PGStrings.AntiDelete.FeedMenu.clearNow },
            icon: .bundle("Chat/Context Menu/Delete"),
            kind: .action({ context in
                context.present(pgMakeConfirmClearController(context: context.context, kind: .deleted, peerIds: nil))
            }),
            isVisible: { context in
                return PGAntiDeleteAccounts.shared.summary(account: context.context.account.id, kind: .deleted).totalCount > 0
            },
            isDestructive: true
        ))

        // MARK: Reset

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .antiDeleteFeedReset,
            screen: .tab(.antiDeleteFeedSettings),
            order: 1000,
            isVisible: { context in
                return PGAntiDeleteSettings.feedFilter(account: context.accountID).hidesAnything
            }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "antiDelete.feed.reset",
            section: .antiDeleteFeedReset,
            order: 100,
            title: { PGStrings.AntiDelete.FeedMenu.reset },
            kind: .action({ context in
                PGAntiDeleteSettings.resetFeedFilter(account: context.accountID)
            })
        ))
    }

    // MARK: Titles

    static func chatTitle(_ kind: PGDeletedFeedChatKind) -> String {
        switch kind {
        case .privateChat:
            return PGStrings.AntiDelete.History.personal
        case .group:
            return PGStrings.AntiDelete.History.groups
        case .channel:
            return PGStrings.AntiDelete.History.channels
        case .bot:
            return PGStrings.AntiDelete.History.bots
        case .secretChat:
            return PGStrings.AntiDelete.History.secret
        }
    }

    static func messageTitle(_ kind: PGDeletedFeedMessageKind) -> String {
        switch kind {
        case .text:
            return PGStrings.AntiDelete.FeedMenu.Kind.text
        case .photo:
            return PGStrings.AntiDelete.FeedMenu.Kind.photo
        case .video:
            return PGStrings.AntiDelete.FeedMenu.Kind.video
        case .round:
            return PGStrings.AntiDelete.FeedMenu.Kind.round
        case .voice:
            return PGStrings.AntiDelete.FeedMenu.Kind.voice
        case .file:
            return PGStrings.AntiDelete.FeedMenu.Kind.file
        case .sticker:
            return PGStrings.AntiDelete.FeedMenu.Kind.sticker
        case .service:
            return PGStrings.AntiDelete.FeedMenu.Kind.service
        case .other:
            return PGStrings.AntiDelete.FeedMenu.Kind.other
        }
    }

    /// The buttons under the search field.
    static func scopeTitle(_ scope: PGDeletedFeedScope) -> String {
        switch scope {
        case .photo:
            return PGStrings.AntiDelete.FeedMenu.Kind.photo
        case .video:
            return PGStrings.AntiDelete.FeedMenu.Kind.video
        case .round:
            return PGStrings.AntiDelete.FeedMenu.Kind.round
        case .voice:
            return PGStrings.AntiDelete.FeedMenu.Kind.voice
        case .file:
            return PGStrings.AntiDelete.FeedMenu.Kind.file
        case .sticker:
            return PGStrings.AntiDelete.FeedMenu.Kind.sticker
        case .link:
            return PGStrings.AntiDelete.FeedMenu.Kind.link
        case .text:
            return PGStrings.AntiDelete.FeedMenu.Kind.text
        }
    }

    private static func title(_ sender: PGDeletedFeedSender) -> String {
        switch sender {
        case .everyone:
            return PGStrings.AntiDelete.FeedMenu.everyone
        case .others:
            return PGStrings.AntiDelete.FeedMenu.others
        case .own:
            return PGStrings.AntiDelete.FeedMenu.own
        }
    }

    private static func title(_ period: PGDeletedFeedPeriod) -> String {
        switch period {
        case .all:
            return PGStrings.AntiDelete.FeedMenu.Period.all
        case .day:
            return PGStrings.AntiDelete.FeedMenu.Period.day
        case .week:
            return PGStrings.AntiDelete.FeedMenu.Period.week
        case .month:
            return PGStrings.AntiDelete.FeedMenu.Period.month
        }
    }

    private static func title(_ sort: PGDeletedFeedSort) -> String {
        switch sort {
        case .deletion:
            return PGStrings.AntiDelete.FeedMenu.Sort.deletion
        case .sent:
            return PGStrings.AntiDelete.FeedMenu.Sort.sent
        case .chat:
            return PGStrings.AntiDelete.FeedMenu.Sort.chat
        }
    }
}
