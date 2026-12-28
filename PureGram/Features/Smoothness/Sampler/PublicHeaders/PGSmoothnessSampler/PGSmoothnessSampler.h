#ifndef PGSmoothnessSampler_h
#define PGSmoothnessSampler_h

#include <stdbool.h>
#include <stdint.h>

// «Замер плавности»: what the main thread is doing while it holds up a frame.
//
// The main thread says when it starts and ends a turn of its run loop (one store each). A thread of its
// own looks at that mark and, once a turn lasts longer than the threshold, writes down the main thread's
// call stack every few milliseconds until the turn ends. Between turns nothing is sampled, and after a
// short quiet time the thread sleeps until the next turn.
//
// A sample is taken with the main thread suspended, for a few microseconds: only its own stack is read,
// nothing is allocated and no lock is taken in between.

#pragma clang assume_nonnull begin

#define PG_SMOOTHNESS_DEPTH 96

typedef struct {
    /// `pg_smoothness_now()` when the sample was taken, and when the turn it belongs to began.
    uint64_t time;
    uint64_t turn;
    uint32_t count;
    /// The thread was off the processor: waiting for a lock, the disk, another thread.
    uint32_t waiting;
    /// Return addresses, the innermost first.
    uint64_t frames[PG_SMOOTHNESS_DEPTH];
} pg_smoothness_sample_t;

/// Swift sees a C array as a tuple: this is the way to its elements.
static inline const uint64_t *pg_smoothness_frames(const pg_smoothness_sample_t *sample) {
    return sample->frames;
}

typedef struct {
    /// The image's code in memory.
    uint64_t start;
    uint64_t end;
    uint8_t uuid[16];
    const char *_Nullable path;
} pg_smoothness_image_t;

/// Nanoseconds, the clock of `CACurrentMediaTime()`.
uint64_t pg_smoothness_now(void);
/// Processor time of the calling thread and of the whole process, nanoseconds.
uint64_t pg_smoothness_thread_cpu(void);
uint64_t pg_smoothness_process_cpu(void);
/// Memory the system counts against the process, bytes.
uint64_t pg_smoothness_memory(void);
/// When the process was started, seconds since 1970; 0 when unknown.
double pg_smoothness_process_start(void);

/// Main thread. `false` where the thread can not be sampled (not arm64).
bool pg_smoothness_sampler_start(uint64_t threshold, uint64_t interval);
void pg_smoothness_sampler_stop(void);

/// Main thread: a turn of the run loop began at `now`, or ended.
void pg_smoothness_turn_began(uint64_t now);
void pg_smoothness_turn_ended(void);

/// Takes out up to `capacity` samples, the oldest first. One reading thread at a time.
int pg_smoothness_sampler_drain(pg_smoothness_sample_t *samples, int capacity);

/// The loaded images; returns how many there are (possibly more than `capacity`). `path` stays valid.
int pg_smoothness_images(pg_smoothness_image_t *_Nullable images, int capacity);

/// The exported name nearest below `address`, or false. `name` is cut to `capacity`.
bool pg_smoothness_symbol(uint64_t address, char *name, int capacity);

#pragma clang assume_nonnull end

#endif
