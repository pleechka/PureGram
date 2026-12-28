import Foundation
import UIKit
import Display
import TelegramCore
import AccountContext
import PromptUI
import PresentationDataUtils
import PGCore
import PGSettingsUI
import PGCameraPipeline
import PGFeaturesShared

/// Menu rows of the zone: «Медиа и звонки › Кружки и камера» (masks, round video settings, gallery,
/// photo watermark), the «Маски и камера» section of «Звонки», «Приватность › Анонимный режим».
/// Every row is a binding to a registry setting: writing it rebuilds the screen, nothing else.
enum PGCameraMasksMenu {
    static let tab = PGMenuTabID.mediaCameraVideoMessages

    static let sectionQuality = PGMenuSectionID("media.cameraVideoMessages.quality")
    static let sectionCamera = PGMenuSectionID("media.cameraVideoMessages.camera")
    static let sectionRecording = PGMenuSectionID("media.cameraVideoMessages.recording")
    static let sectionSound = PGMenuSectionID("media.cameraVideoMessages.sound")
    static let sectionWatermark = PGMenuSectionID("media.cameraVideoMessages.watermark")
    static let sectionGallery = PGMenuSectionID("media.cameraVideoMessages.gallery")
    static let sectionPhotoWatermark = PGMenuSectionID("media.cameraVideoMessages.photoWatermark")
    static let sectionReset = PGMenuSectionID("media.cameraVideoMessages.reset")
    static let sectionCalls = PGMenuSectionID("media.calls.cameraMasks")

    static let masksTab = PGMenuTabID("cameraMasks.masks")
    static let studioTab = PGMenuTabID("cameraMasks.studio")
    static let virtualCameraTab = PGMenuTabID("cameraMasks.virtualCamera")

    static func register() {
        PGCameraMasksMenu.registerSections()
        PGCameraMasksMenu.registerPreview()
        PGCameraMasksMenu.registerMasks()
        PGCameraMasksMenu.registerQuality()
        PGCameraMasksMenu.registerCamera()
        PGCameraMasksMenu.registerRecording()
        PGCameraMasksMenu.registerSound()
        PGCameraMasksMenu.registerWatermark()
        PGCameraMasksMenu.registerGallery()
        PGCameraMasksMenu.registerPhotoWatermark()
        PGCameraMasksMenu.registerReset()
        PGCameraMasksMenu.registerCalls()
        PGCameraMasksMenu.registerAnonymousMode()
    }

    private static func registerSections() {
        let screen = PGMenuScreenID.tab(PGCameraMasksMenu.tab)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionQuality, screen: screen, order: 300, header: { PGStrings.CameraMasks.Round.Section.quality }, footer: { _ in PGStrings.CameraMasks.Round.qualityFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionCamera, screen: screen, order: 400, header: { PGStrings.CameraMasks.Round.Section.camera }, footer: { _ in PGStrings.CameraMasks.Round.cameraFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionRecording, screen: screen, order: 500, header: { PGStrings.CameraMasks.Round.Section.recording }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionSound, screen: screen, order: 600, header: { PGStrings.CameraMasks.Round.Section.sound }, footer: { _ in PGStrings.CameraMasks.Round.soundFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionWatermark, screen: screen, order: 700, header: { PGStrings.CameraMasks.Round.Section.watermark }, footer: { _ in PGStrings.CameraMasks.Round.watermarkFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionGallery, screen: screen, order: 800, header: { PGStrings.CameraMasks.Round.Section.gallery }, footer: { _ in PGStrings.CameraMasks.Round.galleryFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionPhotoWatermark, screen: screen, order: 900, header: { PGStrings.CameraMasks.Photo.section }, footer: { _ in PGStrings.CameraMasks.Photo.footer }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionReset, screen: screen, order: 1000))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGCameraMasksMenu.sectionCalls, screen: .tab(.mediaCalls), order: 800, header: { PGStrings.CameraMasks.Calls.section }, footer: { _ in PGStrings.CameraMasks.Calls.footer }))
    }

    private static func registerPreview() {
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.preview",
            section: .preview(of: PGCameraMasksMenu.tab),
            order: 100,
            title: { "" },
            kind: .preview(.custom(height: 236.0, make: { _ in
                return PGRoundVideoPreviewView(frame: .zero)
            }))
        ))
    }

    // MARK: Masks

    private static func registerMasks() {
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.masks.enabled",
            section: .main(of: PGCameraMasksMenu.tab),
            order: 100,
            title: { PGStrings.CameraMasks.Masks.enabled },
            subtitle: { PGStrings.CameraMasks.Masks.enabledInfo },
            kind: .toggle(.global(PGMaskSettings.enabled)),
            searchKeywords: { [PGStrings.CameraMasks.Masks.keywords] }
        ))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: PGCameraMasksMenu.masksTab,
                parent: .tab(PGCameraMasksMenu.tab),
                title: { PGStrings.CameraMasks.Masks.title },
                makeScreen: { context in
                    return pgMakeMaskLibraryScreen(context: context.context, target: .current)
                },
                searchKeywords: { [PGStrings.CameraMasks.Masks.keywords] }
            ),
            linkIn: .main(of: PGCameraMasksMenu.tab),
            order: 200,
            subtitle: { PGStrings.CameraMasks.Masks.chooseInfo },
            icon: .system("theatermasks"),
            label: { context in
                return PGMaskEngine.title(PGMaskSelection(storage: PGMaskSettings.selection.value))
            }
        )
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: PGCameraMasksMenu.studioTab,
                parent: .tab(PGCameraMasksMenu.tab),
                title: { PGStrings.CameraMasks.Studio.title },
                makeScreen: { context in
                    return pgMakeMaskStudioHome(context: context.context)
                },
                searchKeywords: { [PGStrings.CameraMasks.Studio.keywords] }
            ),
            linkIn: .main(of: PGCameraMasksMenu.tab),
            order: 300,
            subtitle: { PGStrings.CameraMasks.Studio.info },
            icon: .system("paintbrush"),
            label: { _ in
                let count = PGMaskStore.shared.currentEntries.count
                return count > 0 ? "\(count)" : nil
            }
        )
    }

    // MARK: Quality

    private static func registerQuality() {
        let section = PGCameraMasksMenu.sectionQuality
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.resolution",
            section: section,
            order: 100,
            title: { PGStrings.CameraMasks.Round.resolution },
            kind: .choice(.global(PGRoundVideoSettings.resolution), options: [
                PGMenuChoiceOption(value: "standard", title: { PGStrings.CameraMasks.Round.asTelegram }),
                PGMenuChoiceOption(value: "400", title: { PGStrings.CameraMasks.Round.side(side: "400") }),
                PGMenuChoiceOption(value: "512", title: { PGStrings.CameraMasks.Round.side(side: "512") }),
                PGMenuChoiceOption(value: "640", title: { PGStrings.CameraMasks.Round.side(side: "640") })
            ]),
            searchKeywords: { [PGStrings.CameraMasks.Round.qualityKeywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.bitrate",
            section: section,
            order: 200,
            title: { PGStrings.CameraMasks.Round.bitrate },
            kind: .slider(.global(PGRoundVideoSettings.bitrate), range: 0.0 ... 4000.0, step: 500.0, format: { value in
                if value < 500.0 {
                    return PGStrings.CameraMasks.Round.asTelegram
                }
                // What is really recorded: above Telegram's size limit the bitrate is lowered
                // (PGRoundVideoConfig.recording), so the slider says so instead of the chosen value.
                if let maximum = PGRoundVideoServerLimits.maximumVideoKbps(audioKbps: PGRoundVideoServerLimits.audioKbps), Double(maximum) < min(4000.0, value) {
                    return PGStrings.CameraMasks.Round.bitrateLimited(value: String(format: "%.1f", Double(maximum) / 1000.0))
                }
                return PGStrings.CameraMasks.Round.bitrateValue(value: String(format: "%.1f", value / 1000.0))
            })
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.codec",
            section: section,
            order: 300,
            title: { PGStrings.CameraMasks.Round.codec },
            kind: .choice(.global(PGRoundVideoSettings.codec), options: [
                PGMenuChoiceOption(value: PGRoundVideoCodec.h264.rawValue, title: { PGStrings.CameraMasks.Round.codecH264 }),
                PGMenuChoiceOption(value: PGRoundVideoCodec.hevc.rawValue, title: { PGStrings.CameraMasks.Round.codecHevc })
            ])
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.frameRate",
            section: section,
            order: 400,
            title: { PGStrings.CameraMasks.Round.frameRate },
            subtitle: { PGStrings.CameraMasks.Round.frameRateInfo },
            kind: .choice(.global(PGRoundVideoSettings.frameRate), options: [
                PGMenuChoiceOption(value: "30", title: { PGStrings.CameraMasks.Round.fps(fps: "30") }),
                PGMenuChoiceOption(value: "60", title: { PGStrings.CameraMasks.Round.fps(fps: "60") })
            ])
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.stabilization",
            section: section,
            order: 500,
            title: { PGStrings.CameraMasks.Round.stabilization },
            kind: .choice(.global(PGRoundVideoSettings.stabilization), options: [
                PGMenuChoiceOption(value: PGRoundVideoStabilization.standard.rawValue, title: { PGStrings.CameraMasks.Round.stabilizationStandard }),
                PGMenuChoiceOption(value: PGRoundVideoStabilization.off.rawValue, title: { PGStrings.CameraMasks.Round.stabilizationOff }),
                PGMenuChoiceOption(value: PGRoundVideoStabilization.cinematic.rawValue, title: { PGStrings.CameraMasks.Round.stabilizationCinematic })
            ])
        ))
    }

    // MARK: Camera

    private static func registerCamera() {
        let section = PGCameraMasksMenu.sectionCamera
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.rearCamera",
            section: section,
            order: 100,
            title: { PGStrings.CameraMasks.Round.rearCamera },
            subtitle: { PGStrings.CameraMasks.Round.rearCameraInfo },
            kind: .toggle(.global(PGRoundVideoSettings.startWithRearCamera))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.startZoom",
            section: section,
            order: 200,
            title: { PGStrings.CameraMasks.Round.startZoom },
            kind: .choice(.global(PGRoundVideoSettings.startZoom), options: [
                PGMenuChoiceOption(value: PGRoundVideoStartZoom.one.rawValue, title: { PGStrings.CameraMasks.Round.zoomOne }),
                PGMenuChoiceOption(value: PGRoundVideoStartZoom.two.rawValue, title: { PGStrings.CameraMasks.Round.zoomTwo }),
                PGMenuChoiceOption(value: PGRoundVideoStartZoom.last.rawValue, title: { PGStrings.CameraMasks.Round.zoomLast })
            ])
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.rememberZoom",
            section: section,
            order: 300,
            title: { PGStrings.CameraMasks.Round.rememberZoom },
            subtitle: { PGStrings.CameraMasks.Round.rememberZoomInfo },
            kind: .toggle(.global(PGRoundVideoSettings.rememberZoom))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.zoomSlider",
            section: section,
            order: 400,
            title: { PGStrings.CameraMasks.Round.zoomSlider },
            subtitle: { PGStrings.CameraMasks.Round.zoomSliderInfo },
            kind: .toggle(.global(PGRoundVideoSettings.zoomSlider))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.rearHalfZoom",
            section: section,
            order: 450,
            title: { PGStrings.CameraMasks.Round.rearHalfZoom },
            subtitle: { PGStrings.CameraMasks.Round.rearHalfZoomInfo },
            kind: .toggle(.global(PGRoundVideoSettings.rearHalfZoom)),
            isVisible: { _ in PGRoundVideoConfig.hasUltraWideCamera }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.flipAnimation",
            section: section,
            order: 500,
            title: { PGStrings.CameraMasks.Round.flipAnimation },
            subtitle: { PGStrings.CameraMasks.Round.flipAnimationInfo },
            kind: .toggle(.global(PGRoundVideoSettings.flipAnimation))
        ))
    }

    // MARK: Recording

    private static func registerRecording() {
        let section = PGCameraMasksMenu.sectionRecording
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.countdown", section: section, order: 100, title: { PGStrings.CameraMasks.Round.countdown }, subtitle: { PGStrings.CameraMasks.Round.countdownInfo }, kind: .toggle(.global(PGRoundVideoSettings.countdown))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.viewOnce", section: section, order: 200, title: { PGStrings.CameraMasks.Round.viewOnce }, subtitle: { PGStrings.CameraMasks.Round.viewOnceInfo }, kind: .toggle(.global(PGRoundVideoSettings.viewOnceByDefault))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.sendAsVideo", section: section, order: 300, title: { PGStrings.CameraMasks.Round.sendAsVideo }, subtitle: { PGStrings.CameraMasks.Round.sendAsVideoInfo }, kind: .toggle(.global(PGRoundVideoSettings.sendAsRegularVideo))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.saveToGallery", section: section, order: 400, title: { PGStrings.CameraMasks.Round.saveToGallery }, subtitle: { PGStrings.CameraMasks.Round.saveToGalleryInfo }, kind: .toggle(.global(PGRoundVideoSettings.saveCopyToGallery))))
    }

    // MARK: Sound

    private static func registerSound() {
        let section = PGCameraMasksMenu.sectionSound
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.microphone",
            section: section,
            order: 100,
            title: { PGStrings.CameraMasks.Round.microphone },
            kind: .choice(.global(PGRoundVideoSettings.microphoneMode), options: [
                PGMenuChoiceOption(value: PGRoundVideoMicrophoneMode.standard.rawValue, title: { PGStrings.CameraMasks.Round.asTelegram }),
                PGMenuChoiceOption(value: PGRoundVideoMicrophoneMode.videoRecording.rawValue, title: { PGStrings.CameraMasks.Round.microphoneVideo }),
                PGMenuChoiceOption(value: PGRoundVideoMicrophoneMode.voiceChat.rawValue, title: { PGStrings.CameraMasks.Round.microphoneVoice })
            ])
        ))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.normalize", section: section, order: 200, title: { PGStrings.CameraMasks.Round.normalize }, subtitle: { PGStrings.CameraMasks.Round.normalizeInfo }, kind: .toggle(.global(PGRoundVideoSettings.normalizeAudio))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.mute", section: section, order: 300, title: { PGStrings.CameraMasks.Round.mute }, subtitle: { PGStrings.CameraMasks.Round.muteInfo }, kind: .toggle(.global(PGRoundVideoSettings.muteAudio))))
    }

    // MARK: Watermark (round)

    static func fontOptions() -> [PGMenuChoiceOption] {
        return [
            PGMenuChoiceOption(value: PGWatermarkFont.regular.rawValue, title: { PGStrings.CameraMasks.Watermark.fontRegular }),
            PGMenuChoiceOption(value: PGWatermarkFont.bold.rawValue, title: { PGStrings.CameraMasks.Watermark.fontBold }),
            PGMenuChoiceOption(value: PGWatermarkFont.mono.rawValue, title: { PGStrings.CameraMasks.Watermark.fontMono }),
            PGMenuChoiceOption(value: PGWatermarkFont.italic.rawValue, title: { PGStrings.CameraMasks.Watermark.fontItalic })
        ]
    }

    static func colorOptions() -> [PGMenuChoiceOption] {
        return [
            PGMenuChoiceOption(value: PGWatermarkColor.white.rawValue, title: { PGStrings.CameraMasks.Watermark.colorWhite }),
            PGMenuChoiceOption(value: PGWatermarkColor.black.rawValue, title: { PGStrings.CameraMasks.Watermark.colorBlack }),
            PGMenuChoiceOption(value: PGWatermarkColor.red.rawValue, title: { PGStrings.CameraMasks.Watermark.colorRed }),
            PGMenuChoiceOption(value: PGWatermarkColor.yellow.rawValue, title: { PGStrings.CameraMasks.Watermark.colorYellow })
        ]
    }

    /// A row that edits a text setting in a prompt.
    static func textRow(id: String, section: PGMenuSectionID, order: Int, title: @escaping () -> String, prompt: @escaping () -> String, setting: PGSetting<String>, limit: Int, isVisible: ((PGMenuContext) -> Bool)?) -> PGMenuRow {
        return PGMenuRow(
            id: id,
            section: section,
            order: order,
            title: title,
            kind: .action({ context in
                context.present(promptController(context: context.context, text: prompt(), value: setting.value, placeholder: PGStrings.CameraMasks.Watermark.placeholder, characterLimit: limit, apply: { value in
                    if let value {
                        setting.set(value.trimmingCharacters(in: .whitespacesAndNewlines))
                    }
                }))
            }),
            isVisible: isVisible,
            label: { _ in
                let value = setting.value
                return value.isEmpty ? PGStrings.CameraMasks.Watermark.noText : value
            }
        )
    }

    private static func registerWatermark() {
        let section = PGCameraMasksMenu.sectionWatermark
        let isOn: (PGMenuContext) -> Bool = { _ in
            return PGRoundVideoSettings.watermark.value
        }
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.watermark", section: section, order: 100, title: { PGStrings.CameraMasks.Round.watermark }, kind: .toggle(.global(PGRoundVideoSettings.watermark)), searchKeywords: { [PGStrings.CameraMasks.Watermark.keywords] }))
        PGMenuRegistry.register(PGCameraMasksMenu.textRow(id: "cameraMasks.roundVideo.watermarkText", section: section, order: 200, title: { PGStrings.CameraMasks.Watermark.text }, prompt: { PGStrings.CameraMasks.Watermark.textPrompt }, setting: PGRoundVideoSettings.watermarkText, limit: 48, isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.watermarkPosition",
            section: section,
            order: 300,
            title: { PGStrings.CameraMasks.Watermark.position },
            kind: .choice(.global(PGRoundVideoSettings.watermarkPosition), options: [
                PGMenuChoiceOption(value: PGRoundWatermarkPosition.bottom.rawValue, title: { PGStrings.CameraMasks.Watermark.positionBottom }),
                PGMenuChoiceOption(value: PGRoundWatermarkPosition.top.rawValue, title: { PGStrings.CameraMasks.Watermark.positionTop }),
                PGMenuChoiceOption(value: PGRoundWatermarkPosition.center.rawValue, title: { PGStrings.CameraMasks.Watermark.positionCenter })
            ]),
            isVisible: isOn
        ))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.watermarkFont", section: section, order: 400, title: { PGStrings.CameraMasks.Watermark.font }, kind: .choice(.global(PGRoundVideoSettings.watermarkFont), options: PGCameraMasksMenu.fontOptions()), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.watermarkSize", section: section, order: 500, title: { PGStrings.CameraMasks.Watermark.size }, kind: .slider(.global(PGRoundVideoSettings.watermarkSize), range: 2.0 ... 12.0, step: 1.0, format: { value in PGStrings.CameraMasks.Watermark.percent(value: "\(Int(value))") }), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.watermarkOpacity", section: section, order: 600, title: { PGStrings.CameraMasks.Watermark.opacity }, kind: .slider(.global(PGRoundVideoSettings.watermarkOpacity), range: 10.0 ... 100.0, step: 5.0, format: { value in PGStrings.CameraMasks.Watermark.percent(value: "\(Int(value))") }), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.watermarkColor", section: section, order: 700, title: { PGStrings.CameraMasks.Watermark.color }, kind: .choice(.global(PGRoundVideoSettings.watermarkColor), options: PGCameraMasksMenu.colorOptions()), isVisible: isOn))
    }

    // MARK: Gallery (video → round, SG-F5)

    private static func registerGallery() {
        let section = PGCameraMasksMenu.sectionGallery
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.galleryAsRound", section: section, order: 100, title: { PGStrings.CameraMasks.Round.galleryAsRound }, subtitle: { PGStrings.CameraMasks.Round.galleryAsRoundInfo }, kind: .toggle(.global(PGRoundVideoSettings.galleryVideosAsRound))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.roundVideo.galleryMenuItem", section: section, order: 150, title: { PGStrings.CameraMasks.Round.galleryMenuItem }, subtitle: { PGStrings.CameraMasks.Round.galleryMenuItemInfo }, kind: .toggle(.global(PGRoundVideoSettings.galleryMenuItem)), isVisible: { _ in !PGRoundVideoSettings.galleryVideosAsRound.value }))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.gallery.hideCamera", section: section, order: 200, title: { PGStrings.CameraMasks.Gallery.hideCamera }, subtitle: { PGStrings.CameraMasks.Gallery.hideCameraInfo }, kind: .toggle(.global(PGGalleryCameraSettings.hideCamera))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.gallery.noLivePreview", section: section, order: 300, title: { PGStrings.CameraMasks.Gallery.noLivePreview }, subtitle: { PGStrings.CameraMasks.Gallery.noLivePreviewInfo }, kind: .toggle(.global(PGGalleryCameraSettings.noLivePreview)), isVisible: { _ in !PGGalleryCameraSettings.hideCamera.value }))
    }

    // MARK: Photo watermark

    private static func registerPhotoWatermark() {
        let section = PGCameraMasksMenu.sectionPhotoWatermark
        let isOn: (PGMenuContext) -> Bool = { _ in
            return PGPhotoWatermarkSettings.enabled.value
        }
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.preview", section: section, order: 50, title: { "" }, kind: .preview(.custom(height: 190.0, make: { _ in PGPhotoWatermarkPreviewView(frame: .zero) }))))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.enabled", section: section, order: 100, title: { PGStrings.CameraMasks.Photo.enabled }, subtitle: { PGStrings.CameraMasks.Photo.enabledInfo }, kind: .toggle(.global(PGPhotoWatermarkSettings.enabled)), searchKeywords: { [PGStrings.CameraMasks.Watermark.keywords] }))
        PGMenuRegistry.register(PGCameraMasksMenu.textRow(id: "cameraMasks.photoWatermark.text", section: section, order: 200, title: { PGStrings.CameraMasks.Watermark.text }, prompt: { PGStrings.CameraMasks.Watermark.textPrompt }, setting: PGPhotoWatermarkSettings.text, limit: 40, isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.tiled", section: section, order: 300, title: { PGStrings.CameraMasks.Photo.tiled }, kind: .toggle(.global(PGPhotoWatermarkSettings.tiled)), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.photoWatermark.position",
            section: section,
            order: 400,
            title: { PGStrings.CameraMasks.Watermark.position },
            kind: .choice(.global(PGPhotoWatermarkSettings.position), options: [
                PGMenuChoiceOption(value: PGPhotoWatermarkPosition.bottomRight.rawValue, title: { PGStrings.CameraMasks.Photo.bottomRight }),
                PGMenuChoiceOption(value: PGPhotoWatermarkPosition.bottomLeft.rawValue, title: { PGStrings.CameraMasks.Photo.bottomLeft }),
                PGMenuChoiceOption(value: PGPhotoWatermarkPosition.topRight.rawValue, title: { PGStrings.CameraMasks.Photo.topRight }),
                PGMenuChoiceOption(value: PGPhotoWatermarkPosition.topLeft.rawValue, title: { PGStrings.CameraMasks.Photo.topLeft }),
                PGMenuChoiceOption(value: PGPhotoWatermarkPosition.center.rawValue, title: { PGStrings.CameraMasks.Watermark.positionCenter })
            ]),
            isVisible: { context in isOn(context) && !PGPhotoWatermarkSettings.tiled.value }
        ))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.font", section: section, order: 500, title: { PGStrings.CameraMasks.Watermark.font }, kind: .choice(.global(PGPhotoWatermarkSettings.font), options: PGCameraMasksMenu.fontOptions()), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.size", section: section, order: 600, title: { PGStrings.CameraMasks.Watermark.size }, kind: .slider(.global(PGPhotoWatermarkSettings.size), range: 2.0 ... 12.0, step: 1.0, format: { value in PGStrings.CameraMasks.Watermark.percent(value: "\(Int(value))") }), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.opacity", section: section, order: 700, title: { PGStrings.CameraMasks.Watermark.opacity }, kind: .slider(.global(PGPhotoWatermarkSettings.opacity), range: 10.0 ... 100.0, step: 5.0, format: { value in PGStrings.CameraMasks.Watermark.percent(value: "\(Int(value))") }), isVisible: isOn))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.photoWatermark.color", section: section, order: 800, title: { PGStrings.CameraMasks.Watermark.color }, kind: .choice(.global(PGPhotoWatermarkSettings.color), options: PGCameraMasksMenu.colorOptions()), isVisible: isOn))
    }

    // MARK: Reset

    private static func registerReset() {
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.roundVideo.reset",
            section: PGCameraMasksMenu.sectionReset,
            order: 100,
            title: { PGStrings.CameraMasks.Round.reset },
            kind: .action({ context in
                let presentationData = context.presentationData
                context.present(textAlertController(context: context.context, title: PGStrings.CameraMasks.Round.resetTitle, text: PGStrings.CameraMasks.Round.resetText, actions: [
                    TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
                    TextAlertAction(type: .destructiveAction, title: PGStrings.CameraMasks.Round.resetConfirm, action: {
                        for setting in PGRoundVideoSettings.resettableKeys {
                            setting.reset()
                        }
                    })
                ]))
            }),
            isEnabled: { _ in
                return PGRoundVideoSettings.resettableKeys.contains(where: { !$0.isDefault() })
            },
            isDestructive: true
        ))
    }

    // MARK: Calls

    private static func registerCalls() {
        let section = PGCameraMasksMenu.sectionCalls
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.calls.masks", section: section, order: 100, title: { PGStrings.CameraMasks.Calls.masks }, subtitle: { PGStrings.CameraMasks.Calls.masksInfo }, kind: .toggle(.global(PGMaskSettings.inCalls)), searchKeywords: { [PGStrings.CameraMasks.Masks.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.virtualCamera.enabled", section: section, order: 200, title: { PGStrings.CameraMasks.VirtualCamera.enabled }, subtitle: { PGStrings.CameraMasks.VirtualCamera.enabledInfo }, kind: .toggle(.global(PGVirtualCameraSettings.enabled)), searchKeywords: { [PGStrings.CameraMasks.VirtualCamera.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "cameraMasks.virtualCamera.loop", section: section, order: 300, title: { PGStrings.CameraMasks.VirtualCamera.loop }, kind: .toggle(.global(PGVirtualCameraSettings.loop)), isVisible: { _ in PGVirtualCameraSettings.enabled.value }))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: PGCameraMasksMenu.virtualCameraTab,
                parent: .tab(.mediaCalls),
                title: { PGStrings.CameraMasks.VirtualCamera.library },
                makeScreen: { context in
                    return pgMakeVirtualCameraScreen(context: context.context)
                },
                searchKeywords: { [PGStrings.CameraMasks.VirtualCamera.keywords] }
            ),
            linkIn: PGCameraMasksMenu.sectionCalls,
            order: 400,
            subtitle: { PGStrings.CameraMasks.VirtualCamera.libraryInfo },
            icon: .system("photo.on.rectangle"),
            label: { _ in
                if let item = PGVirtualCameraSettings.selectedItem {
                    return item.title
                }
                return nil
            }
        )
    }

    // MARK: Anonymous mode

    private static func registerAnonymousMode() {
        let tab = PGMenuTabID.privacyAnonymousMode
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.anonymous.active",
            section: .main(of: tab),
            order: 100,
            title: { PGStrings.CameraMasks.Anonymous.toggle },
            subtitle: { PGStrings.CameraMasks.Anonymous.toggleInfo },
            kind: .toggle(.account(PGAnonymousMode.isActive)),
            searchKeywords: { [PGStrings.CameraMasks.Anonymous.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.anonymous.mask",
            section: .main(of: tab),
            order: 200,
            title: { PGStrings.CameraMasks.Anonymous.mask },
            kind: .action({ context in
                context.push(pgMakeMaskLibraryScreen(context: context.context, target: .anonymous))
            }),
            label: { _ in
                return PGMaskEngine.title(PGMaskSelection(storage: PGAnonymousMode.mask.value))
            }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "cameraMasks.anonymous.voice",
            section: .main(of: tab),
            order: 300,
            title: { PGStrings.CameraMasks.Anonymous.voice },
            kind: .action({ context in
                let presets = PGAnonymousMode.allVoicePresets()
                let sheet = UIAlertController(title: PGStrings.CameraMasks.Anonymous.voice, message: nil, preferredStyle: .actionSheet)
                for preset in presets {
                    let title = (preset.id == PGAnonymousMode.voice.value ? "✓ " : "") + preset.title()
                    sheet.addAction(UIAlertAction(title: title, style: .default, handler: { _ in
                        PGAnonymousMode.voice.set(preset.id)
                    }))
                }
                sheet.addAction(UIAlertAction(title: context.presentationData.strings.Common_Cancel, style: .cancel))
                context.presentNative(sheet)
            }),
            isVisible: { _ in
                return !PGAnonymousMode.voicePresets.isEmpty
            },
            label: { _ in
                let value = PGAnonymousMode.voice.value
                return PGAnonymousMode.allVoicePresets().first(where: { $0.id == value })?.title()
            }
        ))
    }
}
