import Foundation
import TelegramPresentationData
import TelegramStringFormatting
import PGCore

/// The texts of the row and of its explanation. Month names and dates are Telegram's own formatting
/// (`stringForMonth(strings:month:ofYear:)` is what the new-chat info card shows the registration
/// month with), so they follow Telegram's language like the rest of the profile; the rest is
/// PureGram's strings. Built at display time only.
struct PGRegDateRowTexts: Equatable {
    /// «≈ март 2016».
    let value: String
    /// «8 лет 7 мес.» on the right of the label.
    let age: String
    /// What a long press copies: «≈ март 2016 · 8 лет 7 мес.».
    let copy: String
}

enum PGRegDateText {
    static func row(_ snapshot: PGRegDateSnapshot, now: Int32, strings: PresentationStrings) -> PGRegDateRowTexts {
        let value = PGRegDateText.value(PGRegDateLayout.display(snapshot.result), strings: strings)
        let age = PGRegDateText.age(PGRegDateLayout.age(snapshot.result, now: now))
        return PGRegDateRowTexts(value: value, age: age, copy: "\(value) · \(age)")
    }

    static func value(_ display: PGRegDateDisplay, strings: PresentationStrings) -> String {
        switch display {
        case let .month(year, month, approximate):
            let text = PGRegDateText.month(year: year, month: month, strings: strings)
            return approximate ? PGStrings.RegDate.Profile.approximate(date: text) : text
        case let .day(timestamp, approximate):
            let text = stringForDate(timestamp: timestamp, strings: strings)
            return approximate ? PGStrings.RegDate.Profile.approximate(date: text) : text
        case let .year(year, approximate):
            let text = "\(year)"
            return approximate ? PGStrings.RegDate.Profile.approximate(date: text) : text
        case let .monthRange(fromYear, fromMonth, toYear, toMonth):
            return PGStrings.RegDate.Profile.range(from: PGRegDateText.month(year: fromYear, month: fromMonth, strings: strings), to: PGRegDateText.month(year: toYear, month: toMonth, strings: strings))
        case let .yearRange(from, to):
            return PGStrings.RegDate.Profile.range(from: "\(from)", to: "\(to)")
        }
    }

    /// «март 2016» — the upstream formatter (month 0…11, year since 1900).
    static func month(year: Int, month: Int, strings: PresentationStrings) -> String {
        return stringForMonth(strings: strings, month: Int32(max(1, min(12, month)) - 1), ofYear: Int32(year - 1900))
    }

    static func age(_ age: PGRegDateAge) -> String {
        let text: String
        if age.years == 0 && age.months == 0 {
            text = PGStrings.RegDate.Age.lessThanMonth
        } else if age.years > 0 && age.months > 0 && !age.yearsOnly {
            text = PGStrings.RegDate.Age.yearsMonths(years: PGStrings.RegDate.Age.years(count: age.years), months: PGStrings.RegDate.Age.months(count: age.months))
        } else if age.years > 0 {
            text = PGStrings.RegDate.Age.years(count: age.years)
        } else {
            text = PGStrings.RegDate.Age.months(count: age.months)
        }
        return age.approximate ? PGStrings.RegDate.Age.approximate(age: text) : text
    }
}
