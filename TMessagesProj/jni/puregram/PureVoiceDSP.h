#ifndef PureVoiceDSP_h
#define PureVoiceDSP_h

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#pragma clang assume_nonnull begin

#ifdef __cplusplus
extern "C" {
#endif

typedef struct PGVoiceParams {
    float pitchSemitones;
    float timbre;
    float bassDb;
    float midDb;
    float trebleDb;
    float telephone;
    float distortion;
    float bitcrushBits;
    float ringModHz;
    float ringModMix;
    float chorus;
    float flanger;
    float echoMix;
    float echoDelayMs;
    float echoFeedback;
    float reverbMix;
    float reverbSize;
    float breathiness;
    float compression;
    float gainDb;
    float vibratoRateHz;
    float vibratoDepth;
    float jitter;
    float wet;
} PGVoiceParams;

void PGVoiceParamsSetIdentity(PGVoiceParams *params);
bool PGVoiceParamsIsIdentity(const PGVoiceParams *params);

typedef struct PGVoiceChain PGVoiceChain;

PGVoiceChain * _Nullable PGVoiceChainCreate(const PGVoiceParams *params, uint32_t maxSampleRate);
void PGVoiceChainDestroy(PGVoiceChain * _Nullable chain);
void PGVoiceChainReset(PGVoiceChain *chain);
void PGVoiceChainPrepare(PGVoiceChain *chain, uint32_t sampleRate);

void PGVoiceChainProcessFloat(PGVoiceChain *chain, float *samples, size_t frames, size_t channels, uint32_t sampleRate);
void PGVoiceChainProcessInt16(PGVoiceChain *chain, int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate);

void PGVoiceChainCallProcess(void * _Nullable context, int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate);
void PGVoiceChainCallRelease(void * _Nullable context);

typedef enum PGAudioEqualizerKind {
    PGAudioEqualizerKindAudio = 0,
    PGAudioEqualizerKindRoundVideo = 1,
    PGAudioEqualizerKindVideo = 2
} PGAudioEqualizerKind;

enum { PGAudioEqualizerBandCount = 5 };

void PGAudioEqualizerSetParameters(const float * _Nonnull gainsDb, bool audio, bool roundVideo, bool video);
bool PGAudioEqualizerIsActiveForKind(PGAudioEqualizerKind kind);
float PGAudioEqualizerBandFrequency(int band);

typedef struct PGAudioEqualizer PGAudioEqualizer;

PGAudioEqualizer * _Nullable PGAudioEqualizerCreate(PGAudioEqualizerKind kind);
void PGAudioEqualizerDestroy(PGAudioEqualizer * _Nullable equalizer);
void PGAudioEqualizerProcessInt16(PGAudioEqualizer *equalizer, int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate);
void PGAudioEqualizerProcessFloat(PGAudioEqualizer *equalizer, float *samples, size_t frames, size_t channels, uint32_t sampleRate);

void PGAudioEqualizerProcessOffline(const float * _Nonnull gainsDb, float *samples, size_t frames, uint32_t sampleRate);

#ifdef __cplusplus
}
#endif

#pragma clang assume_nonnull end

#endif
