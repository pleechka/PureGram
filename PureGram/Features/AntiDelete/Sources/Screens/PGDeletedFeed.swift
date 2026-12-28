import Foundation
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared

// «Удалённые сообщения»: the kept deleted messages of all chats in one chat screen, drawn by
// Telegram's own bubbles (text, photos, videos, round videos, voice, files, view-once media) with the
// usual mark of a deleted message and the chat's name over them. Which messages those are comes from
// the anti-delete index; the messages themselves are the ones in Postbox, so edits and removals show
// up at once. What is shown and in which order is `PGDeletedFeedFilter` (PureGram's settings).

/// What the filters and the search need to know about a message, read once.
private struct PGDeletedFeedMessageInfo {
    let sentAt: Int32
    let kind: PGDeletedFeedMessageKind
    let hasLink: Bool
    /// Folded text, file name, author and chat: what the search looks in.
    let searchText: String

    init(_ message: Message) {
        self.sentAt = message.timestamp
        self.kind = PGDeletedFeedMessageInfo.kind(of: message)

        var texts = [message.pgEffectiveText.text]
        var hasLink = false
        for media in message.media {
            if let webpage = media as? TelegramMediaWebpage, case let .Loaded(content) = webpage.content {
                hasLink = true
                texts.append(content.title ?? "")
            } else if let file = media as? TelegramMediaFile {
                texts.append(file.fileName ?? "")
                for attribute in file.attributes {
                    if case let .Audio(_, _, title, performer, _) = attribute {
                        texts.append(title ?? "")
                        texts.append(performer ?? "")
                    }
                }
            } else if let contact = media as? TelegramMediaContact {
                texts.append(contact.firstName)
                texts.append(contact.lastName)
                texts.append(contact.phoneNumber)
            } else if let poll = media as? TelegramMediaPoll {
                texts.append(poll.text)
            }
        }
        for attribute in message.attributes {
            guard let attribute = attribute as? TextEntitiesMessageAttribute else {
                continue
            }
            for entity in attribute.entities {
                switch entity.type {
                case .Url, .TextUrl:
                    hasLink = true
                default:
                    break
                }
            }
        }
        self.hasLink = hasLink

        func append(_ peer: Peer?) {
            guard let peer else {
                return
            }
            let peerValue = EnginePeer(peer)
            texts.append(peerValue.debugDisplayTitle)
            if let addressName = peerValue.addressName {
                texts.append("@" + addressName)
            }
        }
        append(message.author)
        if let chat = message.peers[message.id.peerId] {
            if let secretChat = chat as? TelegramSecretChat {
                append(message.peers[secretChat.regularPeerId])
            } else if chat.id != message.author?.id {
                append(chat)
            }
        }
        append(message.forwardInfo?.author)
        self.searchText = pgDeletedFeedFolded(texts.filter { !$0.isEmpty }.joined(separator: "\n"))
    }

    private static func kind(of message: Message) -> PGDeletedFeedMessageKind {
        for media in message.media {
            if media is TelegramMediaAction {
                return .service
            }
            if media is TelegramMediaImage {
                return .photo
            }
            if let file = media as? TelegramMediaFile {
                if file.isInstantVideo {
                    return .round
                } else if file.isVoice {
                    return .voice
                } else if file.isSticker || file.isAnimatedSticker || file.isVideoSticker || file.isAnimated {
                    return .sticker
                } else if file.isVideo {
                    return .video
                }
                return .file
            }
            if media is TelegramMediaWebpage {
                continue
            }
            return .other
        }
        return .text
    }
}

func pgGlobalNotificationSettings(_ transaction: Transaction) -> GlobalNotificationSettings {
    return transaction.getPreferencesEntry(key: PreferencesKeys.globalNotifications)?.get(GlobalNotificationSettings.self) ?? GlobalNotificationSettings.defaultSettings
}

/// What `PGDeletedFeedFilter` needs to know about a chat.
func pgDeletedFeedChat(_ transaction: Transaction, peerId: PeerId, globalSettings: GlobalNotificationSettings) -> PGDeletedFeedChat {
    let peer = transaction.getPeer(peerId)
    var kind: PGDeletedFeedChatKind = .group
    var person: PeerId?
    var defaultSettings = globalSettings.effective.groupChats
    if let user = peer as? TelegramUser {
        kind = user.botInfo != nil ? .bot : .privateChat
        defaultSettings = globalSettings.effective.privateChats
    } else if let secretChat = peer as? TelegramSecretChat {
        kind = .secretChat
        person = secretChat.regularPeerId
        defaultSettings = globalSettings.effective.privateChats
    } else if let channel = peer as? TelegramChannel, case .broadcast = channel.info {
        kind = .channel
        defaultSettings = globalSettings.effective.channels
    }
    let notificationSettings = transaction.getPeerNotificationSettings(id: person ?? peerId)
    let isMuted = notificationSettings?.isRemovedFromTotalUnreadCount(default: !defaultSettings.enabled) ?? !defaultSettings.enabled
    return PGDeletedFeedChat(
        peer: peerId.pgKey,
        person: person?.pgKey,
        kind: kind,
        isMuted: isMuted,
        isArchived: transaction.getPeerChatListIndex(peerId)?.0 == Namespaces.PeerGroup.archive,
        isContact: transaction.isPeerContact(peerId: person ?? peerId)
    )
}

/// Contents of the feed screen. The base kind is Telegram's merged list (`.hashTagSearch`);
/// `PGFeedChatContents` adds what a screen of its own needs.
final class PGDeletedFeedContents: PGFeedChatContents {
    /// What the screen asks for: the settings, the search and how much of the list.
    private struct Request: Equatable {
        var filter: PGDeletedFeedFilter
        var retention: PGAntiDeleteRetention
        var search: Search
        var limit: Int
    }

    private struct Search: Equatable {
        /// The search field is on screen, maybe still empty: the number of messages is shown under the list.
        var isOpen: Bool
        var query: PGDeletedFeedQuery?
    }

    private struct Item {
        let id: MessageId
        let deletedAt: Int32
        /// The last deletion in the chat.
        let chatTime: Int32
    }

    private struct Selection {
        let request: Request
        let items: [Item]
        let totalCount: Int
        let readStates: [PeerId: CombinedPeerReadState]

        var hasMore: Bool {
            return self.totalCount > self.items.count
        }
    }

    private final class Impl {
        private static let pageSize = 100
        /// Messages read in one transaction while the filters or the search look at them.
        private static let scanSize = 200

        private let queue: Queue
        private let context: AccountContext
        private let search = ValuePromise<Search>(Search(isOpen: false, query: nil), ignoreRepeated: true)
        private let limit: ValuePromise<Int>
        private var requestedLimit = Impl.pageSize
        private var shown: Request?
        private var hasMore = false
        private var restoredPeers = Set<PeerId>()
        private let disposable = MetaDisposable()
        private let maintenanceDisposable = MetaDisposable()

        private(set) var view: EngineRawMessageHistoryView?
        let viewStream = ValuePipe<(EngineRawMessageHistoryView, EngineViewUpdateType)>()
        /// The messages on screen and how many there are in all, after every change (on `queue`).
        var updated: (([Message], Int) -> Void)?

        init(queue: Queue, context: AccountContext) {
            self.queue = queue
            self.context = context
            self.limit = ValuePromise<Int>(Impl.pageSize, ignoreRepeated: true)

            let postbox = context.account.postbox
            let account = context.account.id.pg
            let infos = Atomic<[MessageId: PGDeletedFeedMessageInfo]>(value: [:])

            let settings = PGSettingsStore.shared.revision
            |> map { _ -> Request in
                return Request(filter: PGAntiDeleteSettings.feedFilter(account: account), retention: PGAntiDeleteRetention(settingValue: PGAntiDeleteSettings.autoClear.value), search: Search(isOpen: false, query: nil), limit: 0)
            }
            |> distinctUntilChanged

            let page = combineLatest(queue: queue, PGAntiDeleteIndexStore.summarySignal(postbox: postbox, kind: .deleted), settings, self.search.get(), self.limit.get())
            |> mapToSignal { summary, settings, search, limit -> Signal<Selection, NoError> in
                var request = settings
                request.search = search
                request.limit = limit
                return Impl.select(postbox: postbox, account: account, summary: summary, request: request, infos: infos)
            }
            |> mapToSignal { selection -> Signal<(Selection, [Message]), NoError> in
                let key = PostboxViewKey.messages(Set(selection.items.map { $0.id }))
                return postbox.combinedView(keys: [key])
                |> map { views -> (Selection, [Message]) in
                    guard let view = views.views[key] as? MessagesView else {
                        return (selection, [])
                    }
                    return (selection, Array(view.messages.values))
                }
            }
            self.disposable.set((page
            |> deliverOn(queue)).start(next: { [weak self] selection, messages in
                self?.apply(selection, messages: messages)
            }))

            self.clean()
        }

        deinit {
            self.disposable.dispose()
            self.maintenanceDisposable.dispose()
        }

        // MARK: What is shown

        /// The part of the list nearest to the bottom of the screen: `request.limit` messages. Chats the user
        /// locked (a chat passcode, the secret folder) stay out: the feed must not show what those hide.
        private static func select(postbox: Postbox, account: PGAccountID, summary: PGAntiDeleteSummary, request: Request, infos: Atomic<[MessageId: PGDeletedFeedMessageInfo]>) -> Signal<Selection, NoError> {
            let filter = request.filter
            // The newest deletions over a few recent chats need neither every log nor the messages.
            let isPlain = filter.sort == .deletion && filter.newestFirst && !filter.looksAtMessages && !request.search.isOpen
            return postbox.transaction { transaction -> (items: [Item], total: Int) in
                return Impl.items(transaction, account: account, summary: summary, request: request, stopsEarly: isPlain)
            }
            |> mapToSignal { found -> Signal<Selection, NoError> in
                if isPlain {
                    return Impl.finish(postbox: postbox, request: request, items: Array(found.items.prefix(request.limit)), totalCount: found.total)
                }
                let missing: [MessageId] = infos.with { infos -> [MessageId] in
                    return found.items.compactMap { infos[$0.id] == nil ? $0.id : nil }
                }
                var scan: Signal<Never, NoError> = .complete()
                for start in stride(from: 0, to: missing.count, by: Impl.scanSize) {
                    let part = Array(missing[start ..< min(missing.count, start + Impl.scanSize)])
                    scan = scan |> then(postbox.transaction { transaction -> Void in
                        var read: [MessageId: PGDeletedFeedMessageInfo] = [:]
                        for id in part {
                            if let message = transaction.getMessage(id) {
                                read[id] = PGDeletedFeedMessageInfo(message)
                            }
                        }
                        let _ = infos.modify { infos in
                            return infos.merging(read, uniquingKeysWith: { _, new in new })
                        }
                    }
                    |> ignoreValues)
                }
                let selection = Signal<Selection, NoError> { subscriber in
                    let ordered = infos.with { infos -> [Item] in
                        var ordered: [(key: Int64, item: Item)] = []
                        for item in found.items {
                            guard let info = infos[item.id], filter.messageKinds.contains(info.kind) else {
                                continue
                            }
                            if let query = request.search.query, !query.matches(text: info.searchText, kind: info.kind, hasLink: info.hasLink, sentAt: info.sentAt, deletedAt: item.deletedAt) {
                                continue
                            }
                            ordered.append((filter.orderKey(deletedAt: item.deletedAt, sentAt: info.sentAt, chatTime: item.chatTime), item))
                        }
                        ordered.sort(by: { lhs, rhs in
                            if lhs.key != rhs.key {
                                return lhs.key > rhs.key
                            }
                            return lhs.item.id > rhs.item.id
                        })
                        return ordered.map { $0.item }
                    }
                    return Impl.finish(postbox: postbox, request: request, items: Array(ordered.prefix(request.limit)), totalCount: ordered.count).start(next: subscriber.putNext, completed: subscriber.putCompletion)
                }
                return (scan |> map { _ -> Selection in }) |> then(selection)
            }
        }

        private static func finish(postbox: Postbox, request: Request, items: [Item], totalCount: Int) -> Signal<Selection, NoError> {
            return postbox.transaction { transaction -> Selection in
                var readStates: [PeerId: CombinedPeerReadState] = [:]
                for peerId in Set(items.map { $0.id.peerId }) {
                    readStates[peerId] = transaction.getCombinedPeerReadState(peerId)
                }
                return Selection(request: request, items: items, totalCount: totalCount, readStates: readStates)
            }
        }

        /// The entries of the index the filters let through, the newest deletions first. With `stopsEarly` no
        /// more chats are read than the page needs, and the total only says whether there is more.
        private static func items(_ transaction: Transaction, account: PGAccountID, summary: PGAntiDeleteSummary, request: Request, stopsEarly: Bool) -> (items: [Item], total: Int) {
            let filter = request.filter
            let now = Int32(Date().timeIntervalSince1970)
            // What the auto-clear is about to delete is not shown any more.
            let cutoff = request.retention.cutoff(now: now) ?? 0
            let globalSettings = pgGlobalNotificationSettings(transaction)

            var items: [Item] = []
            var total = 0
            for (key, peerSummary) in summary.sortedPeers {
                // Chats come newest first: nothing in this one or after it can enter a full page.
                if stopsEarly && items.count > request.limit && peerSummary.lastTime < items[request.limit].deletedAt {
                    total += 1
                    break
                }
                let peerId = PeerId(pgKey: key)
                if PGChatProtection.isProtected(account: account, peerId: peerId) {
                    continue
                }
                if !filter.allows(pgDeletedFeedChat(transaction, peerId: peerId, globalSettings: globalSettings)) {
                    continue
                }
                let log = PGAntiDeleteIndexStore.readLog(transaction, kind: .deleted, peerId: peerId)
                var chatTime: Int32?
                var taken = 0
                for entry in log.entries.reversed() where !entry.isArchiveOnly {
                    if entry.time < cutoff {
                        break
                    }
                    if !filter.allows(deletedAt: entry.time, isOutgoing: entry.isOutgoing, now: now) {
                        continue
                    }
                    items.append(Item(id: MessageId(peerId: peerId, namespace: entry.namespace, id: entry.id), deletedAt: entry.time, chatTime: chatTime ?? entry.time))
                    if chatTime == nil {
                        chatTime = entry.time
                    }
                    total += 1
                    taken += 1
                    if stopsEarly && taken > request.limit {
                        break
                    }
                }
                if stopsEarly {
                    items.sort(by: { $0.deletedAt > $1.deletedAt })
                    if items.count > request.limit + 1 {
                        items.removeLast(items.count - request.limit - 1)
                    }
                }
            }
            return (items, total)
        }

        private func apply(_ selection: Selection, messages: [Message]) {
            let request = selection.request
            var items: [MessageId: Item] = [:]
            for item in selection.items {
                items[item.id] = item
            }
            let ordered = messages.compactMap { message -> Message? in
                guard let item = items[message.id] else {
                    return nil
                }
                let sortsByDeletion = request.filter.sort == .deletion
                return message.withUpdatedAttributes(message.attributes + [PGFeedMessageAttribute(
                    order: request.filter.orderKey(deletedAt: item.deletedAt, sentAt: message.timestamp, chatTime: item.chatTime),
                    sectionTime: sortsByDeletion ? item.deletedAt : message.timestamp,
                    statusTime: sortsByDeletion ? item.deletedAt : nil
                )])
            }.sorted(by: pgFeedMessageIsOrderedBefore)

            var entries: [EngineRawMessageHistoryEntry] = []
            for message in ordered {
                let isRead = selection.readStates[message.id.peerId]?.isOutgoingMessageIndexRead(message.index) ?? false
                entries.append(EngineRawMessageHistoryEntry(message: message, isRead: isRead, location: nil, monthLocation: nil, attributes: EngineRawMutableMessageHistoryEntryAttributes(authorIsContact: false)))
            }
            // Another filter, order or search is another list; a longer page of the same one only grows.
            var samePage = self.shown
            samePage?.limit = request.limit
            samePage?.search.isOpen = request.search.isOpen
            let updateType: EngineViewUpdateType
            if samePage != request {
                updateType = .Initial
            } else if self.shown != request {
                updateType = .FillHole
            } else {
                updateType = .Generic
            }
            self.shown = request
            self.hasMore = selection.hasMore

            let view = EngineRawMessageHistoryView(tag: nil, namespaces: .all, entries: entries, holeEarlier: selection.hasMore, holeLater: false, isLoading: false)
            self.view = view
            self.updated?(ordered, selection.totalCount)
            self.viewStream.putNext((view, updateType))

            self.restoreMedia(of: Set(messages.map { $0.id.peerId }))
        }

        func loadMore() {
            // One page at a time: the scroll position asks again until the last one is on screen.
            if !self.hasMore || self.requestedLimit != self.shown?.limit {
                return
            }
            self.requestedLimit += Impl.pageSize
            self.limit.set(self.requestedLimit)
        }

        func update(search: Search) {
            if search.query != self.shown?.search.query {
                self.requestedLimit = Impl.pageSize
                self.limit.set(self.requestedLimit)
            }
            self.search.set(search)
        }

        // MARK: Upkeep

        /// Archived media of the shown chats go back into the cache if it lost them (a chat screen
        /// does it for its own chat when it opens).
        private func restoreMedia(of peerIds: Set<PeerId>) {
            let peerIds = peerIds.subtracting(self.restoredPeers)
            if peerIds.isEmpty {
                return
            }
            self.restoredPeers.formUnion(peerIds)
            guard let basePath = PGAntiDeleteAccounts.shared.basePath(for: self.context.account.id) else {
                return
            }
            for peerId in peerIds {
                PGAntiDeleteMediaArchive.restore(postbox: self.context.account.postbox, basePath: basePath, peerId: peerId, completion: { restored in
                    if !restored.isEmpty {
                        Queue.mainQueue().async {
                            PGMessageDecorationHooks.redraw(messageIds: restored)
                        }
                    }
                })
            }
        }

        /// The auto-clear runs when the screen opens too. Then the entries whose messages are gone (a chat was
        /// deleted, a message was removed by hand) leave the index, as when «История» opens: they would only
        /// take places on the page.
        private func clean() {
            let postbox = self.context.account.postbox
            let accountId = self.context.account.id
            self.maintenanceDisposable.set((PGAntiDeleteOperations.pruneAllAccounts()
            |> map { _ -> [PeerId] in }
            |> then(postbox.transaction { transaction -> [PeerId] in
                return PGAntiDeleteIndexStore.readSummary(transaction, kind: .deleted).peers.keys.map { PeerId(pgKey: $0) }
            })
            |> mapToSignal { peerIds -> Signal<Never, NoError> in
                var signal: Signal<Never, NoError> = .complete()
                for peerId in peerIds {
                    signal = signal |> then(PGAntiDeleteOperations.reconcile(postbox: postbox, accountId: accountId, kind: .deleted, peerId: peerId))
                }
                return signal
            }).start())
        }
    }

    let kind: ChatCustomContentsKind = .hashTagSearch(publicPosts: false)

    private let context: AccountContext
    private let impl: QueueLocalObject<Impl>
    /// nil while the search is closed.
    private var searchText: String?
    private var searchScope: PGDeletedFeedScope?

    init(context: AccountContext) {
        self.context = context
        let queue = Queue()
        self.impl = QueueLocalObject(queue: queue, generate: {
            return Impl(queue: queue, context: context)
        })
        self.impl.with { [weak self] impl in
            impl.updated = { [weak self] messages, totalCount in
                Queue.mainQueue().async { [weak self] in
                    self?.reportFound(messages, totalCount: totalCount)
                }
            }
        }
    }

    var historyView: Signal<(EngineRawMessageHistoryView, EngineViewUpdateType), NoError> {
        return self.impl.signalWith({ impl, subscriber in
            if let view = impl.view {
                subscriber.putNext((view, .Initial))
            }
            return impl.viewStream.signal().start(next: subscriber.putNext)
        })
    }

    var messageLimit: Int? {
        return nil
    }

    var feedTitle: String {
        return PGStrings.AntiDelete.Feed.title
    }

    var feedEmptyTitle: String {
        if self.isSearching {
            return PGStrings.AntiDelete.Feed.nothingFoundTitle
        }
        return self.hasHiddenMessages ? PGStrings.AntiDelete.Feed.allHiddenTitle : PGStrings.AntiDelete.Feed.emptyTitle
    }

    var feedEmptyText: String {
        if self.isSearching {
            return PGStrings.AntiDelete.Feed.nothingFoundText
        }
        if self.hasHiddenMessages {
            return PGStrings.AntiDelete.Feed.allHiddenText
        }
        if PGAntiDeleteSettings.enabled.value || PGAntiDeleteSettings.keepOwn.value || PGAntiDeleteSettings.keepSelfDestructing.value {
            return PGStrings.AntiDelete.Feed.emptyText
        }
        return PGStrings.AntiDelete.Feed.emptyTextOff
    }

    private var isSearching: Bool {
        return !(self.searchText ?? "").isEmpty || self.searchScope != nil
    }

    /// There are deleted messages, but the filters leave none of them.
    private var hasHiddenMessages: Bool {
        return PGAntiDeleteSettings.feedFilter(account: self.context.account.id.pg).hidesAnything && PGAntiDeleteAccounts.shared.summary(account: self.context.account.id, kind: .deleted).totalCount > 0
    }

    func loadMore() {
        self.impl.with { impl in
            impl.loadMore()
        }
    }

    func deleteMessages(ids: [EngineMessage.Id]) {
        let _ = PGAntiDeleteOperations.deleteKept(postbox: self.context.account.postbox, accountId: self.context.account.id, messageIds: ids).start()
    }

    func openFeedSettings(push: @escaping (ViewController) -> Void) {
        pgOpenMenuTab(.antiDeleteFeedSettings, context: self.context, push: push)
    }

    // MARK: Search

    var hashtagSearchResultsUpdate: ((SearchMessagesResult, SearchMessagesState)) -> Void = { _ in }

    var feedSearchScopes: [PGFeedSearchScope] {
        return PGDeletedFeedScope.allCases.map { scope in
            return PGFeedSearchScope(id: scope.rawValue, title: PGDeletedFeedMenu.scopeTitle(scope))
        }
    }

    var feedSearchScope: String? {
        get {
            return self.searchScope?.rawValue
        }
        set {
            let scope = newValue.flatMap { PGDeletedFeedScope(rawValue: $0) }
            if self.searchScope != scope {
                self.searchScope = scope
                self.updateQuery()
            }
        }
    }

    func feedSearch(query: String?) {
        if self.searchText == query {
            return
        }
        self.searchText = query
        if query == nil {
            self.searchScope = nil
        }
        self.updateQuery()
    }

    private func updateQuery() {
        let strings = self.context.sharedContext.currentPresentationData.with { $0 }.strings
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: strings.baseLanguageCode)
        let dates = PGDeletedFeedDates(calendar: calendar, today: strings.Weekday_Today, yesterday: strings.Weekday_Yesterday, now: Date())
        let search = Search(isOpen: self.searchText != nil, query: self.searchText.flatMap { PGDeletedFeedQuery(text: $0, scope: self.searchScope, dates: dates) })
        self.impl.with { impl in
            impl.update(search: search)
        }
    }

    /// The number of the found messages under the list, the list view and the highlighted words.
    private func reportFound(_ messages: [Message], totalCount: Int) {
        if self.searchText == nil {
            return
        }
        self.hashtagSearchResultsUpdate((SearchMessagesResult(messages: messages.reversed(), readStates: [:], threadInfo: [:], totalCount: Int32(clamping: totalCount), completed: messages.count >= totalCount), SearchMessagesState.pgLocal))
    }

    // MARK: Not a chat to write in

    func hashtagSearchUpdate(query: String) {
    }

    func enqueueMessages(messages: [EnqueueMessage]) {
    }

    func editMessage(id: EngineMessage.Id, text: String, media: RequestEditMessageMedia, entities: TextEntitiesMessageAttribute?, webpagePreviewAttribute: WebpagePreviewMessageAttribute?, disableUrlPreview: Bool) {
    }

    func quickReplyUpdateShortcut(value: String) {
    }

    func businessLinkUpdate(message: String, entities: [MessageTextEntity], title: String?) {
    }
}

func pgMakeDeletedFeedController(context: AccountContext) -> ViewController {
    return context.sharedContext.makeChatController(
        context: context,
        chatLocation: .customChatContents,
        subject: .customChatContents(contents: PGDeletedFeedContents(context: context)),
        botStart: nil,
        mode: .standard(.default),
        params: nil
    )
}
