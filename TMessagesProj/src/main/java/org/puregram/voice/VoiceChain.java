package org.puregram.voice;

import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.os.Build;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.nio.ByteBuffer;

public final class VoiceChain {

    private long pointer;
    private boolean released;

    private VoiceChain(float[] params, int maxRate) {
        pointer = nativeCreate(params, maxRate);
    }

    public static VoiceChain create(int scope, int account, int rate) {
        try {
            final float[] params = VoicePresets.effective(scope, account);
            return params == null ? null : new VoiceChain(params, rate);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    public synchronized void process(ByteBuffer buffer, int offset, int bytes, int rate) {
        nativeProcess(released ? 0 : pointer, buffer, offset, bytes, rate);
    }

    public synchronized void release() {
        if (!released) {
            released = true;
            nativeDestroy(pointer);
            pointer = 0;
        }
    }

    static void apply(float[] params, float[] samples, int rate) {
        final long pointer = nativeCreate(params, rate);
        nativeProcessFloats(pointer, samples, rate);
        nativeDestroy(pointer);
    }

    public static AudioRecord microphone(AudioRecord record) {
        if (record == null || !VoiceSettings.builtInMicrophone.get() || Build.VERSION.SDK_INT < 23) {
            return record;
        }
        try {
            final AudioManager manager = (AudioManager) ApplicationLoader.applicationContext.getSystemService(android.content.Context.AUDIO_SERVICE);
            for (AudioDeviceInfo device : manager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC) {
                    record.setPreferredDevice(device);
                    break;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return record;
    }

    private static native long nativeCreate(float[] params, int maxRate);

    private static native void nativeDestroy(long pointer);

    private static native void nativeProcess(long pointer, ByteBuffer buffer, int offset, int bytes, int rate);

    private static native void nativeProcessFloats(long pointer, float[] samples, int rate);
}
