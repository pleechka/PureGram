import Foundation
import AVFoundation
import SwiftSignalKit
import PGCore

/// The soundboard's sounds: files in the container, metadata (`PGCallSoundItem`) in the settings
/// registry — one source of truth each. Decoded clips (mono Int16, 48 kHz, at most 60 s) are cached
/// in memory with a size limit, least recently used out first.
final class PGCallSoundLibrary {
    static let shared = PGCallSoundLibrary()

    static let clipSampleRate: Int32 = 48000
    static let maximumClipDuration: Double = 60.0
    /// ≈ 4 clips of a minute; a clip is 5.8 MB at most.
    static let cacheLimitBytes = 24 * 1024 * 1024

    private let queue = Queue(name: "org.puregram.soundboard")
    private var cache: [(id: String, data: Data)] = []
    private var cacheBytes = 0

    private init() {
    }

    /// `<appGroup>/puregram/calls/sounds`, created on demand.
    static var directory: String? {
        guard let appGroupPath = PGCore.environment?.appGroupPath else {
            return nil
        }
        return appGroupPath + "/puregram/calls/sounds"
    }

    static func url(for item: PGCallSoundItem) -> URL? {
        guard let directory = PGCallSoundLibrary.directory else {
            return nil
        }
        return URL(fileURLWithPath: directory).appendingPathComponent(item.fileName)
    }

    /// Items whose files exist (an item whose file is gone is not offered).
    var items: [PGCallSoundItem] {
        return PGCallsMediaSettings.soundboardItems.value.filter { item in
            guard let url = PGCallSoundLibrary.url(for: item) else {
                return false
            }
            return FileManager.default.fileExists(atPath: url.path)
        }
    }

    // MARK: Import / delete

    /// Copies an audio file (or the audio track of a video) into the library. Off the main thread;
    /// `completion` on the main thread with the new item, or nil if the file has no usable audio.
    func importFile(at sourceURL: URL, suggestedTitle: String?, completion: @escaping (PGCallSoundItem?) -> Void) {
        self.queue.async {
            guard let directory = PGCallSoundLibrary.directory else {
                Queue.mainQueue().async {
                    completion(nil)
                }
                return
            }
            try? FileManager.default.createDirectory(atPath: directory, withIntermediateDirectories: true)
            let id = UUID().uuidString
            let title = (suggestedTitle?.isEmpty == false ? suggestedTitle : nil) ?? sourceURL.deletingPathExtension().lastPathComponent
            let asset = AVURLAsset(url: sourceURL)
            let videoExtensions: Set<String> = ["mp4", "m4v", "mov", "3gp", "3g2", "mkv", "webm", "avi"]
            if videoExtensions.contains(sourceURL.pathExtension.lowercased()) {
                // Only the audio track is kept.
                let destination = URL(fileURLWithPath: directory).appendingPathComponent(id + ".m4a")
                guard let export = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else {
                    Queue.mainQueue().async {
                        completion(nil)
                    }
                    return
                }
                export.outputURL = destination
                export.outputFileType = .m4a
                export.timeRange = CMTimeRange(start: .zero, duration: CMTime(seconds: PGCallSoundLibrary.maximumClipDuration, preferredTimescale: 600))
                export.exportAsynchronously {
                    let success = export.status == .completed
                    Queue.mainQueue().async {
                        if success {
                            completion(PGCallSoundLibrary.add(PGCallSoundItem(id: id, title: title, fileName: id + ".m4a", createdAt: Date().timeIntervalSince1970)))
                        } else {
                            try? FileManager.default.removeItem(at: destination)
                            completion(nil)
                        }
                    }
                }
                return
            }
            let pathExtension = sourceURL.pathExtension.isEmpty ? "dat" : sourceURL.pathExtension.lowercased()
            let fileName = id + "." + pathExtension
            let destination = URL(fileURLWithPath: directory).appendingPathComponent(fileName)
            do {
                try FileManager.default.copyItem(at: sourceURL, to: destination)
            } catch {
                Queue.mainQueue().async {
                    completion(nil)
                }
                return
            }
            // Make sure it is audio we can decode before it shows up in the list.
            guard PGCallSoundLibrary.decode(url: destination) != nil else {
                try? FileManager.default.removeItem(at: destination)
                Queue.mainQueue().async {
                    completion(nil)
                }
                return
            }
            Queue.mainQueue().async {
                completion(PGCallSoundLibrary.add(PGCallSoundItem(id: id, title: title, fileName: fileName, createdAt: Date().timeIntervalSince1970)))
            }
        }
    }

    private static func add(_ item: PGCallSoundItem) -> PGCallSoundItem {
        var items = PGCallsMediaSettings.soundboardItems.value
        items.append(item)
        PGCallsMediaSettings.soundboardItems.set(items)
        return item
    }

    /// Main thread.
    func delete(_ item: PGCallSoundItem) {
        var items = PGCallsMediaSettings.soundboardItems.value
        items.removeAll(where: { $0.id == item.id })
        PGCallsMediaSettings.soundboardItems.set(items)
        let url = PGCallSoundLibrary.url(for: item)
        self.queue.async {
            if let index = self.cache.firstIndex(where: { $0.id == item.id }) {
                self.cacheBytes -= self.cache[index].data.count
                self.cache.remove(at: index)
            }
            if let url = url {
                try? FileManager.default.removeItem(at: url)
            }
        }
    }

    /// Main thread.
    func rename(_ item: PGCallSoundItem, title: String) {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return
        }
        var items = PGCallsMediaSettings.soundboardItems.value
        if let index = items.firstIndex(where: { $0.id == item.id }) {
            items[index].title = trimmed
            PGCallsMediaSettings.soundboardItems.set(items)
        }
    }

    // MARK: Decoding

    /// The clip's samples (mono Int16 at 48 kHz), from the cache or decoded off the main thread.
    func clip(for item: PGCallSoundItem) -> Signal<Data?, NoError> {
        return Signal { subscriber in
            self.queue.async {
                if let index = self.cache.firstIndex(where: { $0.id == item.id }) {
                    let entry = self.cache.remove(at: index)
                    self.cache.insert(entry, at: 0)
                    subscriber.putNext(entry.data)
                    subscriber.putCompletion()
                    return
                }
                guard let url = PGCallSoundLibrary.url(for: item), let data = PGCallSoundLibrary.decode(url: url) else {
                    subscriber.putNext(nil)
                    subscriber.putCompletion()
                    return
                }
                self.cache.insert((item.id, data), at: 0)
                self.cacheBytes += data.count
                while self.cacheBytes > PGCallSoundLibrary.cacheLimitBytes, self.cache.count > 1 {
                    let removed = self.cache.removeLast()
                    self.cacheBytes -= removed.data.count
                }
                subscriber.putNext(data)
                subscriber.putCompletion()
            }
            return EmptyDisposable
        }
    }

    private static func decode(url: URL) -> Data? {
        guard let file = try? AVAudioFile(forReading: url) else {
            return nil
        }
        guard let targetFormat = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: Double(PGCallSoundLibrary.clipSampleRate), channels: 1, interleaved: true), let converter = AVAudioConverter(from: file.processingFormat, to: targetFormat) else {
            return nil
        }
        let maximumFrames = AVAudioFrameCount(Double(PGCallSoundLibrary.clipSampleRate) * PGCallSoundLibrary.maximumClipDuration)
        let chunkFrames: AVAudioFrameCount = 8192
        guard let inputBuffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: chunkFrames) else {
            return nil
        }
        var result = Data()
        var isDone = false
        while !isDone && AVAudioFrameCount(result.count / 2) < maximumFrames {
            guard let outputBuffer = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: chunkFrames) else {
                return nil
            }
            var error: NSError?
            let status = converter.convert(to: outputBuffer, error: &error, withInputFrom: { _, outStatus in
                do {
                    try file.read(into: inputBuffer, frameCount: chunkFrames)
                } catch {
                    outStatus.pointee = .endOfStream
                    return nil
                }
                if inputBuffer.frameLength == 0 {
                    outStatus.pointee = .endOfStream
                    return nil
                }
                outStatus.pointee = .haveData
                return inputBuffer
            })
            if status == .error || error != nil {
                return result.isEmpty ? nil : result
            }
            if outputBuffer.frameLength > 0, let channel = outputBuffer.int16ChannelData?[0] {
                result.append(UnsafeBufferPointer(start: channel, count: Int(outputBuffer.frameLength)))
            }
            if status == .endOfStream {
                isDone = true
            }
        }
        let limitBytes = Int(maximumFrames) * 2
        if result.count > limitBytes {
            result = result.prefix(limitBytes)
        }
        return result.isEmpty ? nil : result
    }
}
