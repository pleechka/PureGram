#ifndef PURE_CALL_AUDIO_H
#define PURE_CALL_AUDIO_H

#include <cstddef>
#include <cstdint>

namespace puregram {

bool callCaptureWanted();
void callCapture(int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate);

bool callPlayoutWanted();
void callPlayout(const int16_t *samples, size_t frames, size_t channels, uint32_t sampleRate);

}

#endif
