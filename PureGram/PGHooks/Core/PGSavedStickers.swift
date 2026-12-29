// Compiled into TelegramCore (filegroup //PureGram/PGHooks:TelegramCoreHookSources).
import Foundation
import Postbox
import SwiftSignalKit
import PGCore

public let pgSavedStickersLimit = 1000

private let pgSavedStickersTailKey = ValueBoxKey("\(PGEarlierData.folderName).savedStickers.tail")

private struct PGSavedStickersTail: Codable {
    var ids: [Int64]
}

func pgSavedStickersTail(transaction: Transaction) -> Set<Int64> {
    return Set(transaction.getPreferencesEntry(key: pgSavedStickersTailKey)?.get(PGSavedStickersTail.self)?.ids ?? [])
}

func pgSavedStickersFromServer(_ items: [OrderedItemListEntry], transaction: Transaction) -> [OrderedItemListEntry] {
    func id(_ entry: OrderedItemListEntry) -> Int64 {
        return RecentMediaItemId(entry.id).mediaId.id
    }
    let local = transaction.getOrderedListItems(collectionId: Namespaces.OrderedItemList.CloudSavedStickers)
    let tail = pgSavedStickersTail(transaction: transaction)
    let isPremium = pgAccountPeerId(transaction: transaction).flatMap({ transaction.getPeer($0) })?.isPremium ?? false
    let appConfiguration = transaction.getPreferencesEntry(key: PreferencesKeys.appConfiguration)?.get(AppConfiguration.self) ?? .defaultValue
    let serverLimit = Int(UserLimitsConfiguration(appConfiguration: appConfiguration, isPremium: isPremium).maxFavedStickerCount)

    var entries: [Int64: OrderedItemListEntry] = [:]
    for entry in local + items {
        entries[id(entry)] = entry
    }
    let result = PGSavedStickersModel.merge(server: items.map(id), local: local.map(id), tail: tail, serverLimit: serverLimit)
    if Set(result.tail) != tail {
        transaction.setPreferencesEntry(key: pgSavedStickersTailKey, value: PreferencesEntry(PGSavedStickersTail(ids: result.tail)))
    }
    return result.list.compactMap { entries[$0] }
}

/// The server does not renew the file of a sticker it no longer keeps as a favourite; its set does.
func pgKeptStickerPack(postbox: Postbox, media: Media) -> Signal<StickerPackReference?, NoError> {
    return postbox.transaction { transaction -> StickerPackReference? in
        guard let file = media as? TelegramMediaFile, pgSavedStickersTail(transaction: transaction).contains(file.fileId.id) else {
            return nil
        }
        for attribute in file.attributes {
            if case let .Sticker(_, packReference, _) = attribute {
                return packReference
            }
        }
        return nil
    }
}
