#include "PureCallAudio.h"

#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <vector>

#include "PureVoiceDSP.h"

namespace puregram {

namespace {

constexpr uint32_t kRecordRate = 48000;
constexpr size_t kRingSize = kRecordRate * 4;
constexpr size_t kMaxLag = kRecordRate * 3 / 10;

struct Ring {
    std::vector<int16_t> data;
    size_t head = 0;
    size_t count = 0;
    double phase = 0.0;
    float previous = 0.0f;

    void reset() {
        data.assign(kRingSize, 0);
        head = 0;
        count = 0;
        phase = 0.0;
        previous = 0.0f;
    }

    void release() {
        std::vector<int16_t>().swap(data);
        head = 0;
        count = 0;
    }

    void push(int16_t value) {
        if (count == kRingSize) {
            head = (head + 1) % kRingSize;
            count--;
        }
        data[(head + count) % kRingSize] = value;
        count++;
    }

    int16_t pop() {
        if (count == 0) {
            return 0;
        }
        const int16_t value = data[head];
        head = (head + 1) % kRingSize;
        count--;
        return value;
    }

    void write(const int16_t *samples, size_t frames, size_t channels, uint32_t rate, bool silent) {
        const double step = static_cast<double>(rate) / kRecordRate;
        for (size_t i = 0; i < frames; i++) {
            float value = 0.0f;
            if (!silent) {
                int32_t sum = 0;
                for (size_t c = 0; c < channels; c++) {
                    sum += samples[i * channels + c];
                }
                value = static_cast<float>(sum) / static_cast<float>(channels);
            }
            if (rate == kRecordRate) {
                push(static_cast<int16_t>(value));
            } else {
                while (phase < 1.0) {
                    push(static_cast<int16_t>(previous + (value - previous) * static_cast<float>(phase)));
                    phase += step;
                }
                phase -= 1.0;
            }
            previous = value;
        }
    }
};

std::mutex mutex;
std::atomic<bool> captureWanted{false};
std::atomic<bool> recording{false};

bool silent = false;
bool ownVoice = false;
bool voiceWanted = false;
PGVoiceChain *voice = nullptr;

std::vector<int16_t> clip;
double clipPosition = 0.0;
float clipVolume = 1.0f;
bool clipDuck = false;
std::atomic<bool> clipPlaying{false};

Ring microphone;
Ring speaker;

void refresh() {
    captureWanted = silent || voiceWanted || clipPlaying || recording;
}

int16_t clamp(float value) {
    return static_cast<int16_t>(std::max(-32768.0f, std::min(32767.0f, value)));
}

void mixClip(int16_t *samples, size_t frames, size_t channels, uint32_t rate) {
    const double step = static_cast<double>(kRecordRate) / rate;
    const float own = clipDuck ? 0.25f : 1.0f;
    for (size_t i = 0; i < frames; i++) {
        const size_t index = static_cast<size_t>(clipPosition);
        if (index + 1 >= clip.size()) {
            clip.clear();
            clipPlaying = false;
            refresh();
            return;
        }
        const float fraction = static_cast<float>(clipPosition - static_cast<double>(index));
        const float value = (clip[index] + (clip[index + 1] - clip[index]) * fraction) * clipVolume;
        for (size_t c = 0; c < channels; c++) {
            int16_t &sample = samples[i * channels + c];
            sample = clamp(sample * own + value);
        }
        clipPosition += step;
    }
}

}

bool callCaptureWanted() {
    return captureWanted.load(std::memory_order_relaxed);
}

bool callPlayoutWanted() {
    return recording.load(std::memory_order_relaxed);
}

void callCapture(int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate) {
    if (samples == nullptr || frames == 0 || channels == 0 || sampleRate == 0) {
        return;
    }
    std::lock_guard<std::mutex> lock(mutex);
    if (silent) {
        std::memset(samples, 0, frames * channels * sizeof(int16_t));
    } else if (voiceWanted) {
        if (voice != nullptr) {
            PGVoiceChainProcessInt16(voice, samples, frames, channels, sampleRate);
        } else {
            std::memset(samples, 0, frames * channels * sizeof(int16_t));
        }
    }
    if (clipPlaying) {
        mixClip(samples, frames, channels, sampleRate);
    }
    if (recording) {
        microphone.write(samples, frames, channels, sampleRate, !ownVoice);
    }
}

void callPlayout(const int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate) {
    if (samples == nullptr || frames == 0 || channels == 0 || sampleRate == 0) {
        return;
    }
    std::lock_guard<std::mutex> lock(mutex);
    if (recording) {
        speaker.write(samples, frames, channels, sampleRate, false);
    }
}

}

using namespace puregram;

extern "C" {

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativeSetSilent(JNIEnv *, jclass, jboolean value) {
    std::lock_guard<std::mutex> lock(mutex);
    silent = value;
    refresh();
}

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativeSetVoice(JNIEnv *env, jclass, jfloatArray values) {
    PGVoiceChain *created = nullptr;
    if (values != nullptr) {
        PGVoiceParams params;
        constexpr jsize count = sizeof(PGVoiceParams) / sizeof(float);
        if (env->GetArrayLength(values) == count) {
            env->GetFloatArrayRegion(values, 0, count, reinterpret_cast<jfloat *>(&params));
            created = PGVoiceChainCreate(&params, kRecordRate);
        }
    }
    PGVoiceChain *old;
    {
        std::lock_guard<std::mutex> lock(mutex);
        old = voice;
        voice = created;
        voiceWanted = values != nullptr;
        refresh();
    }
    PGVoiceChainDestroy(old);
}

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativePlayClip(JNIEnv *env, jclass, jshortArray samples, jfloat volume, jboolean duck) {
    std::vector<int16_t> data(static_cast<size_t>(env->GetArrayLength(samples)));
    env->GetShortArrayRegion(samples, 0, static_cast<jsize>(data.size()), data.data());
    std::lock_guard<std::mutex> lock(mutex);
    clip.swap(data);
    clipPosition = 0.0;
    clipVolume = volume;
    clipDuck = duck;
    clipPlaying = !clip.empty();
    refresh();
}

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativeStopClip(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(mutex);
    clip.clear();
    clipPlaying = false;
    refresh();
}

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativeStartRecording(JNIEnv *, jclass, jboolean own) {
    std::lock_guard<std::mutex> lock(mutex);
    microphone.reset();
    speaker.reset();
    ownVoice = own;
    recording = true;
    refresh();
}

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativeSetOwnVoice(JNIEnv *, jclass, jboolean own) {
    std::lock_guard<std::mutex> lock(mutex);
    ownVoice = own;
}

JNIEXPORT jint JNICALL Java_org_puregram_calls_CallAudio_nativeReadRecording(JNIEnv *env, jclass, jshortArray out, jboolean last) {
    const size_t capacity = static_cast<size_t>(env->GetArrayLength(out));
    std::vector<int16_t> mixed;
    {
        std::lock_guard<std::mutex> lock(mutex);
        if (!recording) {
            return 0;
        }
        const size_t less = std::min(microphone.count, speaker.count);
        const size_t more = std::max(microphone.count, speaker.count);
        size_t count = less;
        if (last) {
            count = more;
        } else if (more > less + kMaxLag) {
            count = more - kMaxLag;
        }
        count = std::min(count, capacity);
        mixed.resize(count);
        for (size_t i = 0; i < count; i++) {
            mixed[i] = clamp(static_cast<float>(microphone.pop()) + static_cast<float>(speaker.pop()));
        }
    }
    env->SetShortArrayRegion(out, 0, static_cast<jsize>(mixed.size()), mixed.data());
    return static_cast<jint>(mixed.size());
}

JNIEXPORT void JNICALL Java_org_puregram_calls_CallAudio_nativeStopRecording(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(mutex);
    recording = false;
    microphone.release();
    speaker.release();
    refresh();
}

}
