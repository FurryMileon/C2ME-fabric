// SPDX-License-Identifier: LGPL-3.0-only
// The included libdeflate sources are MIT licensed. See vendor/libdeflate/COPYING.

#define FREESTANDING
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wunused-function"
#pragma clang diagnostic ignored "-Wunused-parameter"
#pragma clang diagnostic ignored "-Wsign-compare"
#include "vendor/libdeflate/lib/x86/cpu_features.c"
#include "vendor/libdeflate/lib/deflate_compress.c"
#include "vendor/libdeflate/lib/adler32.c"
#include "vendor/libdeflate/lib/zlib_compress.c"
#pragma clang diagnostic pop

// Java owns one opaque workspace per concurrent compression operation. The
// workspace can be reused after either success or a short output buffer.
enum { WORKSPACE_ALIGNMENT = 64 };
typedef struct libdeflate_compressor Compressor;
static_assert(alignof(Compressor) <= WORKSPACE_ALIGNMENT);
static_assert(sizeof(Compressor) <= INT32_MAX - (WORKSPACE_ALIGNMENT - 1));

int c2me_zlib_size(void) {
    return (int)((sizeof(Compressor) + WORKSPACE_ALIGNMENT - 1) & ~(size_t)(WORKSPACE_ALIGNMENT - 1));
}

static inline bool valid_workspace(const void *workspace) {
    return workspace && ((uintptr_t)workspace & (WORKSPACE_ALIGNMENT - 1)) == 0;
}

int c2me_zlib_init(void *workspace, int size) {
    if (!valid_workspace(workspace) || size < c2me_zlib_size()) return 0;
    // On chunk records level 5 is faster than zlib's level 6 and its output is still slightly smaller.
    c2me_init_level5(workspace);
    return 1;
}

static inline bool overlap(const void *a, size_t lengthA, const void *b, size_t lengthB) {
    uintptr_t x = (uintptr_t)a, y = (uintptr_t)b;
    return lengthA && lengthB && (x <= y ? y - x < lengthA : x - y < lengthB);
}

int c2me_zlib_compress(void *workspace, const unsigned char *in, int length,
                       unsigned char *out, int capacity) {
    if (!valid_workspace(workspace) || !in || !out || length < 0 || capacity <= 0) return 0;
    if (overlap(in, length, out, capacity) ||
        overlap(workspace, sizeof(Compressor), in, length) ||
        overlap(workspace, sizeof(Compressor), out, capacity)) return 0;
    Compressor *c = workspace;
    if (c->impl != deflate_compress_lazy || c->compression_level != 5) return 0;
    return (int)libdeflate_zlib_compress(c, in, (size_t)length, out, (size_t)capacity);
}
