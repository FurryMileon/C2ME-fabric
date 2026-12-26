#include <ext_math.h>
#include <FastNoiseLite.h>
#include <target_macros.h>


TARGET_IMPL(c2me_natives_noise_perlin_sample_legacy_area, void, (const uint32_t *restrict const table,
                const double originX, const double originY, const double originZ,
                const double yScale, float *restrict const output,
                const int32_t sizeX, const int32_t sizeY, const int32_t sizeZ,
                const int32_t minBlockX, const int32_t minBlockY, const int32_t minBlockZ,
                const int32_t stepBlockX, const int32_t stepBlockY, const int32_t stepBlockZ,
                const double scaleXz, const double scaleY, const float outputScale) {
    math_noise_perlin_sample_legacy_area(table, originX, originY, originZ, yScale, output, sizeX,
                            sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ, scaleXz, scaleY,
                            outputScale);
})

TARGET_IMPL(c2me_natives_noise_perlin_sample_base_area, void, (const uint32_t *restrict const table,
                const double originX, const double originY, const double originZ,
                float *restrict const output,
                const int32_t sizeX, const int32_t sizeY, const int32_t sizeZ,
                const int32_t minBlockX, const int32_t minBlockY, const int32_t minBlockZ,
                const int32_t stepBlockX, const int32_t stepBlockY, const int32_t stepBlockZ,
                const double scaleXz, const double scaleY, const float outputScale) {
    math_noise_perlin_sample_base_area(table, originX, originY, originZ, output, sizeX,
                            sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ, scaleXz, scaleY,
                            outputScale);
})

TARGET_IMPL(c2me_natives_noise_perlin_sample_shifted_legacy_area, void, (const uint32_t *restrict table,
                double originX, double originY,
                double originZ, double yScale, float *restrict output, int32_t sizeX,
                int32_t sizeY, int32_t sizeZ, int32_t minBlockX, int32_t minBlockY,
                int32_t minBlockZ, int32_t stepBlockX, int32_t stepBlockY,
                int32_t stepBlockZ,
                const double preScaleXz, const double preScaleY,
                const float *restrict shiftX, const float *restrict shiftY,
                const float *restrict shiftZ,
                double scaleXz, double scaleY, float outputScale) {
    math_noise_perlin_sample_shifted_legacy_area(table, originX, originY, originZ, yScale, output, sizeX,
                            sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ,
                            preScaleXz, preScaleY,
                            shiftX, shiftY, shiftZ,
                            scaleXz, scaleY,
                            outputScale);
})

TARGET_IMPL(c2me_natives_noise_perlin_sample_shifted_base_area, void, (const uint32_t *restrict table,
                double originX, double originY,
                double originZ, float *restrict output, int32_t sizeX,
                int32_t sizeY, int32_t sizeZ, int32_t minBlockX, int32_t minBlockY,
                int32_t minBlockZ, int32_t stepBlockX, int32_t stepBlockY,
                int32_t stepBlockZ,
                const double preScaleXz, const double preScaleY,
                const float *restrict shiftX, const float *restrict shiftY,
                const float *restrict shiftZ,
                double scaleXz, double scaleY, float outputScale) {
    math_noise_perlin_sample_shifted_base_area(table, originX, originY, originZ, output, sizeX,
                            sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ,
                            preScaleXz, preScaleY,
                            shiftX, shiftY, shiftZ,
                            scaleXz, scaleY,
                            outputScale);
})

TARGET_IMPL(c2me_natives_end_islands_sample, float, (const aligned_uint32_ptr simplex_permutations, const int32_t x, const int32_t z) {
    return math_end_islands_sample(simplex_permutations, x, z);
})

TARGET_IMPL(c2me_natives_biome_access_sample, uint32_t, (const int64_t theSeed, const int32_t x, const int32_t y, const int32_t z) {
    return math_biome_access_sample(theSeed, x, y, z);
})

TARGET_IMPL(c2me_natives_aquifer_refreshDistPosIdx, void, (const uint16_t *restrict const packedBlockPositions,
                                                           uint32_t *restrict const res,
                                                           const aquifer_data_t *restrict const aquiferData,
                                                           const int32_t x, const int32_t y, const int32_t z) {
    math_aquifer_refreshDistPosIdx(packedBlockPositions, res, aquiferData, x, y, z);
})

//TARGET_IMPL(c2me_natives_biome_search_tree_calc, uint32_t, (const biome_search_tree_node_t * restrict const nodes,
//                                                             const uint16_t * restrict const target,
//                                                             const uint32_t nodes_c, const uint32_t tree_depth) {
//    return math_biome_search_tree_calc(nodes, target, nodes_c, tree_depth);
//})

TARGET_IMPL(c2me_natives_biome_search_tree_calc_args, uint32_t, (const biome_search_tree_node_t * restrict const nodes,
                                                                 const uint32_t nodes_c, const uint32_t tree_depth,
                                                                 int16_t p0, int16_t p1, int16_t p2, int16_t p3,
                                                                 int16_t p4, int16_t p5, int16_t p6) {
    return math_biome_search_tree_calc_args(nodes, nodes_c, tree_depth, p0, p1, p2, p3, p4, p5, p6);
})

// TARGET_IMPL(c2me_natives_fnlGetNoise3D, float, (const fnl_state *const state, double x, double y, double z) {
//     return fnlGetNoise3D(state, x, y, z);
// })

// Full 4x8x4 linear cells, X/Z/Y order. The caller validates both arrays and
// rejects aliasing, partial cells, non-finite values and potential overflow.
// Keep all multiply/add pairs separate (-ffp-contract=off), including lane 0.
typedef float density_cell_t __attribute__((vector_size(32)));
static const density_cell_t density_offsets = {0.f, 1.f, 2.f, 3.f, 4.f, 5.f, 6.f, 7.f};

TARGET_IMPL(c2me_natives_upscale_5x49x5, void, (const float *restrict input, float *restrict output) {
    for (int x = 0; x < 16; ++x) {
        const float wx = (float) (x & 3) * .25f;
        const float *a = input + (x >> 2) * (5 * 49);
        const float *b = a + 5 * 49;
        float plane[5 * 49];
        for (int i = 0; i < 5 * 49; ++i) plane[i] = (1.f - wx) * a[i] + wx * b[i];

        for (int z = 0; z < 16; ++z) {
            const float wz = (float) (z & 3) * .25f;
            const float *left = plane + (z >> 2) * 49;
            const float *right = left + 49;
            float knots[49];
            for (int y = 0; y < 49; ++y) knots[y] = (1.f - wz) * left[y] + wz * right[y];
            for (int y = 0; y < 48; ++y) {
                const float slope = (knots[y + 1] - knots[y]) * .125f;
                const density_cell_t block = knots[y] + slope * density_offsets;
                // Heap arrays are not necessarily aligned at vector width.
                __builtin_memcpy(output, &block, sizeof(block));
                output += 8;
            }
        }
    }
})

// Sparse columns favor the branchy Java loop on narrower SIMD targets.
#if defined(__clang__) && defined(__AVX2__)
// Linear X and Z interpolation in the same order as RidgeProgram.xz.
static inline void ridge_knots(const float *src, float *dst, float fx, float fz) {
    for (int y = 0; y < 49; ++y) {
        const float left = (1.f - fx) * src[y] + fx * src[y + 245];
        const float right = (1.f - fx) * src[y + 49] + fx * src[y + 294];
        dst[y] = (1.f - fz) * left + fz * right;
    }
}

typedef float ridge_cell_t __attribute__((ext_vector_type(8)));
static inline ridge_cell_t ridge_cell(const float *src) {
    const float slope = (src[1] - src[0]) * .125f;
    return src[0] + slope * (ridge_cell_t)density_offsets;
}

// All four grids are already sampled, finite and bounded. Expand one column
// at a time, keeping the branch decision per lane, including exact ties.
TARGET_IMPL(c2me_natives_ridge_5x49x5, void, (const float *p, const float *w, const float *a, const float *b,
           float *restrict out, float lo, float hi, float flat, float factor) {
    for (int x = 0; x < 16; ++x) {
        const float fx = (float)(x & 3) * .25f;
        for (int z = 0; z < 16; ++z) {
            const float fz = (float)(z & 3) * .25f;
            const int k = (x >> 2) * 245 + (z >> 2) * 49;
            float gate[49];
            float width[49];
            float first[49];
            float second[49];
            ridge_knots(p + k, gate, fx, fz);
            ridge_knots(w + k, width, fx, fz);
            ridge_knots(a + k, first, fx, fz);
            ridge_knots(b + k, second, fx, fz);
            for (int y = 0; y < 48; ++y) {
                const ridge_cell_t value = ridge_cell(gate + y);
                const ridge_cell_t left = __builtin_elementwise_abs(ridge_cell(first + y));
                const ridge_cell_t right = __builtin_elementwise_abs(ridge_cell(second + y));
                const ridge_cell_t peak = left >= right ? left : right;
                const ridge_cell_t result = ((value >= lo) & (value < hi)) ? (ridge_cell_t)flat
                        : ridge_cell(width + y) + peak * factor;
                __builtin_memcpy(out, &result, sizeof(result));
                out += 8;
            }
        }
    }
})
#endif



// The element loops of the add, min and squeeze density samplers. MINPS keeps the
// second operand on unordered or equal inputs, which is exactly the game's `if (b < a) a = b`.
TARGET_IMPL(c2me_natives_buffer_add, void, (float *restrict out, const float *restrict other, int32_t count) {
    for (int32_t i = 0; i < count; ++i) out[i] = out[i] + other[i];
})

TARGET_IMPL(c2me_natives_buffer_min, void, (float *restrict out, const float *restrict other, int32_t count) {
    for (int32_t i = 0; i < count; ++i) out[i] = other[i] < out[i] ? other[i] : out[i];
})

TARGET_IMPL(c2me_natives_buffer_squeeze, void, (float *restrict out, int32_t count) {
    for (int32_t i = 0; i < count; ++i) {
        const float value = out[i];
        const float c = value < -1.0f ? -1.0f : value > 1.0f ? 1.0f : value;
        out[i] = c / 2.0f - c * c * c / 24.0f;
    }
})
