import Foundation
import XCTest

private struct PGTestStringsDataSource: PGStringsDataSource {
    let tables: [String: String]

    var languages: [String] {
        return ["en", "ru", "uk", "ar"].filter { self.tables[$0] != nil }
    }

    func chunks(for language: String) -> [String]? {
        guard let table = self.tables[language] else {
            return nil
        }
        return [table]
    }
}

final class PGLocalizationTests: XCTestCase {
    private var directory: PGTestDirectory!

    override func setUp() {
        super.setUp()
        self.directory = PGTestDirectory()
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment())
        PGLocalization.languageOverride.set("")
    }

    override func tearDown() {
        PGLocalization.languageOverride.set("")
        PGLocalization.shared.setTelegramLanguageCode("en")
        PGSettingsStore.shared.flushSynchronously()
        PGSettingsStore.shared.resetForTesting(environment: nil)
        self.directory.remove()
        super.tearDown()
    }

    private func makeLocalization() -> PGLocalization {
        let en = """
        {"t.title":"Title","t.only":"English only","t.deleted":"Deleted {date}","t.braces":"{{literal}} {name}",
         "t.files#one":"{count} file","t.files#other":"{count} files","t.named#one":"{count} file in {folder}","t.named#other":"{count} files in {folder}",
         "core.languageNativeName":"English"}
        """
        let ru = """
        {"t.title":"Заголовок","t.deleted":"Удалено {date}",
         "t.files#one":"{count} файл","t.files#few":"{count} файла","t.files#many":"{count} файлов","t.files#other":"{count} файла",
         "t.named#other":"{count} файлов в {folder}",
         "core.languageNativeName":"Русский"}
        """
        let uk = "{\"core.languageNativeName\":\"Українська\"}"
        return PGLocalization(dataSource: PGTestStringsDataSource(tables: ["en": en, "ru": ru, "uk": uk]))
    }

    func testSubstitutionIsNamedAndNeverRescanned() {
        XCTAssertEqual(PGLocalization.substitute("Deleted {date}", [("date", "today")]), "Deleted today")
        XCTAssertEqual(PGLocalization.substitute("{{x}} {a}", [("a", "{b}"), ("b", "no")]), "{x} {b}")
        XCTAssertEqual(PGLocalization.substitute("{missing} {a}", [("a", "1")]), "{missing} 1")
        XCTAssertEqual(PGLocalization.substitute("50% done %@", []), "50% done %@")
        XCTAssertEqual(PGLocalization.substitute("unclosed {a", [("a", "1")]), "unclosed {a")
    }

    func testPluralRules() {
        let ru: [(Int, PGPluralCategory)] = [(0, .many), (1, .one), (2, .few), (4, .few), (5, .many), (11, .many), (12, .many), (14, .many), (21, .one), (22, .few), (111, .many), (112, .many), (-1, .one)]
        for (count, category) in ru {
            XCTAssertEqual(PGPluralRules.category(for: count, language: "ru"), category, "ru \(count)")
            XCTAssertEqual(PGPluralRules.category(for: count, language: "uk"), category, "uk \(count)")
        }
        let ar: [(Int, PGPluralCategory)] = [(0, .zero), (1, .one), (2, .two), (3, .few), (10, .few), (11, .many), (99, .many), (100, .other), (102, .other), (103, .few)]
        for (count, category) in ar {
            XCTAssertEqual(PGPluralRules.category(for: count, language: "ar"), category, "ar \(count)")
        }
        XCTAssertEqual(PGPluralRules.category(for: 1, language: "en"), .one)
        XCTAssertEqual(PGPluralRules.category(for: 0, language: "en"), .other)
        XCTAssertEqual(PGPluralRules.category(for: Int.min, language: "ru"), .many)
    }

    func testLanguageResolution() {
        let localization = self.makeLocalization()
        XCTAssertEqual(localization.languageCode, "en")
        localization.setTelegramLanguageCode("ru-RU")
        XCTAssertEqual(localization.languageCode, "ru")
        localization.setTelegramLanguageCode("ru-raw")
        XCTAssertEqual(localization.languageCode, "ru")
        localization.setTelegramLanguageCode("de")
        XCTAssertEqual(localization.languageCode, "en")

        localization.setTelegramLanguageCode("ru")
        PGLocalization.languageOverride.set("uk")
        XCTAssertEqual(localization.languageCode, "uk")
        PGLocalization.languageOverride.set("xx")
        XCTAssertEqual(localization.languageCode, "ru")
        PGLocalization.languageOverride.set("")
        XCTAssertEqual(localization.languageCode, "ru")
    }

    func testLanguageSignal() {
        let localization = self.makeLocalization()
        let recorder = PGSignalRecorder(localization.languageCodeSignal)
        localization.setTelegramLanguageCode("ru")
        localization.setTelegramLanguageCode("ru-RU")
        localization.setTelegramLanguageCode("en")
        XCTAssertEqual(recorder.values, ["en", "ru", "en"])
        recorder.dispose()
    }

    func testLookupFallsBackToEnglishNeverToRussian() {
        let localization = self.makeLocalization()
        localization.setTelegramLanguageCode("ru")
        XCTAssertEqual(localization.string("t.title"), "Заголовок")
        XCTAssertEqual(localization.string("t.only"), "English only")
        XCTAssertEqual(localization.string("t.nowhere"), "t.nowhere")
        XCTAssertEqual(localization.format("t.deleted", [("date", "вчера")]), "Удалено вчера")
        XCTAssertEqual(localization.format("t.braces", [("name", "x")]), "{literal} x")

        localization.setTelegramLanguageCode("uk")
        XCTAssertEqual(localization.string("t.title"), "Title")
    }

    func testPluralLookup() {
        let localization = self.makeLocalization()
        XCTAssertEqual(localization.plural("t.files", count: 1, []), "1 file")
        XCTAssertEqual(localization.plural("t.files", count: 3, []), "3 files")
        localization.setTelegramLanguageCode("ru")
        XCTAssertEqual(localization.plural("t.files", count: 1, []), "1 файл")
        XCTAssertEqual(localization.plural("t.files", count: 3, []), "3 файла")
        XCTAssertEqual(localization.plural("t.files", count: 25, []), "25 файлов")
        // A missing form falls back to "other" of the same language.
        XCTAssertEqual(localization.plural("t.named", count: 1, [("folder", "Документы")]), "1 файлов в Документы")
        localization.setTelegramLanguageCode("uk")
        XCTAssertEqual(localization.plural("t.named", count: 2, [("folder", "Docs")]), "2 files in Docs")
        XCTAssertEqual(localization.plural("t.none", count: 2, []), "t.none")
    }

    func testAvailableLanguagesAreNamedInThemselves() {
        let localization = self.makeLocalization()
        XCTAssertEqual(localization.availableLanguages, [
            PGLanguageInfo(code: "en", nativeName: "English"),
            PGLanguageInfo(code: "ru", nativeName: "Русский"),
            PGLanguageInfo(code: "uk", nativeName: "Українська")
        ])
    }

    /// The committed generated tables parse and every language has the core keys.
    func testGeneratedTables() {
        for language in PGStringsData.languages {
            let chunks = PGStringsData.chunks(for: language) ?? []
            XCTAssertFalse(chunks.isEmpty, language)
            for chunk in chunks {
                let object = try? JSONSerialization.jsonObject(with: Data(chunk.utf8), options: [])
                XCTAssertNotNil(object as? [String: String], language)
            }
        }
        let localization = PGLocalization(dataSource: PGGeneratedStringsDataSource())
        XCTAssertEqual(localization.availableLanguages.map { $0.code }, ["en", "ru", "uk", "ar"])
        localization.setTelegramLanguageCode("ru")
        XCTAssertEqual(localization.string("core.requiresRestart"), "Нужен перезапуск")
        XCTAssertEqual(localization.format("core.import.unsupportedVersion", [("version", "2")]).contains("(формат 2)"), true)
    }

    func testGeneratedAccessorsFollowTheSharedLanguage() {
        PGLocalization.shared.setTelegramLanguageCode("en")
        XCTAssertEqual(PGStrings.Core.requiresRestart, "Restart required")
        PGLocalization.shared.setTelegramLanguageCode("ru")
        XCTAssertEqual(PGStrings.Core.requiresRestart, "Нужен перезапуск")
        XCTAssertEqual(PGSettingsImportError.unsupportedVersion(3).localizedText, PGStrings.Core.Import.unsupportedVersion(version: "3"))
        PGLocalization.shared.setTelegramLanguageCode("en")
    }

    /// The summary on the right of «Скрыть в сообщениях» / «Скрыть в шапке чата» (W5-CMP2): both
    /// numbers land in every language.
    func testHiddenCountSummary() {
        let expected: [(String, String)] = [
            ("ru", "скрыто: 2 из 4"),
            ("en", "hidden: 2 of 4"),
            ("uk", "приховано: 2 з 4"),
            ("ar", "مخفي: 2 من 4")
        ]
        for (language, text) in expected {
            PGLocalization.shared.setTelegramLanguageCode(language)
            XCTAssertEqual(PGStrings.Appearance.Messages.hiddenCount(selected: "2", total: "4"), text, language)
        }
        PGLocalization.shared.setTelegramLanguageCode("en")
    }
}
