#ifndef SANDBOX_NET_FILTER_H
#define SANDBOX_NET_FILTER_H

#include <netinet/in.h>
#include <stddef.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>

// Pure decision function, kept header-only so it can be tested on a host.
// Loopback and local sockets stay usable; the DNS proxy does not, because
// host names alone can carry data out.
inline bool sandboxIsBlockedAddress(const struct sockaddr *addr, socklen_t len) {
    if (addr == nullptr || len < sizeof(sa_family_t)) return false;
    if (addr->sa_family == AF_INET) {
        if (len < sizeof(struct sockaddr_in)) return false;
        const auto *in = reinterpret_cast<const struct sockaddr_in *>(addr);
        return (ntohl(in->sin_addr.s_addr) >> 24) != 127;
    }
    if (addr->sa_family == AF_INET6) {
        if (len < sizeof(struct sockaddr_in6)) return true;
        const auto *in6 = reinterpret_cast<const struct sockaddr_in6 *>(addr);
        if (IN6_IS_ADDR_LOOPBACK(&in6->sin6_addr)) return false;
        if (IN6_IS_ADDR_V4MAPPED(&in6->sin6_addr)) return in6->sin6_addr.s6_addr[12] != 127;
        return true;
    }
    if (addr->sa_family == AF_UNIX) {
        const size_t offset = offsetof(struct sockaddr_un, sun_path);
        if (len <= offset) return false;
        const auto *un = reinterpret_cast<const struct sockaddr_un *>(addr);
        static const char kDns[] = "/dev/socket/dnsproxyd";
        const size_t size = sizeof(kDns) - 1;
        return len - offset >= size && memcmp(un->sun_path, kDns, size) == 0 &&
               (len - offset == size || un->sun_path[size] == '\0');
    }
    return false;
}

#endif
