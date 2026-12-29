package org.puregram.calls;

import org.puregram.core.Setting;
import org.puregram.voice.VoicePresets;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.Instance;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.tgnet.TLRPC;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;

public final class Calls {

    private static final ArrayList<WeakReference<CallOverlay>> overlays = new ArrayList<>();
    private static CallRecorder recorder;
    private static VoIPService recorded;

    private Calls() {
    }

    public static void start() {
        Setting.observe(setting -> AndroidUtilities.runOnUIThread(() -> onSetting(setting)));
    }

    private static void onSetting(Setting<?> setting) {
        final VoIPService service = VoIPService.getSharedInstance();
        if (service == null) {
            return;
        }
        if (setting == null || setting.key.startsWith("voice.")) {
            applyVoice(service);
        }
        if (setting == null || setting == CallSettings.silentMute) {
            service.pureApplyMute();
        }
        if (setting == null || setting == CallSettings.record) {
            follow(service);
        }
        if (setting == null || setting == CallSettings.recordOwnVoice || setting == CallSettings.silentMute) {
            applyOwnVoice(service);
        }
        refresh();
    }

    private static void applyVoice(VoIPService service) {
        try {
            CallAudio.nativeSetVoice(VoicePresets.effective(VoicePresets.CALLS, service.getAccount()));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static boolean isPrivate(VoIPService service) {
        return service.groupCall == null && service.getUser() != null;
    }

    public static boolean mute(VoIPService service, boolean mute) {
        final boolean silent = CallSettings.silentMute.get() && isPrivate(service);
        CallAudio.nativeSetSilent(silent && mute);
        AndroidUtilities.runOnUIThread(() -> {
            applyOwnVoice(service);
            refresh();
        });
        return mute && !silent;
    }

    static boolean isSilentlyMuted() {
        final VoIPService service = VoIPService.getSharedInstance();
        return service != null && CallSettings.silentMute.get() && isPrivate(service) && service.isMicMute();
    }

    private static void applyOwnVoice(VoIPService service) {
        if (recorder != null) {
            CallAudio.nativeSetOwnVoice(CallSettings.recordOwnVoice.get() && !service.isMicMute());
        }
    }

    public static void onState(VoIPService service, int state) {
        if (state == VoIPService.STATE_ENDED || state == VoIPService.STATE_FAILED || state == VoIPService.STATE_HANGING_UP || state == VoIPService.STATE_BUSY) {
            onEnd(service);
            return;
        }
        applyVoice(service);
        follow(service);
        refresh();
    }

    private static boolean hasVideo(VoIPService service) {
        return service.getVideoState(false) != Instance.VIDEO_STATE_INACTIVE || service.getVideoState(true) != Instance.VIDEO_STATE_INACTIVE || service.getRemoteVideoState() != Instance.VIDEO_STATE_INACTIVE;
    }

    public static void follow(VoIPService service) {
        final int state = service.getCallState();
        final boolean active = state == VoIPService.STATE_ESTABLISHED || state == VoIPService.STATE_RECONNECTING;
        if (!CallSettings.records() || !isPrivate(service)) {
            finishRecording();
            return;
        }
        if (!active) {
            return;
        }
        final boolean video = CallSettings.recordsVideo() && hasVideo(service);
        if (recorder == null) {
            final TLRPC.User user = service.getUser();
            recorder = new CallRecorder(service.getAccount(), user.id, DialogObject.getName(service.getAccount(), user.id));
            recorded = service;
            CallAudio.nativeStartRecording(CallSettings.recordOwnVoice.get() && !service.isMicMute());
            recorder.start(video);
            if (video) {
                service.pureVideoSinks(recorder.local, recorder.remote, true);
            }
            refresh();
        } else if (video && recorder.toVideo()) {
            service.pureVideoSinks(recorder.local, recorder.remote, true);
        }
    }

    private static void finishRecording() {
        final CallRecorder current = recorder;
        if (current == null) {
            return;
        }
        recorder = null;
        if (recorded != null) {
            recorded.pureVideoSinks(current.local, current.remote, false);
            recorded = null;
        }
        current.finish();
        refresh();
    }

    public static void onEnd(VoIPService service) {
        if (recorded == null || recorded == service) {
            finishRecording();
        }
        CallAudio.nativeSetSilent(false);
        CallAudio.nativeStopClip();
        refresh();
    }

    public static ArrayList<TLRPC.PhoneConnection> connections(ArrayList<TLRPC.PhoneConnection> all) {
        if (!CallSettings.forceTcp.get()) {
            return all;
        }
        final ArrayList<TLRPC.PhoneConnection> result = new ArrayList<>();
        for (TLRPC.PhoneConnection connection : all) {
            if (connection.tcp) {
                result.add(connection);
            }
        }
        return result.isEmpty() ? new ArrayList<>(all) : result;
    }

    static boolean isRecording() {
        return recorder != null;
    }

    static void addOverlay(CallOverlay overlay) {
        overlays.add(new WeakReference<>(overlay));
    }

    static void refresh() {
        final Iterator<WeakReference<CallOverlay>> iterator = overlays.iterator();
        while (iterator.hasNext()) {
            final CallOverlay overlay = iterator.next().get();
            if (overlay == null) {
                iterator.remove();
            } else {
                overlay.update();
            }
        }
    }
}
