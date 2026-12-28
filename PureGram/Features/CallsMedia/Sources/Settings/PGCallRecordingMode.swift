import Foundation

/// What «Записывать звонки» records: one choice since 2026-10-27 instead of the two switches «аудиозвонки»
/// and «видеозвонки» (`calls.recordAudio`, `calls.recordVideo`). Foundation only: host-tested.
enum PGCallRecordingMode: String, CaseIterable {
    case off
    /// Every call as audio, also a call with video.
    case audio
    /// Every call as audio; once the call has video, the recording switches to video.
    case audioAndVideo

    /// The stored value as a mode; anything unknown is `off`.
    static func resolved(_ rawValue: String) -> PGCallRecordingMode {
        return PGCallRecordingMode(rawValue: rawValue) ?? .off
    }

    var isOn: Bool {
        return self != .off
    }

    var recordsVideo: Bool {
        return self == .audioAndVideo
    }
}
