package org.puregram.calls;

final class CallAudio {

    private CallAudio() {
    }

    static native void nativeSetSilent(boolean silent);

    static native void nativeSetVoice(float[] params);

    static native void nativePlayClip(short[] samples, float volume, boolean duck);

    static native void nativeStopClip();

    static native void nativeStartRecording(boolean ownVoice);

    static native void nativeSetOwnVoice(boolean ownVoice);

    static native int nativeReadRecording(short[] out, boolean last);

    static native void nativeStopRecording();
}
