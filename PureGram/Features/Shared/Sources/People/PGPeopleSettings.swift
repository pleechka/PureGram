import Foundation
import PGCore

/// Settings of the contact card and of «Пока вас не было».
public enum PGPeopleSettings {
    /// Earlier names, usernames, photos and phone numbers of people are written down.
    public static let recordsHistory = PGSetting<Bool>("people.recordsHistory", default: true)
    /// The note stands in the person's profile.
    public static let showsNote = PGSetting<Bool>("people.showsNote", default: true)

    static func declare() {
        let _ = PGPeopleSettings.recordsHistory
        let _ = PGPeopleSettings.showsNote
    }
}

public enum PGAwaySettings {
    /// A notice after a long absence.
    public static let enabled = PGSetting<Bool>("away.enabled", default: true)
    /// How long the user must be away, minutes.
    public static let minimumMinutes = PGSetting<String>("away.minimumMinutes", default: "60")
    public static let minimumOptions = ["15", "60", "180", "480"]
    public static let showsDeleted = PGSetting<Bool>("away.showsDeleted", default: true)
    public static let showsEdited = PGSetting<Bool>("away.showsEdited", default: true)
    public static let showsPeople = PGSetting<Bool>("away.showsPeople", default: true)

    /// When the app went to the background; 0 = not yet.
    public static let leftAt = PGSetting<Int>("away.leftAt", default: 0, flags: [.noExport])
    /// The last absence in which something happened.
    public static let lastFrom = PGAccountSetting<Int>("away.lastFrom", default: 0, flags: [.noExport])
    public static let lastTo = PGAccountSetting<Int>("away.lastTo", default: 0, flags: [.noExport])

    public static var minimumSeconds: Int32 {
        return (Int32(PGAwaySettings.minimumMinutes.value) ?? 60) * 60
    }

    static func declare() {
        let _ = PGAwaySettings.enabled
        let _ = PGAwaySettings.minimumMinutes
        let _ = PGAwaySettings.showsDeleted
        let _ = PGAwaySettings.showsEdited
        let _ = PGAwaySettings.showsPeople
        let _ = PGAwaySettings.leftAt
        let _ = PGAwaySettings.lastFrom
        let _ = PGAwaySettings.lastTo
    }
}
