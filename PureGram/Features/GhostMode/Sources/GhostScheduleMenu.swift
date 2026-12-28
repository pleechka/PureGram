import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import TextFormat
import AccountContext
import ChatTimerScreen
import PGCore
import PGSettingsUI
import PGFeaturesShared

extension PGMenuTabID {
    static let ghostSchedule = PGMenuTabID("ghostMode.schedule")
}

extension PGMenuSectionID {
    static let ghostScheduleTime = PGMenuSectionID("ghostMode.schedule.time")
    static let ghostScheduleFocus = PGMenuSectionID("ghostMode.schedule.focus")
    static let ghostScheduleChats = PGMenuSectionID("ghostMode.schedule.chats")
}

/// «Призрак по расписанию» of the «Приватность» category: the daily time, the Focus filter and the chats
/// ghost mode always applies to.
enum PGGhostScheduleMenu {
    static func register() {
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .ghostSchedule,
                parent: .category(.privacy),
                title: { PGStrings.GhostMode.Schedule.title },
                topView: PGMenuTopView(content: .emoji("🌙"), text: { PGStrings.GhostMode.Schedule.info }),
                searchKeywords: { [PGStrings.GhostMode.Schedule.keywords, PGStrings.GhostMode.Menu.keywordGhost] }
            ),
            linkIn: .privacyTabs,
            order: 50,
            subtitle: { PGStrings.GhostMode.Schedule.info },
            icon: .bundle("Chat/Context Menu/Timer"),
            label: { context in
                let account = context.accountID
                if !PGGhostSettings.scheduleByTime.value(for: account) {
                    return nil
                }
                return PGGhostScheduleMenu.timeText(PGGhostSettings.scheduleFrom, context: context) + " – " + PGGhostScheduleMenu.timeText(PGGhostSettings.scheduleTo, context: context)
            }
        )

        // MARK: The time

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .ghostScheduleTime,
            screen: .tab(.ghostSchedule),
            order: 300,
            header: { PGStrings.GhostMode.Schedule.timeHeader },
            footer: { _ in PGStrings.GhostMode.Schedule.timeFooter }
        ))
        let isByTime: (PGMenuContext) -> Bool = { context in
            return PGGhostSettings.scheduleByTime.value(for: context.accountID)
        }
        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.scheduleByTime",
            section: .ghostScheduleTime,
            order: 100,
            title: { PGStrings.GhostMode.Schedule.byTime },
            kind: .toggle(.account(PGGhostSettings.scheduleByTime)),
            searchKeywords: { [PGStrings.GhostMode.Schedule.keywords] }
        ))
        PGGhostScheduleMenu.registerTime(id: "ghostMode.scheduleFrom", order: 200, title: { PGStrings.GhostMode.Schedule.from }, setting: PGGhostSettings.scheduleFrom, isVisible: isByTime)
        PGGhostScheduleMenu.registerTime(id: "ghostMode.scheduleTo", order: 300, title: { PGStrings.GhostMode.Schedule.to }, setting: PGGhostSettings.scheduleTo, isVisible: isByTime)
        var days: [PGMenuRow] = []
        // The week as the user's calendar starts it.
        let firstWeekday = Calendar.current.firstWeekday
        for index in 0 ..< 7 {
            let day = (firstWeekday - 1 + index) % 7 + 1
            days.append(PGMenuRow(
                id: "ghostMode.scheduleDay.\(day)",
                section: .ghostScheduleTime,
                order: (index + 1) * 100,
                title: { PGGhostScheduleMenu.dayTitle(day) },
                kind: .toggle(.account(PGGhostSettings.scheduleDay(day)))
            ))
        }
        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.scheduleDays",
            section: .ghostScheduleTime,
            order: 400,
            title: { PGStrings.GhostMode.Schedule.days },
            kind: .expandableList(children: days, summary: { count in
                if count.selected == count.total {
                    return PGStrings.GhostMode.Schedule.everyDay
                }
                return PGStrings.GhostMode.Menu.activitiesShown(shown: "\(count.selected)", total: "\(count.total)")
            }),
            isVisible: isByTime
        ))

        // MARK: Focus

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .ghostScheduleFocus,
            screen: .tab(.ghostSchedule),
            order: 400,
            header: { PGStrings.GhostMode.Schedule.focusHeader },
            footer: { _ in PGStrings.GhostMode.Schedule.focusFooter },
            isVisible: { _ in
                // Focus filters appeared in iOS 16.
                if #available(iOS 16.0, *) {
                    return true
                } else {
                    return false
                }
            }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.scheduleByFocus",
            section: .ghostScheduleFocus,
            order: 100,
            title: { PGStrings.GhostMode.Schedule.byFocus },
            kind: .toggle(.account(PGGhostSettings.scheduleByFocus)),
            searchKeywords: { [PGStrings.GhostMode.Schedule.focusKeywords] }
        ))

        // MARK: Always, in the chosen chats

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .ghostScheduleChats,
            screen: .tab(.ghostSchedule),
            order: 500,
            header: { PGStrings.GhostMode.Schedule.chatsHeader },
            footer: { _ in PGStrings.GhostMode.Schedule.chatsFooter }
        ))
        PGMenuRegistry.register(peerList: PGMenuPeerList(
            id: "ghostMode.alwaysChats",
            setting: PGGhostSettings.alwaysChats,
            section: .ghostScheduleChats,
            order: 100,
            title: { PGStrings.GhostMode.Schedule.chooseChats },
            icon: .bundle("Chat/Context Menu/AddUser"),
            pickerTitle: { PGStrings.GhostMode.Schedule.chatsHeader }
        ))
    }

    private static func registerTime(id: String, order: Int, title: @escaping () -> String, setting: PGAccountSetting<Int>, isVisible: @escaping (PGMenuContext) -> Bool) {
        PGMenuRegistry.register(PGMenuRow(
            id: id,
            section: .ghostScheduleTime,
            order: order,
            title: title,
            icon: .bundle("Chat/Context Menu/Timer"),
            kind: .action({ context in
                let account = context.accountID
                context.present(ChatTimerScreen(
                    context: context.context,
                    configuration: ChatTimerScreen.Configuration(
                        style: .default,
                        title: { _ in title() },
                        picker: .timeOfDay,
                        currentValue: Int32(setting.value(for: account) * 60),
                        pickerValueMapping: .secondsFromMidnightGMT,
                        primaryActionTitle: { strings, _, _ in
                            return strings.Wallpaper_Set
                        }
                    ),
                    completion: { value in
                        if let value = value {
                            setting.set(Int(value) / 60, for: account)
                        }
                    }
                ))
            }),
            isVisible: isVisible,
            label: { context in
                return PGGhostScheduleMenu.timeText(setting, context: context)
            }
        ))
    }

    /// "23:00", or "11:00 PM" where the clock has 12 hours.
    private static func timeText(_ setting: PGAccountSetting<Int>, context: PGMenuContext) -> String {
        let minutes = Int32(setting.value(for: context.accountID))
        return stringForShortTimestamp(hours: minutes / 60, minutes: minutes % 60, dateTimeFormat: context.presentationData.dateTimeFormat, formatAsPlainText: true)
    }

    private static func dayTitle(_ day: Int) -> String {
        switch day {
        case 1:
            return PGStrings.GhostMode.Schedule.sunday
        case 2:
            return PGStrings.GhostMode.Schedule.monday
        case 3:
            return PGStrings.GhostMode.Schedule.tuesday
        case 4:
            return PGStrings.GhostMode.Schedule.wednesday
        case 5:
            return PGStrings.GhostMode.Schedule.thursday
        case 6:
            return PGStrings.GhostMode.Schedule.friday
        default:
            return PGStrings.GhostMode.Schedule.saturday
        }
    }
}
