import Foundation
import UIKit
import Display
import TelegramPresentationData
import AccountContext

/// The buttons under the search field of a merged feed (`PGFeedChatContents`): «Фото», «Видео», «Ссылки»…
/// One of them may be on; a second tap turns it off. In the slot of `PGBookmarkSearchRow`, which a feed
/// has no use for: bookmarks belong to a chat.
public final class PGFeedSearchScopeRow: NSObject {
    public let view: UIView
    private let scrollView: UIScrollView
    private var buttons: [UIButton] = []
    private let scopes: [PGFeedSearchScope]
    private let feed: PGFeedChatContents
    private var theme: PresentationTheme

    /// nil when the chat is not a feed or the feed has no buttons.
    public static func make(subject: ChatControllerSubject?, theme: PresentationTheme) -> PGFeedSearchScopeRow? {
        guard let feed = subject?.pgFeed else {
            return nil
        }
        let scopes = feed.feedSearchScopes
        if scopes.isEmpty {
            return nil
        }
        return PGFeedSearchScopeRow(feed: feed, scopes: scopes, theme: theme)
    }

    private init(feed: PGFeedChatContents, scopes: [PGFeedSearchScope], theme: PresentationTheme) {
        self.feed = feed
        self.scopes = scopes
        self.theme = theme
        self.view = UIView()
        self.view.clipsToBounds = true
        self.scrollView = UIScrollView()
        self.scrollView.showsHorizontalScrollIndicator = false
        self.scrollView.alwaysBounceHorizontal = true
        self.view.addSubview(self.scrollView)

        super.init()

        for (index, scope) in scopes.enumerated() {
            let button = UIButton(type: .custom)
            button.tag = index
            button.setTitle(scope.title, for: .normal)
            button.titleLabel?.font = Font.medium(15.0)
            button.layer.cornerRadius = 15.0
            button.addTarget(self, action: #selector(self.buttonPressed(_:)), for: .touchUpInside)
            self.scrollView.addSubview(button)
            self.buttons.append(button)
        }
        self.updateButtons()
    }

    @objc private func buttonPressed(_ sender: UIButton) {
        guard sender.tag >= 0 && sender.tag < self.scopes.count else {
            return
        }
        let id = self.scopes[sender.tag].id
        self.feed.feedSearchScope = self.feed.feedSearchScope == id ? nil : id
        self.updateButtons()
    }

    public func updateTheme(_ theme: PresentationTheme) {
        if self.theme === theme {
            return
        }
        self.theme = theme
        self.updateButtons()
    }

    private func updateButtons() {
        let accent = self.theme.chat.inputPanel.panelControlAccentColor
        let selectedText = self.theme.list.itemCheckColors.foregroundColor
        for button in self.buttons {
            let isSelected = self.scopes[button.tag].id == self.feed.feedSearchScope
            button.setTitleColor(isSelected ? selectedText : accent, for: .normal)
            button.backgroundColor = isSelected ? accent : accent.withAlphaComponent(0.12)
            button.accessibilityTraits = isSelected ? [.button, .selected] : [.button]
        }
    }

    /// `frame` is the area under the search field, in the navigation content node.
    public func layout(frame: CGRect) {
        self.view.frame = frame
        self.scrollView.frame = CGRect(origin: CGPoint(), size: frame.size)
        let font = Font.medium(15.0)
        let buttonHeight: CGFloat = 30.0
        var x: CGFloat = 16.0
        for button in self.buttons {
            let title = button.title(for: .normal) ?? ""
            let width = max(60.0, ceil((title as NSString).size(withAttributes: [.font: font]).width) + 24.0)
            button.frame = CGRect(x: x, y: floor((frame.height - buttonHeight) * 0.5), width: width, height: buttonHeight)
            x += width + 8.0
        }
        self.scrollView.contentSize = CGSize(width: x + 8.0, height: frame.height)
    }
}
