import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import PresentationDataUtils
import TranslateUI
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared

/// The service choice of the «Перевод» tab. Google is a third-party service: before it is used the
/// user sees what is sent where and confirms; declining keeps Telegram. A Google choice that
/// was not confirmed asks once at launch (nothing goes to Google until then).
enum PGTranslationMenu {
    static func register() {
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGTranslationMenu.askMigratedConsentIfNeeded(context: context)
        })
    }

    static func serviceTitle(_ kind: PGTranslationServiceKind) -> String {
        switch kind {
        case .telegram:
            return PGStrings.Translation.Menu.serviceTelegram
        case .google:
            return PGStrings.Translation.Menu.serviceGoogle
        case .system:
            return PGStrings.Translation.Menu.serviceSystem
        }
    }

    static func chooseService(menuContext: PGMenuContext) {
        let context = menuContext.context
        pgPresentActionSheet(context: context, title: PGStrings.Translation.Menu.service, actions: [
            (PGTranslationMenu.serviceTitle(.telegram), false, {
                PGMessagesSettings.translationService.set(PGTranslationServiceKind.telegram.rawValue)
            }),
            (PGTranslationMenu.serviceTitle(.google), false, {
                PGTranslationMenu.confirmGoogle(context: context, present: { menuContext.present($0) })
            }),
            (PGTranslationMenu.serviceTitle(.system), false, {
                if #available(iOS 18.0, *) {
                    PGMessagesSettings.translationService.set(PGTranslationServiceKind.system.rawValue)
                } else {
                    menuContext.presentToast(PGStrings.Translation.systemUnavailable)
                }
            })
        ], present: { menuContext.present($0) })
    }

    static func confirmGoogle(context: AccountContext, present: @escaping (ViewController) -> Void) {
        if PGMessagesSettings.translationThirdPartyAccepted.value {
            PGMessagesSettings.translationService.set(PGTranslationServiceKind.google.rawValue)
            return
        }
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        present(textAlertController(context: context, title: PGStrings.Translation.Consent.title, text: PGStrings.Translation.Consent.text, actions: [
            TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
            TextAlertAction(type: .defaultAction, title: PGStrings.Translation.Consent.accept, action: {
                PGMessagesSettings.translationThirdPartyAccepted.set(true)
                PGMessagesSettings.translationService.set(PGTranslationServiceKind.google.rawValue)
            })
        ]))
    }

    private static var askedMigratedConsent = false

    private static func askMigratedConsentIfNeeded(context: AccountContext) {
        if PGTranslationMenu.askedMigratedConsent {
            return
        }
        PGTranslationMenu.askedMigratedConsent = true
        guard PGMessagesSettings.translationService.value == PGTranslationServiceKind.google.rawValue, !PGMessagesSettings.translationThirdPartyAccepted.value else {
            return
        }
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let alert = textAlertController(context: context, title: PGStrings.Translation.Consent.title, text: PGStrings.Translation.Consent.text, actions: [
            TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {
                PGMessagesSettings.translationService.set(PGTranslationServiceKind.telegram.rawValue)
            }),
            TextAlertAction(type: .defaultAction, title: PGStrings.Translation.Consent.accept, action: {
                PGMessagesSettings.translationThirdPartyAccepted.set(true)
            })
        ])
        context.sharedContext.mainWindow?.present(alert, on: .root)
    }

    /// Languages for «Язык отправки»: popular first, then every supported one, named in the
    /// language of the interface.
    static func languageOptions() -> [PGMenuChoiceOption] {
        var codes: [String] = []
        var seen = Set<String>()
        for code in popularTranslationLanguages + supportedTranslationLanguages where seen.insert(code).inserted {
            codes.append(code)
        }
        return codes.map { code in
            return PGMenuChoiceOption(value: code, title: {
                return PGTranslationMenu.languageName(code)
            })
        }
    }

    static func languageName(_ code: String) -> String {
        let locale = Locale(identifier: PGLocalization.shared.languageCode)
        let name = locale.localizedString(forLanguageCode: code) ?? code
        return name.prefix(1).uppercased() + name.dropFirst()
    }
}
