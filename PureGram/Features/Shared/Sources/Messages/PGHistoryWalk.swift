import Foundation
import SwiftSignalKit
import Postbox
import TelegramCore

/// Walks a chat from new messages to old ones; holes are loaded from the server on the way.
public final class PGHistoryWalk {
    public enum State: Equatable {
        case running
        case paused
        case failed
        case finished
    }

    private struct Window {
        let messages: [Message]
        let reachedEnd: Bool
    }

    private static let windowSize = 200
    private static let windowTimeout: Double = 60.0
    private static let attempts = 3

    private let postbox: Postbox
    private let peerId: PeerId
    private let threadId: Int64?
    private let tag: MessageTags?
    private let since: Int32?
    /// On `queue`: messages newest first; false stops the walk.
    private let received: ([Message]) -> Bool
    private let stateUpdated: (State) -> Void

    public let queue: Queue
    private let disposable = MetaDisposable()
    private var position: MessageIndex?
    private var state: State = .paused

    public init(postbox: Postbox, peerId: PeerId, threadId: Int64? = nil, tag: MessageTags? = nil, from position: MessageIndex? = nil, since: Int32? = nil, received: @escaping ([Message]) -> Bool, stateUpdated: @escaping (State) -> Void) {
        self.postbox = postbox
        self.peerId = peerId
        self.threadId = threadId
        self.tag = tag
        self.position = position
        self.since = since
        self.received = received
        self.stateUpdated = stateUpdated
        self.queue = Queue(name: "PGHistoryWalk", qos: .userInitiated)
    }

    deinit {
        self.disposable.dispose()
    }

    public func start() {
        self.queue.async { [weak self] in
            guard let self, self.state == .paused || self.state == .failed else {
                return
            }
            self.update(.running)
            self.next(attempt: 1)
        }
    }

    public func pause() {
        self.queue.async { [weak self] in
            guard let self, self.state == .running else {
                return
            }
            self.disposable.set(nil)
            self.update(.paused)
        }
    }

    private func update(_ state: State) {
        self.state = state
        self.stateUpdated(state)
    }

    private func next(attempt: Int) {
        self.disposable.set((self.window(before: self.position)
        |> map { window -> Window? in
            return window
        }
        |> timeout(PGHistoryWalk.windowTimeout, queue: self.queue, alternate: .single(nil))
        |> deliverOn(self.queue)).start(next: { [weak self] window in
            guard let self, self.state == .running else {
                return
            }
            guard let window else {
                if attempt < PGHistoryWalk.attempts {
                    self.next(attempt: attempt + 1)
                } else {
                    self.update(.failed)
                }
                return
            }
            var messages = window.messages
            var isLast = window.reachedEnd || messages.isEmpty
            if let since = self.since, let index = messages.firstIndex(where: { $0.timestamp < since }) {
                messages.removeSubrange(index...)
                isLast = true
            }
            self.position = window.messages.last?.index ?? self.position
            if !self.received(messages) {
                isLast = true
            }
            if isLast {
                self.update(.finished)
            } else {
                self.next(attempt: 1)
            }
        }))
    }

    private func window(before: MessageIndex?) -> Signal<Window, NoError> {
        let anchor: HistoryViewInputAnchor = before.map { HistoryViewInputAnchor.index($0) } ?? HistoryViewInputAnchor.upperBound
        return self.postbox.aroundMessageHistoryViewForLocation(
            .peer(peerId: self.peerId, threadId: self.threadId),
            anchor: anchor,
            ignoreMessagesInTimestampRange: nil,
            ignoreMessageIds: Set(),
            count: PGHistoryWalk.windowSize,
            fixedCombinedReadStates: nil,
            topTaggedMessageIdNamespaces: Set(),
            tag: self.tag.map { HistoryViewInputTag.tag($0) },
            appendMessagesFromTheSameGroup: false,
            namespaces: .not(Namespaces.Message.allNonRegular),
            orderStatistics: []
        )
        |> mapToSignal { view, _, _ -> Signal<Window, NoError> in
            var messages: [Message] = []
            for entry in view.entries.reversed() {
                if let before, entry.index >= before {
                    continue
                }
                messages.append(entry.message)
            }
            let reachedEnd = view.earlierId == nil && !view.holeEarlier
            if !messages.isEmpty || (reachedEnd && !view.isLoading) {
                return .single(Window(messages: messages, reachedEnd: reachedEnd))
            }
            return .complete()
        }
        |> take(1)
    }
}
