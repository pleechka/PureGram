import Foundation
import AccountContext
import TelegramAudio
import PGCore
import PGHooks
import PGFeaturesShared

/// Entry point of the PGVoice feature module. Owner: W3-1.
public enum PGVoiceModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        // Settings are declared by PGVoiceShared (PGFeaturesShared): upstream modules read them.
        PGVoiceMenu.register()

        // The voice changer: recorder (voice messages), round video audio stage, calls.
        PGVoiceMorphHooks.register()
        // «Всегда встроенный микрофон» (SG-F3), read by ManagedAudioSession while recording.
        PGAudioSessionHooks.prefersBuiltInMicrophoneForRecording.register({
            return PGVoiceSettings.builtInMicrophone.value
        }, order: 100)
        // Auto-transcription of own voice messages and round videos.
        PGAutoTranscription.register()

        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            let sharedContext = context.sharedContext
            PGVoiceAccounts.shared.start(sharedContext: sharedContext)
            PGVoiceCallEffectController.shared.start(sharedContext: sharedContext)
            PGVoiceKeepMusic.shared.start(sharedContext: sharedContext)
        }, order: 300)

        // Publishes the playback equalizer's parameters (one subscription for the process).
        PGVoiceEqualizer.start()
    }
}
