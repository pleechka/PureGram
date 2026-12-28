import Foundation
import UIKit
import QuickLook

/// The system's viewer over the kept photos of a person: zoom, swipe, save and share.
final class PGPeoplePhotoPreview: QLPreviewController, QLPreviewControllerDataSource {
    private final class Item: NSObject, QLPreviewItem {
        let previewItemURL: URL?
        let previewItemTitle: String?

        init(url: URL, title: String) {
            self.previewItemURL = url
            self.previewItemTitle = title
            super.init()
        }
    }

    private let items: [Item]

    init(photos: [(path: String, title: String)], index: Int) {
        self.items = photos.map { Item(url: URL(fileURLWithPath: $0.path), title: $0.title) }
        super.init(nibName: nil, bundle: nil)
        self.dataSource = self
        self.currentPreviewItemIndex = index
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func numberOfPreviewItems(in controller: QLPreviewController) -> Int {
        return self.items.count
    }

    func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> any QLPreviewItem {
        return self.items[index]
    }
}

/// The picture of a row in the lists of this feature: a small circle.
func pgPersonPhotoThumbnail(path: String, side: CGFloat = 30.0) -> UIImage? {
    guard let image = UIImage(contentsOfFile: path), image.size.width > 0.0, image.size.height > 0.0 else {
        return nil
    }
    let bounds = CGRect(origin: CGPoint(), size: CGSize(width: side, height: side))
    return UIGraphicsImageRenderer(bounds: bounds).image(actions: { _ in
        UIBezierPath(ovalIn: bounds).addClip()
        let scale = max(side / image.size.width, side / image.size.height)
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        image.draw(in: CGRect(x: (side - size.width) / 2.0, y: (side - size.height) / 2.0, width: size.width, height: size.height))
    })
}
