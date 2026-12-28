import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore

/// Earlier photos of people as files in `<account>/puregram/people`: once a photo is replaced Telegram's
/// cache may drop it at any time.
public enum PGPeoplePhotos {
    private static func directory(_ basePath: String) -> String {
        return basePath + "/puregram/people"
    }

    private static func prefix(_ peerId: PeerId) -> String {
        return "\(peerId.pgKey.namespace)_\(peerId.pgKey.id)_"
    }

    /// Where the photo is, whether or not it is there.
    public static func path(basePath: String, peerId: PeerId, photoId: String) -> String {
        return PGPeoplePhotos.directory(basePath) + "/" + PGPeoplePhotos.prefix(peerId) + photoId + ".jpg"
    }

    /// nil = Telegram keeps the photo in a way that has no id, or it is a photo the user set for the contact.
    static func photoId(_ user: TelegramUser) -> String? {
        guard let representation = user.photo.last else {
            return ""
        }
        if representation.isPersonal {
            return nil
        }
        return (representation.resource as? CloudPeerPhotoSizeMediaResource)?.photoId.map { "\($0)" }
    }

    /// The best cached size of a photo that is being replaced.
    static func keep(_ user: TelegramUser, mediaBox: MediaBox, basePath: String) {
        guard let photoId = PGPeoplePhotos.photoId(user), !photoId.isEmpty else {
            return
        }
        let path = PGPeoplePhotos.path(basePath: basePath, peerId: user.id, photoId: photoId)
        if FileManager.default.fileExists(atPath: path) {
            return
        }
        for representation in user.photo.reversed() {
            if let source = mediaBox.completedResourcePath(representation.resource) {
                PGPeoplePhotos.copy(from: source, to: path, basePath: basePath)
                return
            }
        }
    }

    /// The new photo in full, ahead of the day it is replaced too.
    static func load(_ user: TelegramUser, mediaBox: MediaBox, basePath: String, queue: Queue) -> Signal<Never, NoError> {
        guard let photoId = PGPeoplePhotos.photoId(user), !photoId.isEmpty, let representation = user.photo.last, let peer = PeerReference(user) else {
            return .complete()
        }
        let path = PGPeoplePhotos.path(basePath: basePath, peerId: user.id, photoId: photoId)
        let fetch = fetchedMediaResource(mediaBox: mediaBox, userLocation: .peer(user.id), userContentType: .avatar, reference: .avatar(peer: peer, resource: representation.resource))
        return Signal<Never, NoError> { subscriber in
            let fetchDisposable = fetch.start()
            let dataDisposable = (mediaBox.resourceData(representation.resource)
            |> filter { $0.complete }
            |> take(1)
            |> timeout(60.0, queue: queue, alternate: .complete())
            |> deliverOn(queue)).start(next: { data in
                PGPeoplePhotos.copy(from: data.path, to: path, basePath: basePath)
            }, completed: {
                subscriber.putCompletion()
            })
            return ActionDisposable {
                fetchDisposable.dispose()
                dataDisposable.dispose()
            }
        }
    }

    /// The photos of a person, or of everyone (`peerId` nil).
    static func remove(basePath: String, peerId: PeerId?) {
        let directory = PGPeoplePhotos.directory(basePath)
        guard let peerId else {
            let _ = try? FileManager.default.removeItem(atPath: directory)
            return
        }
        let prefix = PGPeoplePhotos.prefix(peerId)
        for name in (try? FileManager.default.contentsOfDirectory(atPath: directory)) ?? [] where name.hasPrefix(prefix) {
            let _ = try? FileManager.default.removeItem(atPath: directory + "/" + name)
        }
    }

    private static func copy(from source: String, to path: String, basePath: String) {
        let directory = PGPeoplePhotos.directory(basePath)
        if !FileManager.default.fileExists(atPath: directory) {
            let _ = try? FileManager.default.createDirectory(atPath: directory, withIntermediateDirectories: true, attributes: nil)
            var url = URL(fileURLWithPath: directory)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? url.setResourceValues(values)
        }
        let _ = try? FileManager.default.removeItem(atPath: path)
        let _ = try? FileManager.default.copyItem(atPath: source, toPath: path)
    }
}
