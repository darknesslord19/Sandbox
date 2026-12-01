// Overrides the wall clock of the current (guest) process only.
// Monotonic clocks are left alone so timers and animations keep working.
// Code that issues raw system calls is not affected.
#include "TimeHook.h"

#include <dlfcn.h>
#include <sys/time.h>
#include <time.h>

#include "Dobby/dobby.h"
#include "Log.h"

namespace {

constexpr int kFrozen = 1;
constexpr int kShifted = 2;

int g_mode = 0;
int64_t g_millis = 0;

int (*orig_clock_gettime)(clockid_t, struct timespec *) = nullptr;
int (*orig_gettimeofday)(struct timeval *, struct timezone *) = nullptr;
time_t (*orig_time)(time_t *) = nullptr;

void transform(struct timespec *ts) {
    if (g_mode == kFrozen) {
        ts->tv_sec = static_cast<time_t>(g_millis / 1000);
        ts->tv_nsec = static_cast<long>((g_millis % 1000) * 1000000);
    } else if (g_mode == kShifted) {
        int64_t nsec = ts->tv_nsec + (g_millis % 1000) * 1000000;
        int64_t sec = ts->tv_sec + g_millis / 1000;
        if (nsec < 0) {
            nsec += 1000000000;
            sec -= 1;
        } else if (nsec >= 1000000000) {
            nsec -= 1000000000;
            sec += 1;
        }
        ts->tv_sec = static_cast<time_t>(sec);
        ts->tv_nsec = static_cast<long>(nsec);
    }
}

int new_clock_gettime(clockid_t id, struct timespec *ts) {
    int result = orig_clock_gettime(id, ts);
    if (result == 0 && ts != nullptr &&
        (id == CLOCK_REALTIME || id == CLOCK_REALTIME_COARSE)) {
        transform(ts);
    }
    return result;
}

// gettimeofday and time always derive from the untouched clock, so an offset
// can never be applied twice.
int new_gettimeofday(struct timeval *tv, struct timezone *tz) {
    if (tz != nullptr) {
        struct timeval ignored;
        orig_gettimeofday(&ignored, tz);
    }
    if (tv == nullptr) return 0;
    struct timespec ts;
    if (orig_clock_gettime(CLOCK_REALTIME, &ts) != 0) return -1;
    transform(&ts);
    tv->tv_sec = ts.tv_sec;
    tv->tv_usec = ts.tv_nsec / 1000;
    return 0;
}

time_t new_time(time_t *out) {
    struct timespec ts;
    if (orig_clock_gettime(CLOCK_REALTIME, &ts) != 0) return static_cast<time_t>(-1);
    transform(&ts);
    if (out != nullptr) *out = ts.tv_sec;
    return ts.tv_sec;
}

bool hook(void *libc, const char *name, void *replacement, void **original) {
    void *target = dlsym(libc, name);
    if (target == nullptr || DobbyHook(target, replacement, original) != 0) {
        ALOGE("time hook failed: %s", name);
        return false;
    }
    return true;
}

}  // namespace

bool TimeHook::install(int mode, int64_t millis) {
    static bool installed = false;
    if (mode != kFrozen && mode != kShifted) return false;
    g_millis = millis;
    g_mode = mode;
    if (installed) return true;
    void *libc = dlopen("libc.so", RTLD_NOW);
    if (libc == nullptr) return false;
    // clock_gettime must come first: the other two depend on its trampoline.
    installed =
        hook(libc, "clock_gettime", reinterpret_cast<void *>(new_clock_gettime),
             reinterpret_cast<void **>(&orig_clock_gettime)) &&
        hook(libc, "gettimeofday", reinterpret_cast<void *>(new_gettimeofday),
             reinterpret_cast<void **>(&orig_gettimeofday)) &&
        hook(libc, "time", reinterpret_cast<void *>(new_time),
             reinterpret_cast<void **>(&orig_time));
    return installed;
}
