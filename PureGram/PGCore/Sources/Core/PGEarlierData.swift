import Foundation

/// Builds up to 3740 used another code name, and it reached the phone in a few places: the name of
/// the folders with the settings and saved files, the class names of message attributes in the
/// database, and the prefix of a few stored ids. Everything that still has to recognize that data
/// takes the old spelling from here, so what a user saved survives the update.
///
/// Once nobody updates from such a build any more, this file and its uses can go.
public enum PGEarlierData {
    /// The folder's name before it became `folderName`.
    public static let earlierFolderName = PGEarlierData.text([0x67, 0x68, 0x6f, 0x73, 0x74, 0x67, 0x72, 0x61, 0x6d])
    /// What the names of the stored classes began with.
    public static let classPrefix = PGEarlierData.text([0x47, 0x47])
    /// What the stored ids began with (`<prefix>.localEdit`).
    public static let idPrefix = PGEarlierData.text([0x67, 0x67])

    /// The client's folder inside the App Group, an account's directory, Application Support and Caches.
    public static let folderName = "puregram"

    private static func text(_ bytes: [UInt8]) -> String {
        return String(decoding: bytes, as: UTF8.self)
    }

    /// Gives the client's folder inside `directory` its present name. A rename within one volume:
    /// instant and all or nothing, whatever the folder holds; a single failed lookup when there is
    /// nothing to do. Synchronous — call it before anything reads or creates the folder. Any process
    /// may come first; the others then find the folder in place.
    public static func moveFolder(in directory: String) {
        let source = (directory as NSString).appendingPathComponent(PGEarlierData.earlierFolderName)
        let target = (directory as NSString).appendingPathComponent(PGEarlierData.folderName)
        guard FileManager.default.fileExists(atPath: source) else {
            return
        }
        PGEarlierData.move(source, to: target)
    }

    /// When both exist (an older build was installed over a newer one for a while) the files that are
    /// missing in `target` go there and its own files stay as they are. False: something could not be
    /// moved; it stays in `source` for the next launch.
    @discardableResult
    private static func move(_ source: String, to target: String) -> Bool {
        let fileManager = FileManager.default
        if rename(source, target) == 0 {
            return true
        }
        var sourceIsDirectory: ObjCBool = false
        var targetIsDirectory: ObjCBool = false
        guard fileManager.fileExists(atPath: source, isDirectory: &sourceIsDirectory) else {
            // Another process was faster.
            return true
        }
        guard fileManager.fileExists(atPath: target, isDirectory: &targetIsDirectory), sourceIsDirectory.boolValue, targetIsDirectory.boolValue, let names = try? fileManager.contentsOfDirectory(atPath: source) else {
            return false
        }
        var isComplete = true
        for name in names {
            let child = (target as NSString).appendingPathComponent(name)
            var isDirectory: ObjCBool = false
            if fileManager.fileExists(atPath: child, isDirectory: &isDirectory), !isDirectory.boolValue {
                continue
            }
            if !PGEarlierData.move((source as NSString).appendingPathComponent(name), to: child) {
                isComplete = false
            }
        }
        if isComplete {
            try? fileManager.removeItem(atPath: source)
        }
        return isComplete
    }

    /// `ids` with every stored id of the earlier spelling in the present one; nil when there is none.
    public static func renamedIds(_ ids: [String]) -> [String]? {
        let earlier = PGEarlierData.idPrefix + "."
        guard ids.contains(where: { $0.hasPrefix(earlier) }) else {
            return nil
        }
        return ids.map { id in
            return id.hasPrefix(earlier) ? "pg." + String(id.dropFirst(earlier.count)) : id
        }
    }
}
