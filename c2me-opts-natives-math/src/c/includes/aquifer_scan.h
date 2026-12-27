#pragma once

#include <immintrin.h>
#include <stdint.h>

// Ordered tests matter: a NaN is neither guaranteed air nor guaranteed ground.
static inline int32_t aquifer_air_suffix(const float *values, int32_t count) {
    int32_t end = count;
#if defined(__AVX512F__)
    for (; end >= 16; end -= 16) {
        __m512 a = _mm512_loadu_ps(values + end - 16);
        if (_mm512_cmp_ps_mask(a, _mm512_setzero_ps(), _CMP_NLE_UQ)) break;
    }
#else
    for (; end >= 8; end -= 8) {
        __m256 a = _mm256_loadu_ps(values + end - 8);
        if (_mm256_movemask_ps(_mm256_cmp_ps(a, _mm256_setzero_ps(), _CMP_NLE_UQ))) break;
    }
#endif
    return count - end;
}

static inline void aquifer_openings(const float *restrict values, uint64_t *restrict masks, int32_t count) {
    for (; count > 0; count -= 64) {
        int32_t k = 0;
        uint64_t mask = 0;
#if defined(__AVX512F__)
        for (; k < 64 && k < count; k += 16) {
            uint16_t lanes = count - k >= 16 ? 0xffff : (1u << (count - k)) - 1u;
            __m512 a = _mm512_maskz_loadu_ps(lanes, values + k);
            mask |= (uint64_t)_mm512_mask_cmp_ps_mask(lanes, a, _mm512_setzero_ps(), _CMP_NGT_UQ) << k;
        }
#else
        for (; k < 64 && k + 8 <= count; k += 8) {
            __m256 a = _mm256_loadu_ps(values + k);
            mask |= (uint64_t)_mm256_movemask_ps(_mm256_cmp_ps(a, _mm256_setzero_ps(), _CMP_NGT_UQ)) << k;
        }
        for (; k < 64 && k < count; k++) mask |= (uint64_t)!(values[k] > 0.0f) << k;
#endif
        *masks++ = mask;
        if (count > 64) values += 64;
    }
}
