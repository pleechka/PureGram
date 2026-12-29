import Foundation

public enum PGFileName {
    /// What the user typed as a file name: without path separators, never empty, with the extension it had when the
    /// new name has none.
    public static func edited(_ text: String, original: String) -> String {
        let forbidden = CharacterSet(charactersIn: "/\\:").union(.controlCharacters).union(.newlines)
        let name = text.components(separatedBy: forbidden).joined(separator: "_").trimmingCharacters(in: .whitespaces)
        if name.trimmingCharacters(in: CharacterSet(charactersIn: ".")).isEmpty {
            return original
        }
        let pathExtension = (original as NSString).pathExtension
        if pathExtension.isEmpty || PGFileName.isExtension((name as NSString).pathExtension, original: pathExtension) {
            return name
        }
        return name.hasSuffix(".") ? name + pathExtension : name + "." + pathExtension
    }

    /// The «5» of «Report 1.5» is not one.
    private static func isExtension(_ value: String, original: String) -> Bool {
        if value == original {
            return true
        }
        return value.count <= 8 && value.contains(where: { $0.isLetter }) && value.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber) }
    }
}
