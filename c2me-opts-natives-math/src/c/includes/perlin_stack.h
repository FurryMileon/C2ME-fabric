#pragma once

#include <ext_math.h>

#if defined(__AVX512VBMI__)
// All columns of a 4x8x4 overworld lattice use the same 49 Y positions.
// Keep the Y fractions, fades and both byte permutation tables together with
// the octave's horizontal transform. No pointers into the Java heap escape.
typedef struct {
    uint8_t perm[256], pairs[256], cell[64];
    float y[49], fade[49];
    double originX, originZ, scale;
    float amplitude;
} perlin_layer_t;
_Static_assert(sizeof(perlin_layer_t) == 1000, "PerlinStack layer size");

static inline void prepare_perlin_layer(perlin_layer_t *restrict layer, const uint8_t *restrict perm,
                                        double ox, double oy, double oz, double xzScale, double yScale,
                                        float amplitude, double smear) {
    layer->originX = ox;
    layer->originZ = oz;
    layer->scale = xzScale;
    layer->amplitude = amplitude;
    __builtin_memcpy(layer->perm, perm, 256);
    for (unsigned i = 0; i < 256; i++) {
        layer->pairs[i] = (uint8_t)((perm[i] & 15u) | (perm[(i + 1) & 255u] << 4));
    }
    for (int i = 0; i < 49; i++) {
        const double y = (double)(i * 8 - 64) * yScale;
        const double yy = math_octave_maintainPrecision(y) + oy;
        const double fl = floor(yy), rel = yy - fl;
        // LegacyPerlinNoiseSampler.adjustY widens a float epsilon to double.
        const double adjust = smear == 0.0 ? 0.0 :
                floor((y >= 0.0 && y < rel ? y : rel) / smear + (double)1.0e-7f) * smear;
        layer->cell[i] = (uint8_t)(int32_t)fl;
        layer->y[i] = (float)(rel - adjust);
        layer->fade[i] = math_perlinFade((float)rel);
    }
}

static inline bool perlin_axis(int32_t start, int count, double scale, double origin,
                               uint8_t *cell, float *fraction) {
    for (int i = 0; i < count; i++) {
        const double point = math_octave_maintainPrecision((double)(start + 4 * i) * scale) + origin;
        const double fl = floor(point);
        const float f = (float)(point - fl);
        // Keep the ordinary endpoint path for signed zero. In the interior each
        // dot has a nonzero horizontal term, so exact cancellation gives +0.
        if (!(f > 0.0f && f < 1.0f)) return false;
        cell[i] = (uint8_t)(int32_t)fl;
        fraction[i] = f;
    }
    return true;
}

static inline bool sample_perlin_stack(const perlin_layer_t *restrict layers, int count, float *restrict output,
                                       int nx, int nz, int32_t x, int32_t z) {
    for (int n = 0; n < count; n++) {
        const perlin_layer_t *layer = layers + n;
        float fx[5], fz[5], dz[5];
        uint8_t px[5], pz[5];
        if (!perlin_axis(x, nx, layer->scale, layer->originX, px, fx) ||
            !perlin_axis(z, nz, layer->scale, layer->originZ, pz, fz)) return false;
        for (int i = 0; i < nz; i++) dz[i] = math_perlinFade(fz[i]);

        c2me_perlin_perm perm, pairs;
        __builtin_memcpy(&perm, layer->perm, 256);
        __builtin_memcpy(&pairs, layer->pairs, 256);
        __m512i rows[4];
        for (int j = 0; j < 4; j++) {
            const __m128i cells = _mm_loadu_si128((const void *)(layer->cell + 16 * j));
            rows[j] = _mm512_mullo_epi32(_mm512_cvtepu8_epi32(cells), _mm512_set1_epi32(0x01010101));
        }
        float *out = output;
        for (int ix = 0; ix < nx; ix++) {
            const uint32_t a = layer->perm[px[ix]], b = layer->perm[(px[ix] + 1) & 255];
            const __m512i first = _mm512_set1_epi32((int)(a | (b << 8) |
                    (((a + 1) & 255) << 16) | (((b + 1) & 255) << 24)));
            __m512i edges[4];
            for (int j = 0; j < 4; j++) edges[j] = c2me_perlin_lookup(&perm, _mm512_add_epi8(rows[j], first));
            const float dx = math_perlinFade(fx[ix]);
            for (int iz = 0; iz < nz; iz++) {
                c2me_perlin_column(&pairs, edges, 49, pz[iz], fx[ix], fx[ix] - 1.f, dx, layer->y, layer->fade,
                                   fz[iz], fz[iz] - 1.f, dz[iz], false, out, layer->amplitude);
                out += 49;
            }
        }
    }
    return true;
}
#endif
