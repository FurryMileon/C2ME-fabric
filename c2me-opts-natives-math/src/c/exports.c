#include <ext_math.h>
#include <FastNoiseLite.h>
#include <ore_columns.h>
#include <target_macros.h>

#ifdef __AVX2__
#include <region_palette.h>
TARGET_IMPL(c2me_natives_pack_nibbles, int32_t, (const uint8_t *restrict source,
                uint8_t *restrict stored, uint8_t *restrict order) {
    return pack_nibbles(source, stored, order);
})
#endif

TARGET_IMPL(c2me_natives_ore_columns, int64_t, (const double *restrict spheres, int32_t *restrict low,
                int32_t *restrict high, int32_t size, int32_t lowest, int32_t highest,
                int32_t x, int32_t z, int32_t width) {
    return ore_columns(spheres, low, high, size, lowest, highest, x, z, width);
})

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

TARGET_IMPL(c2me_natives_aquifer_column, void, (const uint16_t *restrict positions, uint32_t *restrict out,
                uint32_t base, uint32_t width, uint32_t stride, int32_t bx, int32_t bz) {
    math_aquifer_column(positions, out, base, width, stride, bx, bz);
})

// Narrower targets keep the Java column loop.
#if defined(__clang__) && defined(__AVX2__)
typedef double fiddle_f64x4 __attribute__((ext_vector_type(4)));
typedef int64_t fiddle_i64x4 __attribute__((ext_vector_type(4)));
typedef uint8_t fiddle_u8x4 __attribute__((ext_vector_type(4)));

// Nearest of the eight jittered corners for every block of a box inside one noise cell, with
// GenerationBiomeView.getBiome's operation order and first-corner tie break. cell is the index of the
// cell's first corner. Writes the lut byte of the winner into a 16x16x16 section in y, z, x order
// and returns nonzero if one of the written bytes was 0xFF.
TARGET_IMPL(c2me_natives_biome_fiddle_cell, uint32_t, (const double *restrict jitters, uint8_t *restrict section,
            int32_t cell, int32_t offset, int32_t height, uint64_t lut, double x, double y, double z,
            int32_t sizeX, int32_t sizeY, int32_t sizeZ) {
    uint8_t *const out = section + offset;
    const fiddle_f64x4 dx = x + ((fiddle_f64x4){0.0, 0.25, 0.5, 0.75});
    fiddle_f64x4 xy[8][4];
    double zz[8][4];
    for (int c = 0; c < 8; ++c) {
        const double *const jitter = jitters + 3 * (cell + ((c >> 2) * 6 + (c & 1)) * height + ((c >> 1) & 1));
        const fiddle_f64x4 px = (c & 4 ? dx - 1.0 : dx) + jitter[0];
        for (int i = 0; i < sizeY; ++i) {
            const double py = (c & 2 ? y + 0.25 * i - 1.0 : y + 0.25 * i) + jitter[1];
            xy[c][i] = px * px + py * py;
        }
        for (int i = 0; i < sizeZ; ++i) {
            const double pz = (c & 1 ? z + 0.25 * i - 1.0 : z + 0.25 * i) + jitter[2];
            zz[c][i] = pz * pz;
        }
    }
    const fiddle_i64x4 written = ((fiddle_i64x4){0, 1, 2, 3}) < (fiddle_i64x4)sizeX;
    fiddle_i64x4 missing = (fiddle_i64x4)0;
    for (int i = 0; i < sizeY; ++i) {
        for (int k = 0; k < sizeZ; ++k) {
            fiddle_f64x4 best = xy[0][i] + zz[0][k];
            fiddle_i64x4 shift = (fiddle_i64x4)0;
            for (int c = 1; c < 8; ++c) {
                const fiddle_f64x4 distance = xy[c][i] + zz[c][k];
                const fiddle_i64x4 closer = distance < best;
                best = closer ? distance : best;
                shift = closer ? (fiddle_i64x4)(8 * c) : shift;
            }
            const fiddle_i64x4 value = ((fiddle_i64x4)(int64_t)lut >> shift) & 0xFF;
            missing |= (value == 0xFF) & written;
            const fiddle_u8x4 bytes = __builtin_convertvector(value, fiddle_u8x4);
            if (sizeX == 4) {
                __builtin_memcpy(out + i * 256 + k * 16, &bytes, 4);
            } else {
                __builtin_memcpy(out + i * 256 + k * 16, &bytes, 2);
            }
        }
    }
    return __builtin_reduce_or(missing) != 0;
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
