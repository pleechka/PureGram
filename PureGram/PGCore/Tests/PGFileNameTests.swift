import Foundation
import XCTest

final class PGFileNameTests: XCTestCase {
    func testKeepsTheExtension() {
        XCTAssertEqual(PGFileName.edited("Отчёт за год", original: "IMG_1.pdf"), "Отчёт за год.pdf")
        XCTAssertEqual(PGFileName.edited("report.", original: "a.pdf"), "report.pdf")
        XCTAssertEqual(PGFileName.edited("report.txt", original: "a.pdf"), "report.txt")
        XCTAssertEqual(PGFileName.edited("Makefile", original: "README"), "Makefile")
        XCTAssertEqual(PGFileName.edited("Report 1.5", original: "a.pdf"), "Report 1.5.pdf")
        XCTAssertEqual(PGFileName.edited("b.001", original: "a.001"), "b.001")
    }

    func testRefusesPathsAndEmptyNames() {
        XCTAssertEqual(PGFileName.edited("../../etc/passwd", original: "a.txt"), ".._.._etc_passwd.txt")
        XCTAssertEqual(PGFileName.edited("a\nb:c", original: "x.txt"), "a_b_c.txt")
        for empty in ["", "   ", ".", ".."] {
            XCTAssertEqual(PGFileName.edited(empty, original: "a.txt"), "a.txt")
        }
    }
}
