package org.puregram.camera;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.os.Build;

import org.telegram.utils.recorder.round.RoundVideoSession;

public final class RoundConfig {

    private static final int AUDIO_KBPS = 64;
    private static final long SIZE_LIMIT = 12 * 1024 * 1024;

    private RoundConfig() {
    }

    public static RoundVideoSession.OutputResolution resolution(RoundVideoSession.OutputResolution telegram) {
        switch (CameraSettings.resolution.get()) {
            case "400":
                return RoundVideoSession.OutputResolution.P400;
            case "512":
                return RoundVideoSession.OutputResolution.P512;
            case "640":
                return RoundVideoSession.OutputResolution.P640;
            default:
                return telegram;
        }
    }

    public static int limit() {
        return (int) Math.max(200, SIZE_LIMIT * 8 * 0.9 / 60 / 1000 - AUDIO_KBPS);
    }

    public static int bitrate(int telegram) {
        final float value = CameraSettings.bitrate.value();
        return value < 500 ? telegram : (int) Math.min(value, limit()) * 1000;
    }

    public static String codec(int size, int frameRate) {
        return CameraSettings.codec.get().equals("hevc") && encodesHevc(size, frameRate) ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC;
    }

    private static boolean encodesHevc(int size, int frameRate) {
        try {
            final MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC);
            try {
                final MediaCodecInfo info = codec.getCodecInfo();
                final MediaCodecInfo.VideoCapabilities video = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC).getVideoCapabilities();
                return (Build.VERSION.SDK_INT < 29 || info.isHardwareAccelerated()) && video.isSizeSupported(size, size) && video.areSizeAndRateSupported(size, size, frameRate);
            } finally {
                codec.release();
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static RoundVideoSession.FrameRate frameRate(RoundVideoSession.FrameRate telegram) {
        return CameraSettings.frameRate.get().equals("60") ? RoundVideoSession.FrameRate.FPS_60 : telegram;
    }

    public static RoundVideoSession.CameraFacing facing(RoundVideoSession.CameraFacing telegram) {
        return CameraSettings.rearCamera.get() ? RoundVideoSession.CameraFacing.BACK : telegram;
    }

    public static int microphone(int telegram) {
        return CameraSettings.microphone.get().equals("voiceChat") ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : telegram;
    }

    public static float lowerZoom(boolean rear, float lowest) {
        return rear && (CameraSettings.rearHalfZoom.get() || CameraSettings.zoomSlider.get() || CameraSettings.rememberZoom.get()) ? Math.min(1, lowest) : 1;
    }

    public static boolean keepsZoom(boolean rear) {
        return CameraSettings.rememberZoom.get() || rear && CameraSettings.zoomSlider.get();
    }

    public static float startZoom(boolean rear, float lowest, float highest) {
        final String start = CameraSettings.startZoom.get();
        float ratio = 1;
        if (start.equals("two")) {
            ratio = 2;
        } else if (start.equals("last")) {
            ratio = CameraSettings.lastZoom.value();
        } else if (rear && CameraSettings.rearHalfZoom.get()) {
            ratio = lowest;
        }
        return Math.max(lowerZoom(rear, lowest), Math.min(highest, ratio));
    }

    public static float flipZoom(boolean rear, float lowest) {
        return rear && CameraSettings.rearHalfZoom.get() ? Math.min(1, lowest) : 1;
    }

    public static float ratio(float progress, float lowest, float highest) {
        return progress < 0 ? 1 + progress * (1 - lowest) : 1 + progress * (highest - 1);
    }

    public static float progress(float ratio, float lowest, float highest) {
        if (ratio < 1) {
            return lowest >= 1 ? 0 : Math.max(-1, (ratio - 1) / (1 - lowest));
        }
        return highest <= 1 ? 0 : Math.min(1, (ratio - 1) / (highest - 1));
    }

    public static void stabilize(CaptureRequest.Builder builder, CameraCharacteristics characteristics) {
        final String mode = CameraSettings.stabilization.get();
        if (mode.equals("standard")) {
            return;
        }
        final int[] video = characteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
        final int[] optical = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
        if (mode.equals("off")) {
            set(builder, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, video, CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
            set(builder, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, optical, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF);
        } else {
            if (Build.VERSION.SDK_INT < 33 || !set(builder, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, video, CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)) {
                set(builder, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, video, CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON);
            }
        }
    }

    private static boolean set(CaptureRequest.Builder builder, CaptureRequest.Key<Integer> key, int[] modes, int mode) {
        if (modes != null) {
            for (int available : modes) {
                if (available == mode) {
                    builder.set(key, mode);
                    return true;
                }
            }
        }
        return false;
    }
}
