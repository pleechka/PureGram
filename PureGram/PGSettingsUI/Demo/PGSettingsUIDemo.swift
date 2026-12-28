import Foundation
import UIKit
import Display
import TelegramPresentationData
import ItemListUI
import PGCore
import PGSettingsUI

// Demo registration of the menu skeleton. NOT part of the normal launch: it exists so the
// orchestrator can check every row type and every preview in the simulator before wave 2.
// Enable it by adding `//PureGram/PGSettingsUI:PGSettingsUIDemo` to the deps of PGFeatures and
// calling `PGSettingsUIDemo.register()` right after `PGSettingsUI.register()` (see USAGE.md).

enum PGSettingsUIDemoSettings {
    static let toggle = PGSetting<Bool>("menuDemo.toggle", default: false)
    static let choice = PGSetting<String>("menuDemo.choice", default: "a")
    static let longChoice = PGSetting<String>("menuDemo.longChoice", default: "1")
    static let slider = PGSetting<Double>("menuDemo.slider", default: 50.0)
    static let discrete = PGSetting<String>("menuDemo.discrete", default: "medium")
    static let cards = PGSetting<String>("menuDemo.cards", default: "round")
    static let group = PGSetting<Bool>("menuDemo.group", default: false)
    static let groupFirst = PGSetting<Bool>("menuDemo.groupFirst", default: true)
    static let groupSecond = PGSetting<Bool>("menuDemo.groupSecond", default: false)
    static let groupThird = PGSetting<Bool>("menuDemo.groupThird", default: false)
    static let listFirst = PGSetting<Bool>("menuDemo.listFirst", default: true)
    static let listSecond = PGSetting<Bool>("menuDemo.listSecond", default: false)
    static let listThird = PGSetting<Bool>("menuDemo.listThird", default: false)
    static let restart = PGSetting<Bool>("menuDemo.restart", default: false, flags: [.requiresRestart])
    static let accountToggle = PGAccountSetting<Bool>("menuDemo.accountToggle", default: false)
    static let transparency = PGSetting<Double>("menuDemo.transparency", default: 50.0)
    static let segmentToggle = PGSetting<Bool>("menuDemo.segmentToggle", default: false)

    static func touchAll() {
        let _ = toggle
        let _ = choice
        let _ = longChoice
        let _ = slider
        let _ = discrete
        let _ = cards
        let _ = group
        let _ = groupFirst
        let _ = groupSecond
        let _ = groupThird
        let _ = listFirst
        let _ = listSecond
        let _ = listThird
        let _ = restart
        let _ = accountToggle
        let _ = transparency
        let _ = segmentToggle
    }
}

/// A custom preview: a rounded square whose corner radius follows the demo slider while it is
/// dragged (draft), then the stored value.
private final class PGDemoPreviewView: UIView, PGMenuPreviewView {
    private let shapeView = UIView()

    override init(frame: CGRect) {
        super.init(frame: frame)
        self.addSubview(self.shapeView)
    }

    required init?(coder: NSCoder) {
        preconditionFailure()
    }

    func update(context: PGMenuContext) {
        let theme = context.presentationData.theme
        self.backgroundColor = pgPreviewBackgroundColor(theme: theme)
        self.shapeView.backgroundColor = theme.list.itemAccentColor
        let value = context.displayValue(.global(PGSettingsUIDemoSettings.slider))
        self.shapeView.layer.cornerRadius = CGFloat(value) / 100.0 * 30.0
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let side: CGFloat = 60.0
        self.shapeView.frame = CGRect(x: floor((self.bounds.width - side) / 2.0), y: floor((self.bounds.height - side) / 2.0), width: side, height: side)
    }
}

private func pgDemoCardImage(_ kind: String, theme: PresentationTheme) -> UIImage? {
    let size = CGSize(width: 40.0, height: 40.0)
    let renderer = UIGraphicsImageRenderer(size: size)
    return renderer.image { _ in
        theme.list.itemAccentColor.setFill()
        let rect = CGRect(origin: CGPoint(), size: size)
        switch kind {
        case "round":
            UIBezierPath(ovalIn: rect).fill()
        case "squircle":
            UIBezierPath(roundedRect: rect, cornerRadius: 12.0).fill()
        default:
            UIBezierPath(rect: rect).fill()
        }
    }
}

public enum PGSettingsUIDemo {
    public static let tabId = PGMenuTabID("menuDemo.tab")

    public static func register() {
        assert(Thread.isMainThread)
        PGSettingsUIDemoSettings.touchAll()
        PGSettingsUI.showsEmptyScreens = true

        let tabId = PGSettingsUIDemo.tabId
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: tabId,
                parent: .category(.more),
                title: { PGStrings.Menu.Demo.title },
                topView: PGMenuTopView(content: .animation("ChatListFolders"), text: { PGStrings.Menu.Demo.topText }),
                segments: [
                    PGMenuSegment(id: "first", title: { PGStrings.Menu.Demo.segmentFirst }),
                    PGMenuSegment(id: "second", title: { PGStrings.Menu.Demo.segmentSecond })
                ]
            ),
            linkIn: .moreTabs,
            order: 900,
            subtitle: { PGStrings.Menu.Demo.subtitle },
            icon: .system("hammer"),
            label: { _ in
                return PGSettingsUIDemoSettings.toggle.value ? PGStrings.Menu.Demo.on : nil
            }
        )

        let previews = PGMenuSectionID("menuDemo.previews")
        let rows = PGMenuSectionID("menuDemo.rows")
        let more = PGMenuSectionID("menuDemo.more")
        let second = PGMenuSectionID("menuDemo.second")
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: previews, screen: .tab(tabId), order: 100, segment: "first", header: { PGStrings.Menu.Demo.previewsHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: rows, screen: .tab(tabId), order: 200, segment: "first", header: { PGStrings.Menu.Demo.rowsHeader }, footer: { _ in PGStrings.Menu.Demo.rowsFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: more, screen: .tab(tabId), order: 300, segment: "first"))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: second, screen: .tab(tabId), order: 400, segment: "second", header: { PGStrings.Menu.Demo.secondHeader }))

        // Previews.
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.miniChat", section: previews, order: 100, title: { "" }, kind: .preview(.miniChat(PGMiniChatConfiguration(scope: "menuDemo", height: 236.0, content: { _ in
            var content = PGMiniChatContent.sample(header: PGMiniChatContent.sampleHeader())
            content.messages.append(PGPreviewMessage(id: 3, isOutgoing: true, text: PGStrings.Menu.Preview.pendingText, isPending: true, ageSeconds: 60))
            return content
        })))))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.transparency", section: previews, order: 200, title: { PGStrings.Menu.Demo.transparency }, kind: .slider(.global(PGSettingsUIDemoSettings.transparency), range: 0.0 ... 100.0, step: 5.0, format: { value in
            return "\(Int(value)) %"
        })))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.miniChatList", section: previews, order: 300, title: { "" }, kind: .preview(.miniChatList(PGMiniChatListConfiguration(scope: "menuDemo", height: 228.0, rows: { _ in
            return PGPreviewChatListRow.samples()
        })))))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.customPreview", section: previews, order: 400, title: { "" }, kind: .preview(.custom(height: 120.0, make: { _ in
            return PGDemoPreviewView(frame: CGRect())
        }))))

        // Modifiers: the second demo message follows the transparency slider (draft while dragging)
        // and is marked «edited»; the first chat row gets typing while the demo toggle is on.
        PGPreviewModifiers.registerChatModifier(id: "menuDemo.transparency", order: 100) { messages, context in
            guard context.previewScope == "menuDemo" else {
                return
            }
            let transparency = context.displayValue(.global(PGSettingsUIDemoSettings.transparency))
            for i in 0 ..< messages.count where messages[i].id == 2 {
                messages[i].alpha = CGFloat(max(0.15, 1.0 - transparency / 100.0))
                messages[i].isEdited = true
                messages[i].mark = PGPreviewMark(icon: .bundle("Chat/Context Menu/Delete"))
            }
        }
        PGPreviewModifiers.registerChatListModifier(id: "menuDemo.typing", order: 100) { rows, context in
            guard context.previewScope == "menuDemo", PGSettingsUIDemoSettings.toggle.value, !rows.isEmpty else {
                return
            }
            rows[0].isTyping = true
        }

        // One row of every kind.
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.toggle", section: rows, order: 100, title: { PGStrings.Menu.Demo.toggle }, subtitle: { PGStrings.Menu.Demo.toggleExample }, kind: .toggle(.global(PGSettingsUIDemoSettings.toggle)), searchKeywords: { [PGStrings.Menu.Demo.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.choice", section: rows, order: 200, title: { PGStrings.Menu.Demo.choice }, icon: .bundle("Chat/Context Menu/Customize"), kind: .choice(.global(PGSettingsUIDemoSettings.choice), options: [
            PGMenuChoiceOption(value: "a", title: { PGStrings.Menu.Demo.optionA }),
            PGMenuChoiceOption(value: "b", title: { PGStrings.Menu.Demo.optionB }),
            PGMenuChoiceOption(value: "c", title: { PGStrings.Menu.Demo.optionC })
        ])))
        var longOptions: [PGMenuChoiceOption] = []
        for index in 1 ... 9 {
            longOptions.append(PGMenuChoiceOption(value: "\(index)", title: { PGStrings.Menu.Demo.optionNumber(number: "\(index)") }))
        }
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.longChoice", section: rows, order: 300, title: { PGStrings.Menu.Demo.longChoice }, icon: .bundle("Chat/Context Menu/List"), kind: .choice(.global(PGSettingsUIDemoSettings.longChoice), options: longOptions)))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.slider", section: rows, order: 400, title: { PGStrings.Menu.Demo.slider }, kind: .slider(.global(PGSettingsUIDemoSettings.slider), range: 0.0 ... 100.0, step: 1.0, format: { value in
            return "\(Int(value))"
        })))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.discrete", section: rows, order: 500, title: { PGStrings.Menu.Demo.discrete }, kind: .discreteChoice(.global(PGSettingsUIDemoSettings.discrete), options: [
            PGMenuChoiceOption(value: "off", title: { PGStrings.Menu.Demo.levelOff }),
            PGMenuChoiceOption(value: "medium", title: { PGStrings.Menu.Demo.levelMedium }),
            PGMenuChoiceOption(value: "high", title: { PGStrings.Menu.Demo.levelHigh })
        ])))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.cards", section: rows, order: 600, title: { PGStrings.Menu.Demo.cards }, kind: .cards(.global(PGSettingsUIDemoSettings.cards), options: [
            PGMenuCardOption(value: "round", title: { PGStrings.Menu.Demo.shapeRound }, image: { theme in pgDemoCardImage("round", theme: theme) }),
            PGMenuCardOption(value: "squircle", title: { PGStrings.Menu.Demo.shapeSquircle }, image: { theme in pgDemoCardImage("squircle", theme: theme) }),
            PGMenuCardOption(value: "square", title: { PGStrings.Menu.Demo.shapeSquare }, image: { theme in pgDemoCardImage("square", theme: theme) })
        ])))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.group", section: rows, order: 700, title: { PGStrings.Menu.Demo.group }, kind: .expandableGroup(master: .global(PGSettingsUIDemoSettings.group), children: [
            PGMenuRow(id: "menuDemo.groupFirst", section: rows, order: 100, title: { PGStrings.Menu.Demo.groupFirst }, kind: .toggle(.global(PGSettingsUIDemoSettings.groupFirst))),
            PGMenuRow(id: "menuDemo.groupSecond", section: rows, order: 200, title: { PGStrings.Menu.Demo.groupSecond }, kind: .toggle(.global(PGSettingsUIDemoSettings.groupSecond))),
            PGMenuRow(id: "menuDemo.groupThird", section: rows, order: 300, title: { PGStrings.Menu.Demo.groupThird }, kind: .toggle(.global(PGSettingsUIDemoSettings.groupThird)))
        ])))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.list", section: rows, order: 750, title: { PGStrings.Menu.Demo.list }, kind: .expandableList(children: [
            PGMenuRow(id: "menuDemo.listFirst", section: rows, order: 100, title: { PGStrings.Menu.Demo.groupFirst }, kind: .toggle(.global(PGSettingsUIDemoSettings.listFirst))),
            PGMenuRow(id: "menuDemo.listSecond", section: rows, order: 200, title: { PGStrings.Menu.Demo.groupSecond }, kind: .toggle(.global(PGSettingsUIDemoSettings.listSecond))),
            PGMenuRow(id: "menuDemo.listThird", section: rows, order: 300, title: { PGStrings.Menu.Demo.groupThird }, kind: .toggle(.global(PGSettingsUIDemoSettings.listThird)))
        ], summary: { count in
            return PGStrings.Menu.Demo.listCount(selected: "\(count.selected)", total: "\(count.total)")
        })))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.action", section: rows, order: 800, title: { PGStrings.Menu.Demo.action }, icon: .bundle("Chat/Context Menu/Info"), kind: .action({ context in
            context.presentToast(PGStrings.Menu.Demo.actionDone)
        })))

        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.restart", section: more, order: 100, title: { PGStrings.Menu.Demo.restart }, kind: .toggle(.global(PGSettingsUIDemoSettings.restart))))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.accountToggle", section: more, order: 200, title: { PGStrings.Menu.Demo.accountToggle }, subtitle: { PGStrings.Menu.Demo.accountToggleInfo }, kind: .toggle(.account(PGSettingsUIDemoSettings.accountToggle))))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.dependent", section: more, order: 300, title: { PGStrings.Menu.Demo.dependent }, kind: .action({ context in
            context.presentToast(PGStrings.Menu.Demo.actionDone)
        }), isVisible: { _ in
            return PGSettingsUIDemoSettings.toggle.value
        }))
        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.custom", section: more, order: 400, title: { PGStrings.Menu.Demo.custom }, kind: .custom({ context in
            return ItemListTextItem(presentationData: context.itemListPresentationData, text: .plain(PGStrings.Menu.Demo.custom), sectionId: context.sectionId)
        })))

        PGMenuRegistry.register(PGMenuRow(id: "menuDemo.segmentToggle", section: second, order: 100, title: { PGStrings.Menu.Demo.segmentToggle }, kind: .toggle(.global(PGSettingsUIDemoSettings.segmentToggle))))
    }
}
