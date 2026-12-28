import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore
import PGCore
import PGHooks
import PGFeaturesShared

/// Answers Telegram's translation requests with the chosen service. Telegram (the default) answers
/// nil: upstream does the request. Google is used only after the user accepted the notice
/// (`PGMessagesPolicy.translationService`); system translation only on iOS 18+.
enum PGTranslationProviders {
    static func register() {
        PGTranslationHooks.translateTexts.register({ request in
            let service = PGMessagesPolicy.translationService
            if service == .telegram {
                return nil
            }
            return PGTranslationEngine.translate(request.texts, toLang: request.toLang, service: service)
        })
        PGTranslationHooks.translateMessages.register({ request in
            let service = PGMessagesPolicy.translationService
            if service == .telegram {
                return nil
            }
            return PGTranslationProviders.translateMessages(request, service: service)
        })
    }

    /// Like upstream: translates the stored messages and keeps the result in
    /// `TranslationMessageAttribute` (text, poll options and solution, voice transcription), through
    /// `PGStoredMessagesTranslation` (PGFeaturesShared), which the chat translation without Premium
    /// shares. Rich messages (an InstantPage body) are left to Telegram: `pgTranslateMessages`
    /// (PGHooks) sends them to Telegram's translation next to this one.
    static func translateMessages(_ request: PGMessagesTranslationRequest, service: PGTranslationServiceKind) -> Signal<Void, TranslationError> {
        let toLang = request.toLang
        return PGStoredMessagesTranslation.translate(postbox: request.account.postbox, messageIds: request.messageIds, toLang: toLang, translateTexts: { texts in
            return PGTranslationEngine.translate(texts, toLang: toLang, service: service)
        })
    }
}
