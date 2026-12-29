package org.puregram.camera;

import org.puregram.core.Setting;

import java.util.List;

public final class CameraSettings {

    public static final Setting.Bool masks = new Setting.Bool("cameraMasks.masks.enabled", false);
    public static final Setting.Str selection = new Setting.Str("cameraMasks.masks.selection", "");
    public static final Setting.Bool masksInCalls = new Setting.Bool("cameraMasks.masks.calls", false);

    public static final Setting.Bool anonymous = new Setting.Bool("cameraMasks.anonymous.active", false, true);
    public static final Setting.Str anonymousMask = new Setting.Str("cameraMasks.anonymous.mask", "builtin:pixelate");
    public static final Setting.Str anonymousVoice = new Setting.Str("cameraMasks.anonymous.voice", "robot");

    public static final Setting.Bool virtualCamera = new Setting.Bool("cameraMasks.virtualCamera.enabled", false);
    public static final Setting.Str virtualItem = new Setting.Str("cameraMasks.virtualCamera.selected", "");
    public static final Setting.Bool virtualLoop = new Setting.Bool("cameraMasks.virtualCamera.loop", true);
    public static final Setting.Json virtualItems = new Setting.Json("cameraMasks.virtualCamera.items", false);

    public static final Setting.Str resolution = new Setting.Str("cameraMasks.roundVideo.resolution", "standard");
    public static final Setting.Num bitrate = new Setting.Num("cameraMasks.roundVideo.bitrate", 0);
    public static final Setting.Str codec = new Setting.Str("cameraMasks.roundVideo.codec", "h264");
    public static final Setting.Str frameRate = new Setting.Str("cameraMasks.roundVideo.frameRate", "30");
    public static final Setting.Str stabilization = new Setting.Str("cameraMasks.roundVideo.stabilization", "standard");
    public static final Setting.Bool rearCamera = new Setting.Bool("cameraMasks.roundVideo.rearCamera", false);
    public static final Setting.Str startZoom = new Setting.Str("cameraMasks.roundVideo.startZoom", "one");
    public static final Setting.Bool rememberZoom = new Setting.Bool("cameraMasks.roundVideo.rememberZoom", false);
    public static final Setting.Bool zoomSlider = new Setting.Bool("cameraMasks.roundVideo.zoomSlider", false);
    public static final Setting.Bool rearHalfZoom = new Setting.Bool("cameraMasks.roundVideo.rearHalfZoom", false);
    public static final Setting.Num lastZoom = new Setting.Num("cameraMasks.roundVideo.lastZoom", 1);
    public static final Setting.Bool countdown = new Setting.Bool("cameraMasks.roundVideo.countdown", false);
    public static final Setting.Bool viewOnce = new Setting.Bool("cameraMasks.roundVideo.viewOnce", false);
    public static final Setting.Bool sendAsVideo = new Setting.Bool("cameraMasks.roundVideo.sendAsVideo", false);
    public static final Setting.Bool saveToGallery = new Setting.Bool("cameraMasks.roundVideo.saveToGallery", false);
    public static final Setting.Str microphone = new Setting.Str("cameraMasks.roundVideo.microphone", "default");
    public static final Setting.Bool normalize = new Setting.Bool("cameraMasks.roundVideo.normalize", false);
    public static final Setting.Bool mute = new Setting.Bool("cameraMasks.roundVideo.mute", false);
    public static final Setting.Bool watermark = new Setting.Bool("cameraMasks.roundVideo.watermark", false);
    public static final Setting.Str watermarkText = new Setting.Str("cameraMasks.roundVideo.watermarkText", "");
    public static final Setting.Str watermarkPosition = new Setting.Str("cameraMasks.roundVideo.watermarkPosition", "bottom");
    public static final Setting.Str watermarkFont = new Setting.Str("cameraMasks.roundVideo.watermarkFont", "bold");
    public static final Setting.Num watermarkSize = new Setting.Num("cameraMasks.roundVideo.watermarkSize", 6);
    public static final Setting.Num watermarkOpacity = new Setting.Num("cameraMasks.roundVideo.watermarkOpacity", 55);
    public static final Setting.Str watermarkColor = new Setting.Str("cameraMasks.roundVideo.watermarkColor", "white");
    public static final Setting.Bool galleryAsRound = new Setting.Bool("cameraMasks.roundVideo.galleryAsRound", false);
    public static final Setting.Bool galleryMenuItem = new Setting.Bool("cameraMasks.roundVideo.galleryMenuItem", false);

    static final List<Setting<?>> ROUND = List.of(resolution, bitrate, frameRate, stabilization, rearCamera, startZoom, rememberZoom, zoomSlider, rearHalfZoom, lastZoom, countdown, viewOnce, sendAsVideo, saveToGallery, microphone, normalize, mute, watermark, watermarkText, watermarkPosition, watermarkFont, watermarkSize, watermarkOpacity, watermarkColor, galleryAsRound, galleryMenuItem);

    public static final Setting.Bool hideCamera = new Setting.Bool("cameraMasks.gallery.hideCamera", false);
    public static final Setting.Bool noLivePreview = new Setting.Bool("cameraMasks.gallery.noLivePreview", false);

    public static final Setting.Bool photoMark = new Setting.Bool("cameraMasks.outgoingWatermark.enabled", false);
    public static final Setting.Str photoText = new Setting.Str("cameraMasks.outgoingWatermark.text", "");
    public static final Setting.Str photoPosition = new Setting.Str("cameraMasks.outgoingWatermark.position", "bottomRight");
    public static final Setting.Str photoFont = new Setting.Str("cameraMasks.outgoingWatermark.font", "bold");
    public static final Setting.Num photoSize = new Setting.Num("cameraMasks.outgoingWatermark.size", 4);
    public static final Setting.Num photoOpacity = new Setting.Num("cameraMasks.outgoingWatermark.opacity", 55);
    public static final Setting.Str photoColor = new Setting.Str("cameraMasks.outgoingWatermark.color", "white");
    public static final Setting.Bool photoTiled = new Setting.Bool("cameraMasks.outgoingWatermark.tiled", false);

    static {
        virtualItems.exported = false;
        lastZoom.exported = false;
    }

    private CameraSettings() {
    }
}
