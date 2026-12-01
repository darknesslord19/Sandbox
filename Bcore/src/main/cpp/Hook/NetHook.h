#ifndef SANDBOX_NET_HOOK_H
#define SANDBOX_NET_HOOK_H

class NetHook {
public:
    // Blocks outgoing connections of the current (guest) process.
    static bool install();
};

#endif
