import Foundation
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import PromptUI
import PGCore
import PGSettingsUI

// More › Fake gifts › Stars: «Локальные звёзды» — the Stars balance this device shows instead of the
// real one (`PGStarsHooks.displayedBalance` in TelegramCore; TON is not touched). Only the number on
// screen changes: what Stars pay for is still checked by the server against the real balance.

enum PGLocalStars {
    /// nil = the real balance.
    static let balance = PGSetting<Int64?>("fakeGifts.localStars", default: nil)

    static let section = PGMenuSectionID("more.fakeGifts.stars")

    private static var settingDisposable: Disposable?

    static func declare() {
        let _ = PGLocalStars.balance
    }

    /// Main thread, before `PGHookRegistry.freeze()`.
    static func register() {
        PGStarsHooks.displayedBalance.register({ _ in
            return PGLocalStars.balance.value.map { StarsAmount(value: $0, nanos: 0) }
        })
        // A balance already on screen follows the change at once.
        PGLocalStars.settingDisposable = (PGLocalStars.balance.signal
        |> distinctUntilChanged).start(next: { _ in
            PGStarsHooks.invalidate()
        })

        PGLocalStars.registerMenu()
    }

    private static func registerMenu() {
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGLocalStars.section,
            screen: .tab(.moreFakeGifts),
            order: 300,
            header: { PGStrings.FakeGifts.Stars.header },
            footer: { _ in PGStrings.FakeGifts.Stars.footer }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "fakeGifts.localStars",
            section: PGLocalStars.section,
            order: 100,
            title: { PGStrings.FakeGifts.Stars.title },
            subtitle: { PGStrings.FakeGifts.Stars.info },
            icon: .bundle("Chat/Context Menu/Stars"),
            kind: .action({ context in
                PGLocalStars.edit(menuContext: context)
            }),
            searchKeywords: { [PGStrings.FakeGifts.Stars.keywords] },
            label: { context in
                guard let value = PGLocalStars.balance.value else {
                    return nil
                }
                return PGLocalStars.formatted(value, groupingSeparator: context.presentationData.dateTimeFormat.groupingSeparator)
            }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "fakeGifts.localStars.reset",
            section: PGLocalStars.section,
            order: 200,
            title: { PGStrings.FakeGifts.Stars.reset },
            kind: .action({ _ in
                PGLocalStars.balance.set(nil)
            }),
            isVisible: { _ in PGLocalStars.balance.value != nil },
            isDestructive: true
        ))
    }

    private static func edit(menuContext: PGMenuContext) {
        let current = PGLocalStars.balance.value.map { "\($0)" }
        menuContext.present(promptController(context: menuContext.context, text: PGStrings.FakeGifts.Stars.title, subtitle: PGStrings.FakeGifts.Stars.promptText, value: current, placeholder: PGStrings.FakeGifts.Stars.placeholder, characterLimit: 32, apply: { value in
            guard let value else {
                return
            }
            PGLocalStars.balance.set(PGLocalStars.parse(value))
        }))
    }

    /// The digits of `text` as a balance, at most `Int64.max`; nil when there are none (the real
    /// balance again).
    static func parse(_ text: String) -> Int64? {
        var result: Int64?
        for scalar in text.unicodeScalars {
            guard scalar.value >= 48 && scalar.value <= 57 else {
                continue
            }
            let digit = Int64(scalar.value - 48)
            let value = result ?? 0
            if value > (Int64.max - digit) / 10 {
                return Int64.max
            }
            result = value * 10 + digit
        }
        return result
    }

    static func formatted(_ value: Int64, groupingSeparator: String) -> String {
        let digits = String(value)
        var result = ""
        for (index, character) in digits.enumerated() {
            if index > 0 && (digits.count - index) % 3 == 0 {
                result += groupingSeparator
            }
            result.append(character)
        }
        return result
    }
}
