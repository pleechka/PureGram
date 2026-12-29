#include <jni.h>

#include <cstring>

#include "PureVoiceDSP.h"

extern "C" {

JNIEXPORT jlong JNICALL Java_org_puregram_voice_VoiceChain_nativeCreate(JNIEnv *env, jclass, jfloatArray values, jint maxRate) {
    PGVoiceParams params;
    constexpr jsize count = sizeof(PGVoiceParams) / sizeof(float);
    if (values == nullptr || env->GetArrayLength(values) != count) {
        return 0;
    }
    env->GetFloatArrayRegion(values, 0, count, reinterpret_cast<jfloat *>(&params));
    PGVoiceChain *chain = PGVoiceChainCreate(&params, static_cast<uint32_t>(maxRate));
    if (chain != nullptr) {
        PGVoiceChainPrepare(chain, static_cast<uint32_t>(maxRate));
    }
    return reinterpret_cast<jlong>(chain);
}

JNIEXPORT void JNICALL Java_org_puregram_voice_VoiceChain_nativeDestroy(JNIEnv *, jclass, jlong pointer) {
    PGVoiceChainDestroy(reinterpret_cast<PGVoiceChain *>(pointer));
}

JNIEXPORT void JNICALL Java_org_puregram_voice_VoiceChain_nativeProcess(JNIEnv *env, jclass, jlong pointer, jobject buffer, jint offset, jint bytes, jint rate) {
    auto *address = static_cast<uint8_t *>(env->GetDirectBufferAddress(buffer));
    if (address == nullptr || bytes < 2) {
        return;
    }
    auto *samples = reinterpret_cast<int16_t *>(address + offset);
    if (pointer == 0) {
        std::memset(samples, 0, static_cast<size_t>(bytes));
        return;
    }
    PGVoiceChainProcessInt16(reinterpret_cast<PGVoiceChain *>(pointer), samples, static_cast<size_t>(bytes) / 2, 1, static_cast<uint32_t>(rate));
}

JNIEXPORT void JNICALL Java_org_puregram_voice_VoiceChain_nativeProcessFloats(JNIEnv *env, jclass, jlong pointer, jfloatArray samples, jint rate) {
    if (pointer == 0) {
        return;
    }
    jfloat *data = env->GetFloatArrayElements(samples, nullptr);
    if (data == nullptr) {
        return;
    }
    PGVoiceChainProcessFloat(reinterpret_cast<PGVoiceChain *>(pointer), data, static_cast<size_t>(env->GetArrayLength(samples)), 1, static_cast<uint32_t>(rate));
    env->ReleaseFloatArrayElements(samples, data, 0);
}

JNIEXPORT void JNICALL Java_org_puregram_voice_Equalizer_nativeSet(JNIEnv *env, jclass, jfloatArray gains, jboolean audio, jboolean round, jboolean video) {
    float values[PGAudioEqualizerBandCount] = {0};
    if (gains != nullptr && env->GetArrayLength(gains) == PGAudioEqualizerBandCount) {
        env->GetFloatArrayRegion(gains, 0, PGAudioEqualizerBandCount, values);
    }
    PGAudioEqualizerSetParameters(values, audio, round, video);
}

JNIEXPORT jlong JNICALL Java_org_puregram_voice_Equalizer_nativeCreate(JNIEnv *, jclass, jint kind) {
    return reinterpret_cast<jlong>(PGAudioEqualizerCreate(static_cast<PGAudioEqualizerKind>(kind)));
}

JNIEXPORT void JNICALL Java_org_puregram_voice_Equalizer_nativeDestroy(JNIEnv *, jclass, jlong pointer) {
    PGAudioEqualizerDestroy(reinterpret_cast<PGAudioEqualizer *>(pointer));
}

JNIEXPORT void JNICALL Java_org_puregram_voice_Equalizer_nativeProcess(JNIEnv *env, jclass, jlong pointer, jobject buffer, jint offset, jint frames, jint channels, jint rate, jboolean floats) {
    auto *address = static_cast<uint8_t *>(env->GetDirectBufferAddress(buffer));
    if (pointer == 0 || address == nullptr || frames <= 0) {
        return;
    }
    auto *equalizer = reinterpret_cast<PGAudioEqualizer *>(pointer);
    if (floats) {
        PGAudioEqualizerProcessFloat(equalizer, reinterpret_cast<float *>(address + offset), static_cast<size_t>(frames), static_cast<size_t>(channels), static_cast<uint32_t>(rate));
    } else {
        PGAudioEqualizerProcessInt16(equalizer, reinterpret_cast<int16_t *>(address + offset), static_cast<size_t>(frames), static_cast<size_t>(channels), static_cast<uint32_t>(rate));
    }
}

JNIEXPORT void JNICALL Java_org_puregram_voice_Equalizer_nativeOffline(JNIEnv *env, jclass, jfloatArray gains, jfloatArray samples, jint rate) {
    float values[PGAudioEqualizerBandCount] = {0};
    if (env->GetArrayLength(gains) != PGAudioEqualizerBandCount) {
        return;
    }
    env->GetFloatArrayRegion(gains, 0, PGAudioEqualizerBandCount, values);
    jfloat *data = env->GetFloatArrayElements(samples, nullptr);
    if (data == nullptr) {
        return;
    }
    PGAudioEqualizerProcessOffline(values, data, static_cast<size_t>(env->GetArrayLength(samples)), static_cast<uint32_t>(rate));
    env->ReleaseFloatArrayElements(samples, data, 0);
}

}
