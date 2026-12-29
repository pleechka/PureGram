import Foundation
import UIKit
import PhotosUI
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ChatListTitleView
import ChatListUI
import ContextUI
import AppBundle
import PGCore
import PGHooks

private var pgFolderPhotoDelegateKey: UInt8 = 0

enum PGFolderIconScreens {
    static func register() {
        PGChatListHooks.folderMenuItems.register({ context, folderId, controller in
            return [.action(ContextMenuActionItem(text: PGStrings.Interface.FolderIcons.menuItem, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Image"), color: theme.contextMenu.primaryColor)
            }, action: { [weak controller] c, _ in
                c?.dismiss(completion: {
                    PGFolderIconScreens.presentActions(folderId: folderId ?? PGChatListFolderStrip.allChatsId, context: context, controller: controller)
                })
            }))]
        })
    }

    static func makeScreen(context: AccountContext) -> ViewController {
        final class Folders {
            var titles: [(Int32, String)] = []
        }
        let folders = Folders()
        let update = pgChatListFolders(context.engine.peers.updatedChatListFilters(), context: context)
        |> deliverOnMainQueue
        |> map { filters -> Void in
            folders.titles = filters.compactMap { filter in
                if case let .filter(id, title, _, _) = filter {
                    return (id, title.text)
                }
                return nil
            }
        }

        weak var controllerRef: ViewController?
        let actions = PGListActions(toggle: { _, value in
            InterfaceSettings.folderIconsOnly.set(value)
        }, select: { id in
            if let folderId = Int32(id) {
                PGFolderIconScreens.presentActions(folderId: folderId, context: context, controller: controllerRef)
            }
        })
        let controller = pgMakeInterfaceList(context: context, title: { PGStrings.Interface.FolderIcons.title }, update: update, sections: { presentationData in
            let color = presentationData.theme.list.itemAccentColor
            var rows: [PGListRow] = []
            for (id, title) in [(PGChatListFolderStrip.allChatsId, presentationData.strings.ChatList_Tabs_AllChats)] + folders.titles {
                var icon = PGFolderIcons.icon(account: context.account.id, folderId: id).flatMap(PGFolderIcons.image)
                if let image = icon, image.renderingMode == .alwaysTemplate {
                    icon = generateTintedImage(image: image, color: color)
                }
                rows.append(.disclosure(id: "\(id)", title: title, label: icon == nil ? PGStrings.Interface.FolderIcons.none : "", icon: icon))
            }
            rows.append(.footer(PGStrings.Interface.FolderIcons.footer))
            return [
                PGListSection(rows),
                PGListSection([.toggle(id: "iconsOnly", title: PGStrings.Interface.FolderIcons.iconsOnly, value: InterfaceSettings.folderIconsOnly.value, enabled: true)])
            ]
        }, actions: actions)
        controllerRef = controller
        return controller
    }

    private static func presentActions(folderId: Int32, context: AccountContext, controller: ViewController?) {
        let account = context.account.id
        var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = [
            (PGStrings.Interface.FolderIcons.symbol, false, { [weak controller] in
                let grid = PGFolderSymbolsController(isDark: context.sharedContext.currentPresentationData.with({ $0 }).theme.overallDarkAppearance, selected: { name in
                    PGFolderIcons.set(.symbol(name), account: account, folderId: folderId)
                })
                pgPresentNative(UINavigationController(rootViewController: grid), from: controller)
            }),
            (PGStrings.Interface.FolderIcons.emoji, false, { [weak controller] in
                let strings = context.sharedContext.currentPresentationData.with { $0 }.strings
                pgPresentTextPrompt(from: controller, title: PGStrings.Interface.FolderIcons.emojiPrompt, text: "", placeholder: "", cancel: strings.Common_Cancel, done: strings.Common_Done, completion: { text in
                    let value = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(2))
                    if !value.isEmpty {
                        PGFolderIcons.set(.emoji(value), account: account, folderId: folderId)
                    }
                })
            }),
            (PGStrings.Interface.FolderIcons.picture, false, { [weak controller] in
                PGFolderIconScreens.pickPicture(from: controller, completion: { name in
                    PGFolderIcons.set(.picture(name), account: account, folderId: folderId)
                })
            })
        ]
        if PGFolderIcons.icon(account: account, folderId: folderId) != nil {
            buttons.append((PGStrings.Interface.FolderIcons.remove, true, {
                PGFolderIcons.set(nil, account: account, folderId: folderId)
            }))
        }
        pgPresentActionSheet(context: context, from: controller, title: PGStrings.Interface.FolderIcons.title, buttons: buttons)
    }

    private static func pickPicture(from controller: ViewController?, completion: @escaping (String) -> Void) {
        var configuration = PHPickerConfiguration()
        configuration.filter = .images
        configuration.selectionLimit = 1
        let picker = PHPickerViewController(configuration: configuration)
        let delegate = PGPhotoThumbnailPickerDelegate(maxPixelSize: PGFolderIcons.picturePixelSize * 2, completion: { image in
            guard let name = PGFolderIcons.store(image) else {
                return
            }
            Queue.mainQueue().async {
                completion(name)
            }
        })
        picker.delegate = delegate
        objc_setAssociatedObject(picker, &pgFolderPhotoDelegateKey, delegate, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        pgPresentNative(picker, from: controller)
    }
}

private final class PGFolderSymbolsController: UICollectionViewController {
    private final class Cell: UICollectionViewCell {
        let imageView = UIImageView()

        override init(frame: CGRect) {
            super.init(frame: frame)
            self.imageView.contentMode = .center
            self.imageView.frame = self.contentView.bounds
            self.imageView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            self.contentView.addSubview(self.imageView)
            self.contentView.backgroundColor = .secondarySystemGroupedBackground
            self.contentView.layer.cornerRadius = 12.0
            self.isAccessibilityElement = true
            self.accessibilityTraits = .button
        }

        required init?(coder: NSCoder) {
            fatalError("init(coder:) has not been implemented")
        }
    }

    private let symbols = PGFolderIcons.symbols.filter { UIImage(systemName: $0) != nil }
    private let selected: (String) -> Void

    init(isDark: Bool, selected: @escaping (String) -> Void) {
        self.selected = selected
        let layout = UICollectionViewFlowLayout()
        layout.itemSize = CGSize(width: 52.0, height: 52.0)
        layout.minimumInteritemSpacing = 8.0
        layout.minimumLineSpacing = 8.0
        layout.sectionInset = UIEdgeInsets(top: 16.0, left: 16.0, bottom: 16.0, right: 16.0)
        super.init(collectionViewLayout: layout)
        self.overrideUserInterfaceStyle = isDark ? .dark : .light
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        self.title = PGStrings.Interface.FolderIcons.title
        self.navigationItem.rightBarButtonItem = UIBarButtonItem(barButtonSystemItem: .cancel, target: self, action: #selector(self.cancelPressed))
        self.collectionView.backgroundColor = .systemGroupedBackground
        self.collectionView.register(Cell.self, forCellWithReuseIdentifier: "cell")
    }

    @objc private func cancelPressed() {
        self.dismiss(animated: true)
    }

    override func collectionView(_ collectionView: UICollectionView, numberOfItemsInSection section: Int) -> Int {
        return self.symbols.count
    }

    override func collectionView(_ collectionView: UICollectionView, cellForItemAt indexPath: IndexPath) -> UICollectionViewCell {
        let cell = collectionView.dequeueReusableCell(withReuseIdentifier: "cell", for: indexPath)
        if let cell = cell as? Cell {
            let name = self.symbols[indexPath.item]
            cell.imageView.image = UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 22.0, weight: .medium))
            cell.accessibilityLabel = name.replacingOccurrences(of: ".", with: " ")
        }
        return cell
    }

    override func collectionView(_ collectionView: UICollectionView, didSelectItemAt indexPath: IndexPath) {
        self.selected(self.symbols[indexPath.item])
        self.dismiss(animated: true)
    }
}
