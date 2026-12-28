import Foundation
import UIKit
import AVFoundation
import AVKit
import PhotosUI
import UniformTypeIdentifiers
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramAudio
import AccountContext
import PresentationDataUtils
import PromptUI
import PGCore
import PGSettingsUI

// MARK: - Sounds

/// «Звуки в звонке › Библиотека»: add a sound from Files or from a video in Photos, listen, rename,
/// delete. The files stay in the container; the list is the registry's metadata.
func pgMakeSoundLibraryScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    return pgMakeMediaListScreen(context: context, content: {
        let items = PGCallSoundLibrary.shared.items.map { item in
            return PGMediaListItem(id: item.id, title: item.title)
        }
        return PGMediaListContent(title: PGStrings.Calls.Sounds.title, actions: [
            PGMediaListAction(id: "files", title: PGStrings.Calls.Sounds.addFromFiles, action: {
                PGSoundImport.pickFromFiles(context: context)
            }),
            PGMediaListAction(id: "photos", title: PGStrings.Calls.Sounds.addFromVideo, action: {
                PGSoundImport.pickVideo(context: context)
            })
        ], emptyText: PGStrings.Calls.Sounds.empty, footer: PGStrings.Calls.Sounds.footer, items: items)
    }, select: { id in
        guard let item = PGCallsMediaSettings.soundboardItems.value.first(where: { $0.id == id }) else {
            return
        }
        pgPresentMediaActionSheet(context: context, title: item.title, actions: [
            (PGStrings.Calls.Sounds.listen, false, {
                PGSoundPreviewPlayer.shared.play(item, audioSession: context.sharedContext.mediaManager.audioSession)
            }),
            (PGStrings.Calls.Sounds.rename, false, {
                menuContext.present(promptController(context: context, text: PGStrings.Calls.Sounds.renamePrompt, value: item.title, characterLimit: 64, apply: { value in
                    if let value = value {
                        PGCallSoundLibrary.shared.rename(item, title: value)
                    }
                }))
            }),
            (PGStrings.Calls.Sounds.delete, true, {
                PGSoundPreviewPlayer.shared.stop()
                PGCallSoundLibrary.shared.delete(item)
            })
        ], present: { menuContext.present($0) })
    })
}

/// Pickers for new sounds. Each delegate lives as long as its picker.
private enum PGSoundImport {
    private static var delegateKey: UInt8 = 0

    static func pickFromFiles(context: AccountContext) {
        let types: [UTType] = [.audio, .mp3, .mpeg4Audio, .wav, .aiff, .movie, .mpeg4Movie, .quickTimeMovie]
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: types, asCopy: true)
        picker.allowsMultipleSelection = false
        let delegate = PGSoundDocumentDelegate(context: context)
        picker.delegate = delegate
        objc_setAssociatedObject(picker, &PGSoundImport.delegateKey, delegate, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        PGCallsMediaUI.presentNative(picker)
    }

    static func pickVideo(context: AccountContext) {
        var configuration = PHPickerConfiguration()
        configuration.filter = .videos
        configuration.selectionLimit = 1
        configuration.preferredAssetRepresentationMode = .current
        let picker = PHPickerViewController(configuration: configuration)
        let delegate = PGSoundVideoPickerDelegate(context: context)
        picker.delegate = delegate
        objc_setAssociatedObject(picker, &PGSoundImport.delegateKey, delegate, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        PGCallsMediaUI.presentNative(picker)
    }

    static func finish(context: AccountContext, url: URL, title: String?, removeSource: Bool) {
        PGCallSoundLibrary.shared.importFile(at: url, suggestedTitle: title, completion: { item in
            if removeSource {
                try? FileManager.default.removeItem(at: url)
            }
            PGCallsMediaUI.toast(context: context, text: item == nil ? PGStrings.Calls.Sounds.importFailed : PGStrings.Calls.Sounds.imported)
        })
    }
}

private final class PGSoundDocumentDelegate: NSObject, UIDocumentPickerDelegate {
    private let context: AccountContext

    init(context: AccountContext) {
        self.context = context
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        guard let url = urls.first else {
            return
        }
        PGSoundImport.finish(context: self.context, url: url, title: url.deletingPathExtension().lastPathComponent, removeSource: true)
    }
}

private final class PGSoundVideoPickerDelegate: NSObject, PHPickerViewControllerDelegate {
    private let context: AccountContext

    init(context: AccountContext) {
        self.context = context
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let result = results.first else {
            return
        }
        let context = self.context
        let title = result.itemProvider.suggestedName
        result.itemProvider.loadFileRepresentation(forTypeIdentifier: UTType.movie.identifier, completionHandler: { url, _ in
            guard let url = url else {
                Queue.mainQueue().async {
                    PGCallsMediaUI.toast(context: context, text: PGStrings.Calls.Sounds.importFailed)
                }
                return
            }
            // The provider's file is deleted when this handler returns: keep a copy until imported.
            let copy = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent(UUID().uuidString + "." + (url.pathExtension.isEmpty ? "mov" : url.pathExtension))
            do {
                try FileManager.default.copyItem(at: url, to: copy)
            } catch {
                Queue.mainQueue().async {
                    PGCallsMediaUI.toast(context: context, text: PGStrings.Calls.Sounds.importFailed)
                }
                return
            }
            Queue.mainQueue().async {
                PGSoundImport.finish(context: context, url: copy, title: title, removeSource: true)
            }
        })
    }
}

/// «Прослушать» in the library: plays a sound locally through Telegram's audio session manager.
final class PGSoundPreviewPlayer: NSObject, AVAudioPlayerDelegate {
    static let shared = PGSoundPreviewPlayer()

    private var player: AVAudioPlayer?
    private var audioSessionDisposable: Disposable?

    func play(_ item: PGCallSoundItem, audioSession: ManagedAudioSession) {
        self.stop()
        guard let url = PGCallSoundLibrary.url(for: item), let player = try? AVAudioPlayer(contentsOf: url) else {
            return
        }
        player.delegate = self
        self.player = player
        self.audioSessionDisposable = audioSession.push(audioSessionType: .play(mixWithOthers: false), activate: { [weak self] _ in
            self?.player?.play()
        }, deactivate: { [weak self] _ in
            self?.player?.stop()
            return .complete()
        })
    }

    func stop() {
        self.player?.stop()
        self.player = nil
        self.audioSessionDisposable?.dispose()
        self.audioSessionDisposable = nil
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        if player === self.player {
            self.stop()
        }
    }
}

// MARK: - Recordings

/// «Записи звонков» of the menu's account: play, share, send to Saved Messages, delete. Nothing
/// leaves the device unless one of these buttons is pressed.
func pgMakeCallRecordingsScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    let accountId = menuContext.accountID
    let basePath = context.account.basePath
    return pgMakeMediaListScreen(context: context, content: {
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: presentationData.strings.baseLanguageCode)
        formatter.dateStyle = .short
        formatter.timeStyle = .short
        let items = PGCallsMediaSettings.recordings.value(for: accountId).map { item -> PGMediaListItem in
            let title = item.peerTitle.isEmpty ? PGStrings.Calls.Recordings.unknownPeer : item.peerTitle
            let kind = item.kind == .video ? PGStrings.Calls.Recordings.video : PGStrings.Calls.Recordings.audio
            let label = PGStrings.Calls.Recordings.itemLabel(kind: kind, date: formatter.string(from: Date(timeIntervalSince1970: item.startDate)), duration: PGCallsMediaUI.durationText(item.duration), size: PGCallsMediaUI.sizeText(item.size))
            return PGMediaListItem(id: item.id, title: title, label: label)
        }
        return PGMediaListContent(title: PGStrings.Calls.Recordings.title, actions: [], emptyText: PGStrings.Calls.Recordings.empty, footer: PGStrings.Calls.Recordings.footer, items: items)
    }, select: { id in
        guard let item = PGCallsMediaSettings.recordings.value(for: accountId).first(where: { $0.id == id }) else {
            return
        }
        let url = PGCallRecordingStorage.url(basePath: basePath, item: item)
        pgPresentMediaActionSheet(context: context, title: nil, actions: [
            (PGStrings.Calls.Recordings.play, false, {
                PGCallsMediaUI.presentNative(PGSystemPlayerController(url: url, audioSession: context.sharedContext.mediaManager.audioSession))
            }),
            (PGStrings.Calls.Recordings.share, false, {
                PGCallsMediaUI.presentNative(UIActivityViewController(activityItems: [url], applicationActivities: nil))
            }),
            (PGStrings.Calls.Recordings.sendToSaved, false, {
                PGCallRecordingsActions.sendToSavedMessages(context: context, item: item, url: url)
            }),
            (PGStrings.Calls.Recordings.delete, true, {
                PGCallRecordingsActions.delete(item, accountId: accountId, url: url)
            })
        ], present: { menuContext.present($0) })
    })
}

enum PGCallRecordingsActions {
    /// Explicit user action only: the file goes to the account's own Saved Messages.
    static func sendToSavedMessages(context: AccountContext, item: PGCallRecordingItem, url: URL) {
        guard FileManager.default.fileExists(atPath: url.path) else {
            PGCallsMediaUI.toast(context: context, text: PGStrings.Calls.Recordings.missing)
            return
        }
        let id = Int64.random(in: Int64.min ... Int64.max)
        let title = item.peerTitle.isEmpty ? PGStrings.Calls.Recordings.unknownPeer : item.peerTitle
        var attributes: [TelegramMediaFileAttribute] = [.FileName(fileName: url.lastPathComponent)]
        let mimeType: String
        switch item.kind {
        case .audio:
            mimeType = "audio/mp4"
            attributes.append(.Audio(isVoice: false, duration: Int(item.duration.rounded()), title: title, performer: nil, waveform: nil))
        case .video:
            mimeType = "video/mp4"
            attributes.append(.Video(duration: item.duration, size: PixelDimensions(width: Int32(PGCallRecorder.videoSize.width), height: Int32(PGCallRecorder.videoSize.height)), flags: [.supportsStreaming], preloadSize: nil, coverTime: nil, videoCodec: nil))
        }
        let file = TelegramMediaFile(fileId: EngineMedia.Id(namespace: Namespaces.Media.LocalFile, id: id), partialReference: nil, resource: LocalFileReferenceMediaResource(localFilePath: url.path, randomId: id, isUniquelyReferencedTemporaryFile: false, size: item.size), previewRepresentations: [], videoThumbnails: [], immediateThumbnailData: nil, mimeType: mimeType, size: item.size, attributes: attributes, alternativeRepresentations: [])
        let message: EnqueueMessage = .message(text: "", attributes: [], inlineStickers: [:], mediaReference: .standalone(media: file), threadId: nil, replyToMessageId: nil, replyToStoryId: nil, localGroupingKey: nil, correlationId: nil, bubbleUpEmojiOrStickersets: [])
        let _ = enqueueMessages(account: context.account, peerId: context.account.peerId, messages: [message]).start()
        PGCallsMediaUI.toast(context: context, text: PGStrings.Calls.Recordings.sent)
    }

    static func delete(_ item: PGCallRecordingItem, accountId: PGAccountID, url: URL) {
        var items = PGCallsMediaSettings.recordings.value(for: accountId)
        items.removeAll(where: { $0.id == item.id })
        PGCallsMediaSettings.recordings.set(items, for: accountId)
        Queue.concurrentDefaultQueue().async {
            try? FileManager.default.removeItem(at: url)
        }
    }
}
