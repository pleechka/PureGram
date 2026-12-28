#import <PGSmoothnessSampler/PGSmoothnessSampler.h>

#include <dlfcn.h>
#include <mach-o/dyld.h>
#include <mach-o/loader.h>
#include <mach/mach.h>
#include <mach/mach_time.h>
#include <pthread.h>
#include <pthread/qos.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>
#include <sys/sysctl.h>
#include <time.h>
#include <unistd.h>

// MARK: - Clocks and counters

uint64_t pg_smoothness_now(void) {
    return clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
}

uint64_t pg_smoothness_thread_cpu(void) {
    return clock_gettime_nsec_np(CLOCK_THREAD_CPUTIME_ID);
}

uint64_t pg_smoothness_process_cpu(void) {
    return clock_gettime_nsec_np(CLOCK_PROCESS_CPUTIME_ID);
}

uint64_t pg_smoothness_memory(void) {
    task_vm_info_data_t info;
    mach_msg_type_number_t count = TASK_VM_INFO_COUNT;
    if (task_info(mach_task_self(), TASK_VM_INFO, (task_info_t)&info, &count) != KERN_SUCCESS) {
        return 0;
    }
    return info.phys_footprint;
}

double pg_smoothness_process_start(void) {
    int name[4] = { CTL_KERN, KERN_PROC, KERN_PROC_PID, getpid() };
    struct kinfo_proc info;
    size_t size = sizeof(info);
    memset(&info, 0, sizeof(info));
    if (sysctl(name, 4, &info, &size, NULL, 0) != 0 || size == 0) {
        return 0.0;
    }
    return (double)info.kp_proc.p_starttime.tv_sec + (double)info.kp_proc.p_starttime.tv_usec / 1000000.0;
}

// MARK: - The sampler

/// About three seconds of an unbroken freeze between two reads.
#define PG_CAPACITY 1024
/// User-space addresses; also drops pointer authentication bits and Swift's mark on an async frame.
#define PG_ADDRESS_MASK 0x0000007FFFFFFFFFull
/// Quiet time after which the thread stops looking and waits to be woken.
#define PG_PARK_AFTER 250000000ull

static pg_smoothness_sample_t *pg_ring = NULL;
static _Atomic uint32_t pg_head = 0;
static _Atomic uint32_t pg_tail = 0;

static _Atomic uint64_t pg_turn = 0;
static _Atomic bool pg_running = false;
static _Atomic bool pg_parked = false;
/// Raised by every start and stop, so that a thread left over from an earlier run ends.
static _Atomic uint32_t pg_generation = 0;

static uint64_t pg_threshold = 0;
static uint64_t pg_interval = 0;
static thread_t pg_main_thread = MACH_PORT_NULL;
static uintptr_t pg_stack_high = 0;
static semaphore_t pg_semaphore = MACH_PORT_NULL;
static mach_timebase_info_data_t pg_timebase;

static void pg_sleep(uint64_t nanoseconds) {
    mach_wait_until(mach_absolute_time() + nanoseconds * pg_timebase.denom / pg_timebase.numer);
}

#if defined(__arm64__)
static void pg_take(uint64_t turn, uint64_t now) {
    uint32_t head = atomic_load_explicit(&pg_head, memory_order_relaxed);
    uint32_t tail = atomic_load_explicit(&pg_tail, memory_order_acquire);
    if (head - tail >= PG_CAPACITY) {
        return;
    }
    pg_smoothness_sample_t *sample = &pg_ring[head % PG_CAPACITY];
    sample->time = now;
    sample->turn = turn;
    sample->count = 0;
    sample->waiting = 0;

    thread_basic_info_data_t info;
    mach_msg_type_number_t info_count = THREAD_BASIC_INFO_COUNT;
    if (thread_info(pg_main_thread, THREAD_BASIC_INFO, (thread_info_t)&info, &info_count) == KERN_SUCCESS) {
        sample->waiting = (info.run_state == TH_STATE_WAITING || info.run_state == TH_STATE_UNINTERRUPTIBLE) ? 1 : 0;
    }

    // From here to `thread_resume` the main thread may hold any lock: no allocation, no lock, no log.
    if (thread_suspend(pg_main_thread) != KERN_SUCCESS) {
        return;
    }
    uint32_t count = 0;
    if (atomic_load_explicit(&pg_turn, memory_order_acquire) == turn) {
        arm_thread_state64_t state;
        mach_msg_type_number_t state_count = ARM_THREAD_STATE64_COUNT;
        if (thread_get_state(pg_main_thread, ARM_THREAD_STATE64, (thread_state_t)&state, &state_count) == KERN_SUCCESS) {
            uintptr_t low = (uintptr_t)arm_thread_state64_get_sp(state);
            uintptr_t frame = (uintptr_t)arm_thread_state64_get_fp(state) & PG_ADDRESS_MASK;
            sample->frames[count++] = (uint64_t)arm_thread_state64_get_pc(state) & PG_ADDRESS_MASK;
            while (count < PG_SMOOTHNESS_DEPTH && frame >= low && frame + 2 * sizeof(uintptr_t) <= pg_stack_high && (frame & 7) == 0) {
                uintptr_t next = ((const uintptr_t *)frame)[0] & PG_ADDRESS_MASK;
                uintptr_t address = ((const uintptr_t *)frame)[1] & PG_ADDRESS_MASK;
                if (address == 0) {
                    break;
                }
                sample->frames[count++] = address;
                if (next <= frame) {
                    break;
                }
                frame = next;
            }
        }
    }
    thread_resume(pg_main_thread);

    if (count == 0) {
        return;
    }
    sample->count = count;
    atomic_store_explicit(&pg_head, head + 1, memory_order_release);
}

static void *pg_sampler_main(void *argument) {
    uint32_t generation = (uint32_t)(uintptr_t)argument;
    pthread_setname_np("PureGram.smoothness");
    uint64_t quiet_since = 0;
    while (atomic_load(&pg_running) && atomic_load(&pg_generation) == generation) {
        uint64_t turn = atomic_load_explicit(&pg_turn, memory_order_acquire);
        uint64_t now = pg_smoothness_now();
        // A turn that begins while the thread sleeps is not older than the threshold when it wakes.
        uint64_t wait = pg_threshold;
        if (turn != 0) {
            wait = pg_interval;
            quiet_since = 0;
            uint64_t busy = now > turn ? now - turn : 0;
            if (busy >= pg_threshold) {
                pg_take(turn, now);
                if (busy > 1000000000ull) {
                    // A long freeze: the picture is clear, keep room for what comes next.
                    wait = pg_interval * 8;
                }
            } else {
                wait = pg_threshold - busy;
            }
        } else if (quiet_since == 0) {
            quiet_since = now;
        } else if (now - quiet_since > PG_PARK_AFTER) {
            atomic_store(&pg_parked, true);
            // A turn that began in between did not see the mark: look once more before sleeping.
            if (atomic_load(&pg_turn) == 0 && atomic_load(&pg_running)) {
                semaphore_wait(pg_semaphore);
            }
            atomic_store(&pg_parked, false);
            quiet_since = 0;
            continue;
        }
        pg_sleep(wait);
    }
    return NULL;
}
#endif

bool pg_smoothness_sampler_start(uint64_t threshold, uint64_t interval) {
#if defined(__arm64__)
    if (atomic_load(&pg_running)) {
        return true;
    }
    if (pthread_main_np() == 0) {
        return false;
    }
    mach_timebase_info(&pg_timebase);
    if (pg_ring == NULL) {
        pg_ring = calloc(PG_CAPACITY, sizeof(pg_smoothness_sample_t));
        if (pg_ring == NULL) {
            return false;
        }
    }
    if (pg_semaphore == MACH_PORT_NULL && semaphore_create(mach_task_self(), &pg_semaphore, SYNC_POLICY_FIFO, 0) != KERN_SUCCESS) {
        pg_semaphore = MACH_PORT_NULL;
        return false;
    }
    pg_main_thread = pthread_mach_thread_np(pthread_self());
    pg_stack_high = (uintptr_t)pthread_get_stackaddr_np(pthread_self());
    pg_threshold = threshold;
    pg_interval = interval;
    atomic_store(&pg_turn, 0);

    uint32_t generation = atomic_fetch_add(&pg_generation, 1) + 1;
    atomic_store(&pg_running, true);

    pthread_attr_t attributes;
    pthread_attr_init(&attributes);
    pthread_attr_setdetachstate(&attributes, PTHREAD_CREATE_DETACHED);
    pthread_attr_set_qos_class_np(&attributes, QOS_CLASS_USER_INTERACTIVE, 0);
    pthread_t thread;
    int result = pthread_create(&thread, &attributes, pg_sampler_main, (void *)(uintptr_t)generation);
    pthread_attr_destroy(&attributes);
    if (result != 0) {
        atomic_store(&pg_running, false);
        return false;
    }
    return true;
#else
    (void)threshold;
    (void)interval;
    return false;
#endif
}

void pg_smoothness_sampler_stop(void) {
    if (!atomic_exchange(&pg_running, false)) {
        return;
    }
    atomic_fetch_add(&pg_generation, 1);
    atomic_store(&pg_turn, 0);
    if (pg_semaphore != MACH_PORT_NULL) {
        semaphore_signal(pg_semaphore);
    }
}

void pg_smoothness_turn_began(uint64_t now) {
    atomic_store(&pg_turn, now);
    if (atomic_load(&pg_parked) && atomic_exchange(&pg_parked, false)) {
        semaphore_signal(pg_semaphore);
    }
}

void pg_smoothness_turn_ended(void) {
    atomic_store_explicit(&pg_turn, 0, memory_order_release);
}

int pg_smoothness_sampler_drain(pg_smoothness_sample_t *samples, int capacity) {
    if (pg_ring == NULL) {
        return 0;
    }
    uint32_t tail = atomic_load_explicit(&pg_tail, memory_order_relaxed);
    uint32_t head = atomic_load_explicit(&pg_head, memory_order_acquire);
    int count = 0;
    while (tail != head && count < capacity) {
        samples[count++] = pg_ring[tail % PG_CAPACITY];
        tail += 1;
    }
    atomic_store_explicit(&pg_tail, tail, memory_order_release);
    return count;
}

// MARK: - Images and names

int pg_smoothness_images(pg_smoothness_image_t *images, int capacity) {
    uint32_t total = _dyld_image_count();
    int found = 0;
    for (uint32_t index = 0; index < total; index++) {
        const struct mach_header *header = _dyld_get_image_header(index);
        const char *path = _dyld_get_image_name(index);
        if (header == NULL || path == NULL || header->magic != MH_MAGIC_64) {
            continue;
        }
        pg_smoothness_image_t image;
        memset(&image, 0, sizeof(image));
        image.path = path;
        const uint8_t *cursor = (const uint8_t *)header + sizeof(struct mach_header_64);
        for (uint32_t i = 0; i < header->ncmds; i++) {
            const struct load_command *command = (const struct load_command *)cursor;
            if (command->cmd == LC_SEGMENT_64) {
                const struct segment_command_64 *segment = (const struct segment_command_64 *)cursor;
                if (strcmp(segment->segname, SEG_TEXT) == 0) {
                    image.start = (uint64_t)(uintptr_t)header;
                    image.end = image.start + segment->vmsize;
                }
            } else if (command->cmd == LC_UUID) {
                memcpy(image.uuid, ((const struct uuid_command *)cursor)->uuid, sizeof(image.uuid));
            }
            cursor += command->cmdsize;
        }
        if (image.end == 0) {
            continue;
        }
        if (found < capacity) {
            images[found] = image;
        }
        found += 1;
    }
    return found;
}

bool pg_smoothness_symbol(uint64_t address, char *name, int capacity) {
    Dl_info info;
    if (capacity <= 0 || dladdr((const void *)(uintptr_t)address, &info) == 0 || info.dli_sname == NULL) {
        return false;
    }
    strlcpy(name, info.dli_sname, (size_t)capacity);
    return true;
}
