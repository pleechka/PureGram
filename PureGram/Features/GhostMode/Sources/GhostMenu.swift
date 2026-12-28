import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import PresentationDataUtils
import AlertUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

extension PGMenuTabID {
    static let ghostActivities = PGMenuTabID("ghostMode.activities")
}

extension PGMenuSectionID {
    static let ghostActivitiesMain = PGMenuSectionID("ghostMode.activities.main")
    static let ghostExceptionTypes = PGMenuSectionID("ghostMode.exceptions.types")
}

/// Rows of the «Приватность» category (PLAN §2.1): preview, the ghost-mode group and its rows, the
/// exceptions and send-delay tabs, «Следы»; plus «Скрыть сообщения заблокированных» in the
/// «Сообщения › Чаты» section where PLAN §2.2 puts it.
enum PGGhostMenu {
    static func register() {
        PGGhostPreview.register()
        PGGhostMenu.registerGhostSection()
        PGGhostMenu.registerActivitiesTab()
        PGGhostScheduleMenu.register()
        PGGhostMenu.registerExceptionsTab()
        PGGhostMenu.registerSendDelayTab()
        PGGhostMenu.registerTraces()
        PGGhostMenu.registerChatsSection()
    }

    // MARK: Ghost mode

    private static func registerGhostSection() {
        let section = PGMenuSectionID.privacyGhostMode

        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.group",
            section: section,
            order: 100,
            title: { PGStrings.GhostMode.Menu.group },
            subtitle: { PGStrings.GhostMode.Menu.groupInfo },
            kind: .expandableGroup(master: .account(PGGhostSettings.isEnabled), children: [
                PGMenuRow(id: "ghostMode.hideReadReceipts", section: section, order: 100, title: { PGStrings.GhostMode.Menu.hideReadReceipts }, subtitle: { PGStrings.GhostMode.Menu.hideReadReceiptsInfo }, kind: .toggle(.account(PGGhostSettings.hideReadReceipts)), searchKeywords: { [PGStrings.GhostMode.Menu.keywordRead] }),
                PGMenuRow(id: "ghostMode.hideStoryViews", section: section, order: 200, title: { PGStrings.GhostMode.Menu.hideStoryViews }, subtitle: { PGStrings.GhostMode.Menu.hideStoryViewsInfo }, kind: .toggle(.account(PGGhostSettings.hideStoryViews)), searchKeywords: { [PGStrings.GhostMode.Menu.keywordStories] }),
                PGMenuRow(id: "ghostMode.hideOnline", section: section, order: 300, title: { PGStrings.GhostMode.Menu.hideOnline }, subtitle: { PGStrings.GhostMode.Menu.hideOnlineInfo }, kind: .toggle(.account(PGGhostSettings.hideOnline)), searchKeywords: { [PGStrings.GhostMode.Menu.keywordOnline] }),
                PGMenuRow(id: "ghostMode.hideTyping", section: section, order: 400, title: { PGStrings.GhostMode.Menu.hideTyping }, subtitle: { PGStrings.GhostMode.Menu.hideTypingInfo }, kind: .toggle(.account(PGGhostSettings.hideTyping)), searchKeywords: { [PGStrings.GhostMode.Menu.keywordTyping] })
            ]),
            searchKeywords: { [PGStrings.GhostMode.Menu.keywordGhost] }
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.showsInSettings",
            section: section,
            order: 200,
            title: { PGStrings.GhostMode.Menu.showInSettings },
            subtitle: { PGStrings.GhostMode.Menu.showInSettingsInfo },
            kind: .toggle(.global(PGGhostSettings.showsInSettings))
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.readOnAction",
            section: section,
            order: 300,
            title: { PGStrings.GhostMode.Menu.readOnAction },
            subtitle: { PGStrings.GhostMode.Menu.readOnActionInfo },
            kind: .toggle(.account(PGGhostSettings.readOnAction)),
            isEnabled: { context in
                return PGGhostSettings.isEnabled.value(for: context.accountID)
            }
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.alwaysOnline",
            section: section,
            order: 400,
            title: { PGStrings.GhostMode.Menu.alwaysOnline },
            subtitle: { PGStrings.GhostMode.Menu.alwaysOnlineInfo },
            kind: .toggle(.account(PGGhostSettings.alwaysOnline)),
            searchKeywords: { [PGStrings.GhostMode.Menu.keywordOnline] },
            // Grey while ghost mode hides "online": the switch must not look active when it is not.
            isEnabled: { context in
                return !PGGhostPolicy.isFunctionOn(.online, account: context.accountID)
            }
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.readLocally",
            section: section,
            order: 700,
            title: { PGStrings.GhostMode.Menu.readLocally },
            subtitle: { PGStrings.GhostMode.Menu.readLocallyInfo },
            icon: .bundle("Chat/Context Menu/ReadAll"),
            kind: .action({ context in
                PGGhostMenu.confirm(context, title: PGStrings.GhostMode.Menu.readLocallyConfirmTitle, text: PGStrings.GhostMode.Menu.readLocallyConfirmText, action: PGStrings.GhostMode.Menu.readLocally, perform: {
                    let accountContext = context.context
                    let _ = (PGGhostReadAll.readLocally(context: accountContext)
                    |> deliverOnMainQueue).start(next: { count in
                        context.presentToast(PGStrings.GhostMode.Menu.readLocallyDone(count: count))
                    })
                })
            }),
            searchKeywords: { [PGStrings.GhostMode.Menu.keywordRead] },
            label: { context in
                let count = PGGhostReadLedger.shared.localReadCount(account: context.accountID)
                return count > 0 ? "\(count)" : nil
            }
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.readOnServer",
            section: section,
            order: 800,
            title: { PGStrings.GhostMode.Menu.readOnServer },
            subtitle: { PGStrings.GhostMode.Menu.readOnServerInfo },
            icon: .bundle("Chat/Context Menu/MarkAsRead"),
            kind: .action({ context in
                PGGhostMenu.confirm(context, title: PGStrings.GhostMode.Menu.readOnServerConfirmTitle, text: PGStrings.GhostMode.Menu.readOnServerConfirmText, action: PGStrings.GhostMode.Menu.readOnServer, perform: {
                    let accountContext = context.context
                    let _ = (PGGhostReadAll.readOnServer(context: accountContext)
                    |> deliverOnMainQueue).start(next: { count in
                        context.presentToast(PGStrings.GhostMode.Menu.readOnServerDone(count: count))
                    })
                })
            }),
            searchKeywords: { [PGStrings.GhostMode.Menu.keywordRead] },
            label: { context in
                let pending = PGGhostReadLedger.shared.pendingKeys(account: context.accountID)
                let count = pending.kept.count + pending.local.count
                return count > 0 ? "\(count)" : nil
            }
        ))
    }

    static func confirm(_ context: PGMenuContext, title: String, text: String, action: String, perform: @escaping () -> Void) {
        let presentationData = context.presentationData
        let alert = textAlertController(context: context.context, title: title, text: text, actions: [
            TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
            TextAlertAction(type: .defaultAction, title: action, action: perform)
        ])
        context.present(alert)
    }

    // MARK: Activity statuses

    static func activityTitle(_ kind: PGGhostActivityKind) -> String {
        switch kind {
        case .typingText:
            return PGStrings.GhostMode.Activity.typingText
        case .recordingVoice:
            return PGStrings.GhostMode.Activity.recordingVoice
        case .recordingInstantVideo:
            return PGStrings.GhostMode.Activity.recordingInstantVideo
        case .uploadingInstantVideo:
            return PGStrings.GhostMode.Activity.uploadingInstantVideo
        case .uploadingVideo:
            return PGStrings.GhostMode.Activity.uploadingVideo
        case .uploadingPhoto:
            return PGStrings.GhostMode.Activity.uploadingPhoto
        case .uploadingFile:
            return PGStrings.GhostMode.Activity.uploadingFile
        case .choosingSticker:
            return PGStrings.GhostMode.Activity.choosingSticker
        case .playingGame:
            return PGStrings.GhostMode.Activity.playingGame
        case .speakingInGroupCall:
            return PGStrings.GhostMode.Activity.speakingInGroupCall
        case .interactingWithEmoji:
            return PGStrings.GhostMode.Activity.interactingWithEmoji
        case .seeingEmojiInteraction:
            return PGStrings.GhostMode.Activity.seeingEmojiInteraction
        }
    }

    private static func registerActivitiesTab() {
        // Shown only while «Не отправлять «печатает»» is on: an empty tab has no link (no dead screen).
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .ghostActivities,
                parent: .category(.privacy),
                title: { PGStrings.GhostMode.Menu.activities },
                topView: PGMenuTopView(content: .emoji("✍️"), text: { PGStrings.GhostMode.Menu.activitiesInfo }),
                searchKeywords: { [PGStrings.GhostMode.Menu.keywordTyping] }
            ),
            linkIn: .privacyGhostMode,
            order: 200,
            subtitle: { PGStrings.GhostMode.Menu.activitiesInfo },
            icon: .bundle("Chat/Context Menu/Edit"),
            label: { context in
                let account = context.accountID
                var shown = 0
                for kind in PGGhostActivityKind.allCases where PGGhostSettings.shownActivity(kind).value(for: account) {
                    shown += 1
                }
                return PGStrings.GhostMode.Menu.activitiesShown(shown: "\(shown)", total: "\(PGGhostActivityKind.allCases.count)")
            }
        )
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .ghostActivitiesMain,
            screen: .tab(.ghostActivities),
            order: 200,
            header: { PGStrings.GhostMode.Menu.activitiesHeader },
            footer: { _ in PGStrings.GhostMode.Menu.activitiesFooter },
            isVisible: { context in
                return PGGhostSettings.hideTyping.value(for: context.accountID)
            }
        ))
        var order = 100
        for kind in PGGhostActivityKind.allCases {
            PGMenuRegistry.register(PGMenuRow(
                id: "ghostMode.activityShown.\(kind.rawValue)",
                section: .ghostActivitiesMain,
                order: order,
                title: { PGGhostMenu.activityTitle(kind) },
                kind: .toggle(.account(PGGhostSettings.shownActivity(kind)))
            ))
            order += 100
        }
    }

    // MARK: Exceptions

    /// PLAN §2.1: «Чаты / Папки / Типы» as a segment in the navbar of the skeleton's tab. Chats and
    /// folders are runtime rows of their sections (PGGhostExceptionRows); the types are settings.
    private static func registerExceptionsTab() {
        let tab = PGMenuTabID.privacyGhostExceptions
        PGMenuRegistry.register(segments: [
            PGMenuSegment(id: "chats", title: { PGStrings.GhostMode.Exceptions.chats }),
            PGMenuSegment(id: "folders", title: { PGStrings.GhostMode.Exceptions.folders }),
            PGMenuSegment(id: "types", title: { PGStrings.GhostMode.Exceptions.typesSegment })
        ], for: tab)

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGGhostExceptionRows.chatsSection,
            screen: .tab(tab),
            order: 300,
            segment: "chats",
            footer: { _ in PGStrings.GhostMode.Exceptions.chatsInfo }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.exceptions.add",
            section: PGGhostExceptionRows.chatsSection,
            order: 100,
            title: { PGStrings.GhostMode.Exceptions.add },
            icon: .bundle("Chat/Context Menu/AddUser"),
            kind: .action({ context in
                PGGhostExceptionRows.presentPicker(context)
            }),
            searchKeywords: { [PGStrings.GhostMode.Exceptions.chatsInfo] },
            label: { context in
                let count = PGGhostSettings.exceptions.value(for: context.accountID).count
                return count > 0 ? "\(count)" : nil
            }
        ))
        PGMenuRegistry.register(dynamicRowsIn: PGGhostExceptionRows.chatsSection, { context in
            return PGGhostExceptionRows.chatRows(context)
        })

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGGhostExceptionRows.foldersSection,
            screen: .tab(tab),
            order: 400,
            segment: "folders",
            header: { PGStrings.GhostMode.Exceptions.foldersInfo },
            footer: { _ in PGStrings.GhostMode.Exceptions.foldersFooter }
        ))
        PGMenuRegistry.register(dynamicRowsIn: PGGhostExceptionRows.foldersSection, { context in
            return PGGhostExceptionRows.folderRows(context)
        })

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .ghostExceptionTypes,
            screen: .tab(tab),
            order: 500,
            segment: "types",
            header: { PGStrings.GhostMode.Exceptions.typesHeader },
            footer: { _ in PGStrings.GhostMode.Exceptions.typesFooter }
        ))
        PGMenuRegistry.register(PGMenuRow(id: "ghostMode.exceptAllChannels", section: .ghostExceptionTypes, order: 100, title: { PGStrings.GhostMode.Exceptions.allChannels }, kind: .toggle(.account(PGGhostSettings.exceptAllChannels))))
        PGMenuRegistry.register(PGMenuRow(id: "ghostMode.exceptAllGroups", section: .ghostExceptionTypes, order: 200, title: { PGStrings.GhostMode.Exceptions.allGroups }, kind: .toggle(.account(PGGhostSettings.exceptAllGroups))))
    }

    // MARK: Send delay

    private static func registerSendDelayTab() {
        let main = PGMenuSectionID.main(of: .privacySendDelay)
        PGMenuRegistry.register(PGMenuRow(
            id: "sendDelay.isEnabled",
            section: main,
            order: 100,
            title: { PGStrings.GhostMode.SendDelay.toggle },
            subtitle: { PGStrings.GhostMode.SendDelay.toggleInfo },
            kind: .toggle(.account(PGGhostSettings.sendDelayEnabled))
        ))
        // One delay for text and media since 2026-10-27 (were two sliders).
        PGMenuRegistry.register(PGMenuRow(
            id: "sendDelay.seconds",
            section: main,
            order: 200,
            title: { PGStrings.GhostMode.SendDelay.delay },
            kind: .slider(.account(PGGhostSettings.sendDelaySeconds), range: PGSendDelaySeconds.range, step: 1.0, format: { value in
                return PGStrings.GhostMode.SendDelay.seconds(count: Int(value))
            }),
            isVisible: { context in
                return PGGhostSettings.sendDelayEnabled.value(for: context.accountID)
            }
        ))
    }

    // MARK: Traces

    private static func registerTraces() {
        PGMenuRegistry.register(PGMenuRow(id: "ghostMode.confirmCalls", section: .privacyTraces, order: 100, title: { PGStrings.GhostMode.Traces.confirmCalls }, subtitle: { PGStrings.GhostMode.Traces.confirmCallsInfo }, kind: .toggle(.global(PGGhostSettings.confirmCalls))))
        PGMenuRegistry.register(PGMenuRow(id: "ghostMode.warnBeforeStories", section: .privacyTraces, order: 200, title: { PGStrings.GhostMode.Traces.warnBeforeStories }, subtitle: { PGStrings.GhostMode.Traces.warnBeforeStoriesInfo }, kind: .toggle(.global(PGGhostSettings.warnBeforeStories))))
        PGMenuRegistry.register(PGMenuRow(id: "ghostMode.hidePhoneInSettings", section: .privacyTraces, order: 300, title: { PGStrings.GhostMode.Traces.hidePhone }, subtitle: { PGStrings.GhostMode.Traces.hidePhoneInfo }, kind: .toggle(.global(PGGhostSettings.hidePhoneInSettings))))
    }

    // MARK: Messages › Chats

    private static func registerChatsSection() {
        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.hideBlockedMessages",
            section: .messagesChats,
            order: 450,
            title: { PGStrings.GhostMode.Blocked.toggle },
            subtitle: { PGStrings.GhostMode.Blocked.toggleInfo },
            kind: .toggle(.account(PGGhostSettings.hideBlockedMessages))
        ))
    }
}
