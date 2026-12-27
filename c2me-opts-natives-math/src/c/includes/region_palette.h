// SPDX-License-Identifier: LGPL-3.0-only
#pragma once

#include <immintrin.h>
#include <stdint.h>

static inline void pack_first_id(uint8_t id, uint8_t *table, uint8_t *order, int *size) {
    if (table[id] == 0x80) {
        table[id] = (uint8_t)*size;
        order[(*size)++] = id;
    }
}

// A four-bit section is 2048 bytes. On x86 its first id is the low nibble
// of the first byte, just as for a Java long read from its low bit up.
static inline int32_t pack_nibbles(const uint8_t *restrict source, uint8_t *restrict stored,
                                    uint8_t *restrict order) {
    uint8_t table[16];
    __builtin_memset(table, 0x80, sizeof(table));
    __m256i shuffle = _mm256_set1_epi8(-128);
    const __m256i mask = _mm256_set1_epi8(15);
    int size = 0;
    for (int p = 0; p < 2048; p += 32) {
        const __m256i block = _mm256_loadu_si256((const __m256i_u *)(source + p));
        const __m256i low = _mm256_and_si256(mask, block);
        const __m256i high = _mm256_and_si256(mask, _mm256_srli_epi16(block, 4));
        __m256i a, b;
        for (;;) {
            a = _mm256_shuffle_epi8(shuffle, low);
            b = _mm256_shuffle_epi8(shuffle, high);
            const uint32_t missing = (uint32_t)_mm256_movemask_epi8(_mm256_or_si256(a, b));
            if (__builtin_expect(!missing, 1)) break;
            // Only an unassigned id has its sign bit set. Visit the first
            // such byte in order, at most sixteen times in the whole call.
            uint8_t bytes[32];
            _mm256_storeu_si256((__m256i_u *)bytes, block);
            const uint8_t pair = bytes[__builtin_ctz(missing)];
            pack_first_id(pair & 15, table, order, &size);
            pack_first_id(pair >> 4, table, order, &size);
            shuffle = _mm256_broadcastsi128_si256(_mm_loadu_si128((const __m128i_u *)table));
        }
        _mm256_storeu_si256((__m256i_u *)(stored + p), _mm256_or_si256(a, _mm256_slli_epi16(b, 4)));
    }
    return size;
}
