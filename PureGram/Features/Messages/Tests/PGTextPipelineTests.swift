import Foundation
import XCTest

// Host tests of the outgoing text pipeline core (compiled together with Sources/Pipeline/Core).
// Run: ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/Features/Messages:PGMessagesTests

final class PGTextPipelineTests: XCTestCase {
    private let plain = PGTextPipelineContext(isBot: false, isSavedMessages: false, isVerbatim: false)

    private func entity(_ range: Range<Int>, protected: Bool = false, overlay: Bool = false, tag: Int = 0) -> PGPipelineEntity {
        return PGPipelineEntity(range: range, isProtected: protected, excludesOverlay: overlay, tag: tag)
    }

    private func utf16Range(of needle: String, in text: String) -> Range<Int> {
        let range = (text as NSString).range(of: needle)
        return range.location ..< (range.location + range.length)
    }

    // MARK: Order

    func testOrderIsFixed() {
        XCTAssertEqual(PGTextPipeline.order, [.wordReplacement, .antiCaps, .hyperlink])
        let configuration = PGTextPipelineConfiguration(replacementRules: [PGTextReplacementRule(source: "a", replacement: "b")], antiCaps: true, hyperlink: true)
        XCTAssertEqual(PGTextPipeline.enabledStages(configuration: configuration, context: self.plain, text: "text"), PGTextPipeline.order)
    }

    func testOrderIsDeterministic() {
        let configuration = PGTextPipelineConfiguration(replacementRules: [PGTextReplacementRule(source: "ПРИВЕТ", replacement: "ЗДРАВСТВУЙТЕ")], antiCaps: true, hyperlink: false)
        let input = PGPipelineText(text: "ПРИВЕТ ДРУЗЬЯ КАК ДЕЛА", entities: [])
        let first = PGTextPipeline.run(input, configuration: configuration, context: self.plain)
        for _ in 0 ..< 5 {
            XCTAssertEqual(PGTextPipeline.run(input, configuration: configuration, context: self.plain), first)
        }
        // Replacement first (sees the typed caps), then anti-caps.
        XCTAssertEqual(first.text, "Здравствуйте друзья как дела")
    }

    func testBotsAndCopiesAreNeverTransformed() {
        let configuration = PGTextPipelineConfiguration(antiCaps: true, hyperlink: true)
        let input = PGPipelineText(text: "ПРИВЕТ БОТ", entities: [])
        XCTAssertEqual(PGTextPipeline.run(input, configuration: configuration, context: PGTextPipelineContext(isBot: true, isSavedMessages: false, isVerbatim: false)), input)
        XCTAssertEqual(PGTextPipeline.run(input, configuration: configuration, context: PGTextPipelineContext(isBot: false, isSavedMessages: false, isVerbatim: true)), input)
    }

    func testCommandsSkipTheCaseAndOverlayStages() {
        let configuration = PGTextPipelineConfiguration(antiCaps: true, hyperlink: true)
        XCTAssertEqual(PGTextPipeline.enabledStages(configuration: configuration, context: self.plain, text: "/START NOW"), [])
    }

    func testSavedMessagesGetNoMentionOverlay() {
        let configuration = PGTextPipelineConfiguration(antiCaps: true, hyperlink: true)
        let savedMessages = PGTextPipelineContext(isBot: false, isSavedMessages: true, isVerbatim: false)
        XCTAssertEqual(PGTextPipeline.enabledStages(configuration: configuration, context: savedMessages, text: "ПРИВЕТ ВСЕМ"), [.antiCaps])
    }

    // MARK: Entities survive

    func testEntityMovesWithReplacement() {
        let text = "да давай завтра"
        let bold = self.entity(self.utf16Range(of: "завтра", in: text), tag: 1)
        let input = PGPipelineText(text: text, entities: [bold])
        let rules = [PGTextReplacementRule(source: "да", replacement: "нет")]
        let output = PGTextPipeline.run(input, configuration: PGTextPipelineConfiguration(replacementRules: rules), context: self.plain)
        XCTAssertEqual(output.text, "нет давай завтра")
        XCTAssertEqual(output.entities.count, 1)
        XCTAssertEqual(output.substring(output.entities[0].range), "завтра")
        XCTAssertEqual(output.entities[0].tag, 1)
    }

    func testEntityCoveringChangedWordGrowsWithIt() {
        let text = "Привет мир"
        let italic = self.entity(self.utf16Range(of: "Привет", in: text), tag: 2)
        let input = PGPipelineText(text: text, entities: [italic])
        let rules = [PGTextReplacementRule(source: "привет", replacement: "здравствуйте")]
        let output = PGTextPipeline.run(input, configuration: PGTextPipelineConfiguration(replacementRules: rules), context: self.plain)
        XCTAssertEqual(output.text, "Здравствуйте мир")
        XCTAssertEqual(output.substring(output.entities[0].range), "Здравствуйте")
    }

    func testCustomEmojiIsNeverTouched() {
        let text = "ОЧЕНЬ ХОРОШО 😀 ДА"
        let emoji = self.entity(self.utf16Range(of: "😀", in: text), protected: true, tag: 3)
        let input = PGPipelineText(text: text, entities: [emoji])
        let output = PGTextPipeline.run(input, configuration: PGTextPipelineConfiguration(antiCaps: true), context: self.plain)
        XCTAssertEqual(output.entities.count, 1)
        XCTAssertEqual(output.substring(output.entities[0].range), "😀")
    }

    // MARK: Word replacement

    func testWholeWordOnly() {
        let rules = [PGTextReplacementRule(source: "да", replacement: "нет")]
        let output = PGTextPipeline.run(PGPipelineText(text: "давай да", entities: []), configuration: PGTextPipelineConfiguration(replacementRules: rules), context: self.plain)
        XCTAssertEqual(output.text, "давай нет")
    }

    func testRulesDoNotChain() {
        let rules = [PGTextReplacementRule(source: "a", replacement: "b"), PGTextReplacementRule(source: "b", replacement: "c")]
        let output = PGTextPipeline.run(PGPipelineText(text: "a b", entities: []), configuration: PGTextPipelineConfiguration(replacementRules: rules), context: self.plain)
        XCTAssertEqual(output.text, "b c")
    }

    func testReplacementKeepsCase() {
        let rules = [PGTextReplacementRule(source: "привет", replacement: "здравствуй")]
        let output = PGTextPipeline.run(PGPipelineText(text: "Привет и ПРИВЕТ", entities: []), configuration: PGTextPipelineConfiguration(replacementRules: rules), context: self.plain)
        XCTAssertEqual(output.text, "Здравствуй и ЗДРАВСТВУЙ")
    }

    func testReplacementSkipsLinks() {
        let rules = [PGTextReplacementRule(source: "example", replacement: "x")]
        let output = PGTextPipeline.run(PGPipelineText(text: "see example.com example", entities: []), configuration: PGTextPipelineConfiguration(replacementRules: rules), context: self.plain)
        XCTAssertEqual(output.text, "see example.com x")
    }

    // MARK: Anti-caps

    func testAntiCaps() {
        let output = PGTextPipeline.run(PGPipelineText(text: "ПРИВЕТ ВСЕМ. КАК ДЕЛА", entities: []), configuration: PGTextPipelineConfiguration(antiCaps: true), context: self.plain)
        XCTAssertEqual(output.text, "Привет всем. Как дела")
    }

    func testAntiCapsKeepsCodesLinksAndMentions() {
        let text = "СМОТРИ HTTPS://EXAMPLE.COM/ABC @USERNAME КОД"
        let code = self.entity(self.utf16Range(of: "КОД", in: text), protected: true, overlay: true, tag: 4)
        let output = PGTextPipeline.run(PGPipelineText(text: text, entities: [code]), configuration: PGTextPipelineConfiguration(antiCaps: true), context: self.plain)
        XCTAssertTrue(output.text.hasPrefix("Смотри "))
        XCTAssertTrue(output.text.contains("HTTPS://EXAMPLE.COM/ABC"))
        XCTAssertTrue(output.text.contains("@USERNAME"))
        XCTAssertTrue(output.text.hasSuffix("КОД"))
    }

    func testAntiCapsLeavesNormalText() {
        let input = PGPipelineText(text: "Привет, это NASA", entities: [])
        XCTAssertEqual(PGTextPipeline.run(input, configuration: PGTextPipelineConfiguration(antiCaps: true), context: self.plain), input)
    }

    // MARK: Hyperlink

    func testHyperlinkKeepsFormattingAndSkipsLinks() {
        let text = "hello https://t.me/x world"
        let bold = self.entity(self.utf16Range(of: "hello", in: text), tag: 5)
        let url = self.entity(self.utf16Range(of: "https://t.me/x", in: text), protected: true, overlay: true, tag: 6)
        let output = PGTextPipeline.run(PGPipelineText(text: text, entities: [bold, url]), configuration: PGTextPipelineConfiguration(hyperlink: true), context: self.plain)
        XCTAssertEqual(output.text, text)
        let added = output.entities.filter { $0.tag == PGPipelineEntity.addedOverlay }
        XCTAssertEqual(added.map { output.substring($0.range) }, ["hello", "world"])
        XCTAssertEqual(output.entities.filter { $0.tag == 5 }.count, 1)
        XCTAssertEqual(output.entities.filter { $0.tag == 6 }.count, 1)
    }

    // MARK: Remap

    func testRemapInsideEdit() {
        let text = PGPipelineText(text: "abcdef", entities: [self.entity(2 ..< 4, tag: 7)])
        let output = text.applying([PGTextEdit(range: 1 ..< 5, replacement: "XY")])
        XCTAssertEqual(output.text, "aXYf")
        XCTAssertEqual(output.entities[0].range, 1 ..< 3)
    }

    func testRemapAfterEdit() {
        let text = PGPipelineText(text: "ab cd", entities: [self.entity(3 ..< 5, tag: 8)])
        let output = text.applying([PGTextEdit(range: 0 ..< 2, replacement: "abcd")])
        XCTAssertEqual(output.substring(output.entities[0].range), "cd")
    }
}
