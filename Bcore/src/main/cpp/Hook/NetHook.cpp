// Best-effort network block. Raw system calls and work delegated to other
// processes (system services, other apps) are not covered.
#include "NetHook.h"

#include <dlfcn.h>
#include <errno.h>
#include <sys/socket.h>
#include <sys/types.h>

#include "Dobby/dobby.h"
#include "Log.h"
#include "NetFilter.h"

namespace {

int (*orig_connect)(int, const struct sockaddr *, socklen_t) = nullptr;
ssize_t (*orig_sendto)(int, const void *, size_t, int, const struct sockaddr *, socklen_t) = nullptr;
ssize_t (*orig_sendmsg)(int, const struct msghdr *, int) = nullptr;
int (*orig_sendmmsg)(int, struct mmsghdr *, unsigned int, int) = nullptr;

bool blocked(const void *addr, socklen_t len) {
    if (!sandboxIsBlockedAddress(static_cast<const struct sockaddr *>(addr), len)) return false;
    errno = ENETUNREACH;
    return true;
}

int new_connect(int fd, const struct sockaddr *addr, socklen_t len) {
    if (blocked(addr, len)) return -1;
    return orig_connect(fd, addr, len);
}

ssize_t new_sendto(int fd, const void *buf, size_t size, int flags,
                   const struct sockaddr *addr, socklen_t len) {
    if (blocked(addr, len)) return -1;
    return orig_sendto(fd, buf, size, flags, addr, len);
}

ssize_t new_sendmsg(int fd, const struct msghdr *msg, int flags) {
    if (msg != nullptr && blocked(msg->msg_name, msg->msg_namelen)) return -1;
    return orig_sendmsg(fd, msg, flags);
}

int new_sendmmsg(int fd, struct mmsghdr *msgs, unsigned int count, int flags) {
    for (unsigned int i = 0; msgs != nullptr && i < count; ++i) {
        if (blocked(msgs[i].msg_hdr.msg_name, msgs[i].msg_hdr.msg_namelen)) return -1;
    }
    return orig_sendmmsg(fd, msgs, count, flags);
}

bool hook(void *libc, const char *name, void *replacement, void **original) {
    void *target = dlsym(libc, name);
    if (target == nullptr || DobbyHook(target, replacement, original) != 0) {
        ALOGE("network hook failed: %s", name);
        return false;
    }
    return true;
}

}  // namespace

bool NetHook::install() {
    static bool installed = false;
    if (installed) return true;
    void *libc = dlopen("libc.so", RTLD_NOW);
    if (libc == nullptr) return false;
    bool ok = hook(libc, "connect", reinterpret_cast<void *>(new_connect),
                   reinterpret_cast<void **>(&orig_connect));
    ok = ok && hook(libc, "sendto", reinterpret_cast<void *>(new_sendto),
                    reinterpret_cast<void **>(&orig_sendto));
    ok = ok && hook(libc, "sendmsg", reinterpret_cast<void *>(new_sendmsg),
                    reinterpret_cast<void **>(&orig_sendmsg));
    // sendmmsg is available from Android 5.0, the minimum we support.
    ok = ok && hook(libc, "sendmmsg", reinterpret_cast<void *>(new_sendmmsg),
                    reinterpret_cast<void **>(&orig_sendmmsg));
    installed = ok;
    return ok;
}
