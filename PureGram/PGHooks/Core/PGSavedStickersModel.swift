import Foundation

/// Favourite stickers beyond the server's limit: the server keeps the newest ones, `tail` are those only this phone has.
enum PGSavedStickersModel {
    static func merge<Id: Hashable>(server: [Id], local: [Id], tail: Set<Id>, serverLimit: Int) -> (list: [Id], tail: [Id]) {
        let serverIds = Set(server)
        // A full server list has pushed the older ones out; a shorter one lacks what was removed on another device.
        let isServerFull = server.count >= serverLimit
        let kept = local.filter { !serverIds.contains($0) && (isServerFull || tail.contains($0)) }
        return (server + kept, kept)
    }
}
