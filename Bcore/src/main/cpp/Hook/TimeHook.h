#ifndef SANDBOX_TIME_HOOK_H
#define SANDBOX_TIME_HOOK_H

#include <stdint.h>

class TimeHook {
public:
    // mode 1: millis is the frozen epoch time. mode 2: millis is an offset.
    static bool install(int mode, int64_t millis);
};

#endif
