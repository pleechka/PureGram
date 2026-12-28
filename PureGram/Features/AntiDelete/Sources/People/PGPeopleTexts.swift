import Foundation
import TelegramPresentationData
import PGCore
import PGFeaturesShared

/// What a change looks like in a list: «Имя: Аня → Анна».
func pgPersonChangeText(_ change: PGPersonChange) -> String {
    func value(_ value: String) -> String {
        return pgPersonValue(value, kind: change.kind)
    }
    switch change.kind {
    case .name:
        return PGStrings.People.Change.name(old: value(change.old), new: value(change.new))
    case .username:
        return PGStrings.People.Change.username(old: value(change.old), new: value(change.new))
    case .phone:
        return PGStrings.People.Change.phone(old: value(change.old), new: value(change.new))
    case .photo:
        return change.new.isEmpty ? PGStrings.People.Change.photoRemoved : PGStrings.People.Change.photo
    }
}

func pgPersonValue(_ value: String, kind: PGPersonChangeKind) -> String {
    if value.isEmpty {
        return PGStrings.People.Change.none
    }
    switch kind {
    case .username:
        return "@" + value
    case .phone:
        return value.hasPrefix("+") ? value : "+" + value
    case .name, .photo:
        return value
    }
}
