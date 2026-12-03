// Shim for std::__ndk1::__hash_memory, removed from libc++ in NDK r27 but still
// referenced by nihui's opencv-mobile static libs (built with an older NDK).
// Implements the same legacy murmur2 hash used by old libc++.
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace std {
inline namespace __ndk1 {

size_t __hash_memory(const void* ptr, size_t len) noexcept {
    const unsigned char* data = static_cast<const unsigned char*>(ptr);
    if constexpr (sizeof(size_t) == 8) {
        const size_t m = 0xc6a4a7935bd1e995ULL;
        const int r = 47;
        size_t h = len * m;
        size_t remaining = len;
        while (remaining >= 8) {
            size_t k;
            std::memcpy(&k, data, 8);
            k *= m;
            k ^= k >> r;
            k *= m;
            h ^= k;
            h *= m;
            data += 8;
            remaining -= 8;
        }
        switch (remaining) {
            case 7: h ^= static_cast<size_t>(data[6]) << 48; [[fallthrough]];
            case 6: h ^= static_cast<size_t>(data[5]) << 40; [[fallthrough]];
            case 5: h ^= static_cast<size_t>(data[4]) << 32; [[fallthrough]];
            case 4: h ^= static_cast<size_t>(data[3]) << 24; [[fallthrough]];
            case 3: h ^= static_cast<size_t>(data[2]) << 16; [[fallthrough]];
            case 2: h ^= static_cast<size_t>(data[1]) << 8;  [[fallthrough]];
            case 1: h ^= static_cast<size_t>(data[0]); h *= m;
        }
        h ^= h >> r;
        h *= m;
        h ^= h >> r;
        return h;
    } else {
        const size_t m = 0x5bd1e995U;
        const int r = 24;
        size_t h = len;
        size_t remaining = len;
        while (remaining >= 4) {
            uint32_t k;
            std::memcpy(&k, data, 4);
            size_t kz = k;
            kz *= m;
            kz ^= kz >> r;
            kz *= m;
            h *= m;
            h ^= kz;
            data += 4;
            remaining -= 4;
        }
        switch (remaining) {
            case 3: h ^= static_cast<size_t>(data[2]) << 16; [[fallthrough]];
            case 2: h ^= static_cast<size_t>(data[1]) << 8;  [[fallthrough]];
            case 1: h ^= static_cast<size_t>(data[0]); h *= m;
        }
        h ^= h >> 13;
        h *= m;
        h ^= h >> 15;
        return h;
    }
}

} // inline namespace __ndk1
} // namespace std
