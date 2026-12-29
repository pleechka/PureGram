import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import LocalizedPeerData
import ItemListUI
import PGCore
import PGFeaturesShared

private enum PGStatisticsPeriod: String, CaseIterable {
    case week
    case month
    case year
    case all

    var title: String {
        switch self {
        case .week:
            return PGStrings.ChatTools.Statistics.periodWeek
        case .month:
            return PGStrings.ChatTools.Statistics.periodMonth
        case .year:
            return PGStrings.ChatTools.Statistics.periodYear
        case .all:
            return PGStrings.ChatTools.Statistics.periodAll
        }
    }

    var since: Int32? {
        let now = Int32(Date().timeIntervalSince1970)
        switch self {
        case .week:
            return now - 7 * 86400
        case .month:
            return now - 30 * 86400
        case .year:
            return now - 365 * 86400
        case .all:
            return nil
        }
    }
}

private struct PGStatisticsSnapshot {
    var period: PGStatisticsPeriod
    var state: PGHistoryWalk.State
    var statistics: PGChatStatistics
    var peers: [Int64: EnginePeer]
}

/// Main thread, except `Counter`, which lives on the walk's queue.
private final class PGChatStatisticsModel {
    private final class Counter {
        var statistics = PGChatStatistics()
        var peers: [Int64: EnginePeer] = [:]
        var publishedAt: Double = 0.0
    }

    private let context: AccountContext
    private let peerId: PeerId
    private var walk: PGHistoryWalk?
    private var generation = 0
    private var snapshot: PGStatisticsSnapshot
    private let promise = Promise<PGStatisticsSnapshot>()

    var signal: Signal<PGStatisticsSnapshot, NoError> {
        return self.promise.get()
    }

    init(context: AccountContext, peerId: PeerId) {
        self.context = context
        self.peerId = peerId
        self.snapshot = PGStatisticsSnapshot(period: .month, state: .running, statistics: PGChatStatistics(), peers: [:])
        self.count(.month)
    }

    func count(_ period: PGStatisticsPeriod) {
        self.walk?.pause()
        self.generation += 1
        let generation = self.generation
        let counter = Counter()
        let timeZone = TimeZone.current
        self.snapshot = PGStatisticsSnapshot(period: period, state: .running, statistics: counter.statistics, peers: [:])
        self.promise.set(.single(self.snapshot))
        let publish: (PGHistoryWalk.State?) -> Void = { [weak self] state in
            let statistics = counter.statistics
            let peers = counter.peers
            Queue.mainQueue().async {
                guard let self, self.generation == generation else {
                    return
                }
                self.snapshot.statistics = statistics
                self.snapshot.peers = peers
                if let state {
                    self.snapshot.state = state
                }
                self.promise.set(.single(self.snapshot))
            }
        }
        let walk = PGHistoryWalk(postbox: self.context.account.postbox, peerId: self.peerId, since: period.since, received: { messages in
            for message in messages {
                guard let record = PGChatStatisticsModel.record(message) else {
                    continue
                }
                counter.statistics.add(record, timeZone: timeZone)
                if let authorId = record.authorId, counter.peers[authorId] == nil, let author = message.effectiveAuthor ?? message.author {
                    counter.peers[authorId] = EnginePeer(author)
                }
            }
            let now = CFAbsoluteTimeGetCurrent()
            if now - counter.publishedAt > 0.4 {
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

    func toggle() {
        if self.snapshot.state == .running {
            self.walk?.pause()
        } else {
            self.walk?.start()
        }
    }

    private static func record(_ message: Message) -> PGChatStatisticsRecord? {
        var record = PGChatStatisticsRecord(timestamp: message.timestamp, authorId: (message.effectiveAuthor ?? message.author)?.id.toInt64(), kind: .text)
        record.characters = message.text.count
        record.isForwarded = message.forwardInfo != nil
        for media in message.media {
            if media is TelegramMediaAction {
                return nil
            } else if let image = media as? TelegramMediaImage {
                record.kind = .photo
                record.bytes = largestImageRepresentation(image.representations)?.resource.size ?? 0
            } else if let file = media as? TelegramMediaFile {
                record.bytes = file.size ?? file.resource.size ?? 0
                record.duration = file.duration.flatMap { Int($0) } ?? 0
                if file.isSticker || file.isAnimatedSticker || file.isVideoSticker {
                    record.kind = .sticker
                } else if file.isInstantVideo {
                    record.kind = .videoMessage
                } else if file.isVoice {
                    record.kind = .voiceMessage
                } else if file.isAnimated {
                    record.kind = .gif
                } else if file.isVideo {
                    record.kind = .video
                } else if file.isMusic {
                    record.kind = .music
                } else {
                    record.kind = .file
                }
            } else if media is TelegramMediaPoll {
                record.kind = .poll
            } else if media is TelegramMediaMap {
                record.kind = .location
            } else if !(media is TelegramMediaWebpage) {
                record.kind = .other
            }
        }
        if let reactions = message.reactionsAttribute, !reactions.isTags {
            record.reactions = reactions.reactions.reduce(0, { $0 + Int($1.count) })
        }
        return record
    }
}

private func pgStatisticsKindTitle(_ kind: PGChatMessageKind) -> String {
    switch kind {
    case .text:
        return PGStrings.ChatTools.Kind.text
    case .photo:
        return PGStrings.ChatTools.Kind.photo
    case .video:
        return PGStrings.ChatTools.Kind.video
    case .videoMessage:
        return PGStrings.ChatTools.Kind.videoMessage
    case .voiceMessage:
        return PGStrings.ChatTools.Kind.voiceMessage
    case .music:
        return PGStrings.ChatTools.Kind.music
    case .gif:
        return "GIF"
    case .sticker:
        return PGStrings.ChatTools.Kind.sticker
    case .file:
        return PGStrings.ChatTools.Kind.file
    case .poll:
        return PGStrings.ChatTools.Kind.poll
    case .location:
        return PGStrings.ChatTools.Kind.location
    case .other:
        return PGStrings.ChatTools.Kind.other
    }
}

func pgMakeChatStatisticsScreen(context: AccountContext, peer: EnginePeer) -> ViewController {
    let statisticsModel = PGChatStatisticsModel(context: context, peerId: peer.id)
    let model = combineLatest(queue: .mainQueue(), statisticsModel.signal, PGLocalization.shared.languageCodeSignal)
    |> map { snapshot, languageCode -> PGPEScreenModel in
        return pgStatisticsScreenModel(snapshot, languageCode: languageCode, context: context, model: statisticsModel)
    }
    return pgPEMakeListController(context: context, model: model)
}

private func pgStatisticsScreenModel(_ snapshot: PGStatisticsSnapshot, languageCode: String, context: AccountContext, model statisticsModel: PGChatStatisticsModel) -> PGPEScreenModel {
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    let format = PGChatExportFormat(languageCode: languageCode)
    let numbers = NumberFormatter()
    numbers.numberStyle = .decimal
    numbers.locale = Locale(identifier: languageCode)
    numbers.maximumFractionDigits = 1
    let number: (Int) -> String = { numbers.string(from: NSNumber(value: $0)) ?? "\($0)" }
    let statistics = snapshot.statistics
    let share: (Int) -> String = { count in
        return "\(number(count)) · \(PGChatStatistics.percent(count, of: statistics.total))%"
    }

    var model = PGPEScreenModel(title: PGStrings.ChatTools.Statistics.title)
    var periodRows: [PGPERow] = [PGPERow(id: "periodHeader", kind: .header(PGStrings.ChatTools.Statistics.period))]
    for period in PGStatisticsPeriod.allCases {
        let id = "period.\(period.rawValue)"
        periodRows.append(PGPERow(id: id, kind: .check(title: period.title, subtitle: nil, checked: snapshot.period == period)))
        model.tap[id] = {
            statisticsModel.count(period)
        }
    }
    model.sections.append(periodRows)

    var statusRows: [PGPERow] = []
    let footer: String
    switch snapshot.state {
    case .running:
        statusRows.append(PGPERow(id: "toggle", kind: .action(title: PGStrings.ChatTools.Progress.pause, destructive: false, enabled: true)))
        footer = PGStrings.ChatTools.Progress.counting(count: statistics.total)
    case .paused:
        statusRows.append(PGPERow(id: "toggle", kind: .action(title: PGStrings.ChatTools.Progress.resume, destructive: false, enabled: true)))
        footer = PGStrings.ChatTools.Progress.paused
    case .failed:
        statusRows.append(PGPERow(id: "toggle", kind: .action(title: PGStrings.ChatTools.Progress.resume, destructive: false, enabled: true)))
        footer = PGStrings.ChatTools.Progress.failed
    case .finished:
        footer = statistics.total == 0 ? PGStrings.ChatTools.Statistics.empty : ""
    }
    model.tap["toggle"] = {
        statisticsModel.toggle()
    }
    if !footer.isEmpty {
        statusRows.append(PGPERow(id: "statusFooter", kind: .footer(footer)))
    }
    if !statusRows.isEmpty {
        model.sections.append(statusRows)
    }
    if statistics.total == 0 {
        return model
    }

    var summary: [PGPERow] = [PGPERow(id: "summaryHeader", kind: .header(PGStrings.ChatTools.Statistics.summary))]
    func add(_ id: String, _ title: String, _ label: String, to rows: inout [PGPERow]) {
        rows.append(PGPERow(id: id, kind: .disclosure(title: title, label: label, icon: nil, enabled: true)))
    }
    add("total", PGStrings.ChatTools.Statistics.messages, number(statistics.total), to: &summary)
    add("average", PGStrings.ChatTools.Statistics.average, numbers.string(from: NSNumber(value: statistics.averagePerDay)) ?? "", to: &summary)
    if let first = statistics.firstTimestamp {
        add("first", PGStrings.ChatTools.Statistics.first, format.day(first), to: &summary)
    }
    add("characters", PGStrings.ChatTools.Statistics.characters, number(statistics.characters), to: &summary)
    if statistics.forwarded > 0 {
        add("forwarded", PGStrings.ChatTools.Statistics.forwarded, share(statistics.forwarded), to: &summary)
    }
    if statistics.reactions > 0 {
        add("reactions", PGStrings.ChatTools.Statistics.reactions, number(statistics.reactions), to: &summary)
    }
    if statistics.voiceSeconds > 0 {
        add("voice", PGStrings.ChatTools.Statistics.voiceTime, PGChatExportFormat.duration(statistics.voiceSeconds), to: &summary)
    }
    if statistics.videoMessageSeconds > 0 {
        add("round", PGStrings.ChatTools.Statistics.videoMessageTime, PGChatExportFormat.duration(statistics.videoMessageSeconds), to: &summary)
    }
    if statistics.bytes > 0 {
        add("bytes", PGStrings.ChatTools.Statistics.mediaSize, PGChatExportFormat.fileSize(statistics.bytes), to: &summary)
    }
    model.sections.append(summary)

    var kinds: [PGPERow] = [PGPERow(id: "kindsHeader", kind: .header(PGStrings.ChatTools.Statistics.kinds))]
    for item in statistics.sortedKinds {
        add("kind.\(item.kind.rawValue)", pgStatisticsKindTitle(item.kind), share(item.count), to: &kinds)
    }
    model.sections.append(kinds)

    let authors = statistics.topAuthors(20)
    if authors.count > 1 {
        var rows: [PGPERow] = [PGPERow(id: "authorsHeader", kind: .header(PGStrings.ChatTools.Statistics.authors))]
        for author in authors {
            let peer = snapshot.peers[author.id]
            let title = peer?.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder) ?? PGStrings.ChatTools.Statistics.unknownAuthor
            rows.append(PGPERow(id: "author.\(author.id)", kind: .peer(title: title, label: share(author.count), peer: peer)))
        }
        model.sections.append(rows)
    }

    var times: [PGPERow] = [PGPERow(id: "timesHeader", kind: .header(PGStrings.ChatTools.Statistics.times))]
    if let hour = statistics.busiestHour {
        add("hour", PGStrings.ChatTools.Statistics.busiestHour, String(format: "%02d:00–%02d:00", hour, (hour + 1) % 24), to: &times)
    }
    if let weekday = statistics.busiestWeekday {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: languageCode)
        let names = formatter.standaloneWeekdaySymbols ?? []
        let index = (weekday + 1) % 7
        if index < names.count {
            add("weekday", PGStrings.ChatTools.Statistics.busiestWeekday, names[index], to: &times)
        }
    }
    if let day = statistics.busiestDay {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: languageCode)
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateStyle = .medium
        add("day", PGStrings.ChatTools.Statistics.busiestDay, "\(formatter.string(from: Date(timeIntervalSince1970: Double(day.day) * 86400.0))) · \(number(day.count))", to: &times)
    }
    let parts: [(String, String, Range<Int>)] = [
        ("night", PGStrings.ChatTools.Statistics.night, 0 ..< 6),
        ("morning", PGStrings.ChatTools.Statistics.morning, 6 ..< 12),
        ("afternoon", PGStrings.ChatTools.Statistics.afternoon, 12 ..< 18),
        ("evening", PGStrings.ChatTools.Statistics.evening, 18 ..< 24)
    ]
    for (id, title, hours) in parts {
        add(id, title, share(statistics.hours[hours].reduce(0, +)), to: &times)
    }
    model.sections.append(times)
    return model
}
