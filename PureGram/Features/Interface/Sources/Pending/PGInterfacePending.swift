import Foundation
import UIKit
import Display
import AccountContext
import PGCore
import PGHooks

// Registrations on the Settings tab points (dynamic rows, order) and on
// `PGChatScreenHooks.openDocument`.

enum PGInterfacePending {
    static func register() {
        PGSettingsTabPending.register()

        // R9: an `.icons` pack or a `.pgbadge` tapped in a chat installs instead of opening as a
        // document.
        PGChatScreenHooks.openDocument.register({ request in
            let name = request.fileName.lowercased()
            let url = URL(fileURLWithPath: request.path)
            if name.hasSuffix("." + PGIconPackStorage.fileExtension) {
                PGIconPackScreens.install(archive: url, context: request.context, from: request.controller, confirm: true)
                return true
            }
            if (name as NSString).pathExtension.hasSuffix("badge") {
                PGBadgeGallery.importFile(url, context: request.context, from: request.controller)
                return true
            }
            return false
        })
    }
}
