#include <ext_math.h>
#include <FastNoiseLite.h>
#include <ore_columns.h>
#include <perlin_stack.h>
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

#if defined(__AVX512VBMI__)
TARGET_IMPL(c2me_natives_perlin_prepare_layer, void, (perlin_layer_t *restrict layer, const uint8_t *restrict perm,
            double ox, double oy, double oz, double xzScale, double yScale, float amplitude, double smear) {
    prepare_perlin_layer(layer, perm, ox, oy, oz, xzScale, yScale, amplitude, smear);
})

TARGET_IMPL(c2me_natives_perlin_sample_stack, bool, (const perlin_layer_t *restrict layers, int32_t count,
            float *restrict output, int32_t nx, int32_t nz, int32_t x, int32_t z) {
    return sample_perlin_stack(layers, count, output, nx, nz, x, z);
})
#endif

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

#if defined(__AVX512F__)
typedef float ridge_cell_t __attribute__((ext_vector_type(16)));
typedef struct { __m512 lower, slope; } ridge_span_t;

// Prepare sixteen slopes at once, before broadcasting each successive pair
// of cells. Every group reads seventeen knots; the last ends at knot 48.
static inline ridge_span_t ridge_span(const float *src) {
    const __m512 lower = _mm512_loadu_ps(src);
    return (ridge_span_t) { lower, (_mm512_loadu_ps(src + 1) - lower) * .125f };
}

static inline ridge_cell_t ridge_cell(ridge_span_t span, __m512i cell) {
    const ridge_cell_t offsets = {0, 1, 2, 3, 4, 5, 6, 7, 0, 1, 2, 3, 4, 5, 6, 7};
    return _mm512_permutexvar_ps(cell, span.lower) + _mm512_permutexvar_ps(cell, span.slope) * offsets;
}
#else
typedef float ridge_cell_t __attribute__((ext_vector_type(8)));
static inline ridge_cell_t ridge_cell(const float *src) {
    const float slope = (src[1] - src[0]) * .125f;
    return src[0] + slope * (ridge_cell_t)density_offsets;
}
#endif

static inline ridge_cell_t ridge_value(ridge_cell_t value, ridge_cell_t width, ridge_cell_t a, ridge_cell_t b,
                                       float lo, float hi, float flat, float factor) {
    const ridge_cell_t left = __builtin_elementwise_abs(a);
    const ridge_cell_t right = __builtin_elementwise_abs(b);
    const ridge_cell_t peak = left >= right ? left : right;
    return ((value >= lo) & (value < hi)) ? (ridge_cell_t)flat : width + peak * factor;
}

// Min keeps the terrain on a tie. The last add is +0 for the empty beardifier,
// otherwise -0, the additive identity even for a finite negative zero.
static inline ridge_cell_t terrain_min(ridge_cell_t density, ridge_cell_t ridge, float zero) {
    const ridge_cell_t c = density < -1.f ? (ridge_cell_t)-1.f : density > 1.f ? (ridge_cell_t)1.f : density;
    const ridge_cell_t left = c / 2.f - c * c * c / 24.f;
    return (ridge < left ? ridge : left) + zero;
}

static inline __attribute__((always_inline)) void ridge_column(
        float *out, const float *terrain, const float *gate, const float *width, const float *first,
        const float *second, float lo, float hi, float flat, float factor, float zero) {
#if defined(__AVX512F__)
    for (int y = 0; y < 48; y += 16) {
        const ridge_span_t g = ridge_span(gate + y), w = ridge_span(width + y);
        const ridge_span_t a = ridge_span(first + y), b = ridge_span(second + y);
        ridge_span_t d;
        if (terrain) d = ridge_span(terrain + y);
        __m512i cell = _mm512_setr_epi32(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1);
        for (int i = 0; i < 8; ++i) {
            ridge_cell_t result = ridge_value(ridge_cell(g, cell), ridge_cell(w, cell), ridge_cell(a, cell),
                                               ridge_cell(b, cell), lo, hi, flat, factor);
            if (terrain) result = terrain_min(ridge_cell(d, cell), result, zero);
            __builtin_memcpy(out, &result, sizeof(result));
            out += 16;
            cell = _mm512_add_epi32(cell, _mm512_set1_epi32(2));
        }
    }
#else
    for (int y = 0; y < 48; ++y) {
        ridge_cell_t result = ridge_value(ridge_cell(gate + y), ridge_cell(width + y), ridge_cell(first + y),
                                           ridge_cell(second + y), lo, hi, flat, factor);
        if (terrain) result = terrain_min(ridge_cell(terrain + y), result, zero);
        __builtin_memcpy(out, &result, sizeof(result));
        out += 8;
    }
#endif
}

// All grids are already sampled, finite and bounded. Expand and combine one
// column at a time so the only full-size volume written is the final result.
static inline __attribute__((always_inline)) void ridge_grid(
        const float *terrain, const float *p, const float *w, const float *a, const float *b,
        float *restrict out, float lo, float hi, float flat, float factor, float zero) {
    for (int x = 0; x < 16; ++x) {
        const float fx = (float)(x & 3) * .25f;
        for (int z = 0; z < 16; ++z) {
            const float fz = (float)(z & 3) * .25f;
            const int k = (x >> 2) * 245 + (z >> 2) * 49;
            float gate[49];
            float width[49];
            float first[49];
            float second[49];
            float density[49];
            if (terrain) ridge_knots(terrain + k, density, fx, fz);
            ridge_knots(p + k, gate, fx, fz);
            ridge_knots(w + k, width, fx, fz);
            ridge_knots(a + k, first, fx, fz);
            ridge_knots(b + k, second, fx, fz);
            ridge_column(out, terrain ? density : NULL, gate, width, first, second, lo, hi, flat, factor, zero);
            out += 384;
        }
    }
}

TARGET_IMPL(c2me_natives_ridge_5x49x5, void, (const float *p, const float *w, const float *a, const float *b,
           float *restrict out, float lo, float hi, float flat, float factor) {
    ridge_grid(NULL, p, w, a, b, out, lo, hi, flat, factor, -0.f);
})

// The gate's eight rounded samples are monotone in the integer offset, so
// checking the two emitted endpoints is exact. Check every column before
// touching the output: the caller may still have to evaluate the other branch.
static inline bool flat_gate(const float *gate, float lo, float hi) {
    for (int x = 0; x < 16; x++) {
        for (int z = 0; z < 16; z++) {
            float knots[49];
            ridge_knots(gate + (x >> 2) * 245 + (z >> 2) * 49, knots, (x & 3) * .25f, (z & 3) * .25f);
            unsigned inside = 1;
            for (int y = 0; y < 48; y++) {
                const float first = knots[y];
                const float last = first + ((knots[y + 1] - first) * .125f) * 7.f;
                inside &= (first >= lo) & (first < hi) & (last >= lo) & (last < hi);
            }
            if (!inside) return false;
        }
    }
    return true;
}

static inline void flat_column(float *out, const float *density, float flat, float zero) {
#if defined(__AVX512F__)
    for (int y = 0; y < 48; y += 16) {
        const ridge_span_t span = ridge_span(density + y);
        __m512i cell = _mm512_setr_epi32(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1);
        for (int i = 0; i < 8; i++) {
            const ridge_cell_t result = terrain_min(ridge_cell(span, cell), (ridge_cell_t)flat, zero);
            __builtin_memcpy(out, &result, sizeof(result));
            out += 16;
            cell = _mm512_add_epi32(cell, _mm512_set1_epi32(2));
        }
    }
#else
    for (int y = 0; y < 48; y++) {
        const ridge_cell_t result = terrain_min(ridge_cell(density + y), (ridge_cell_t)flat, zero);
        __builtin_memcpy(out, &result, sizeof(result));
        out += 8;
    }
#endif
}

TARGET_IMPL(c2me_natives_flat_minimum, bool, (const float *terrain, const float *gate, float *restrict out,
            float lo, float hi, float flat, float zero) {
    if (!flat_gate(gate, lo, hi)) return false;
    for (int x = 0; x < 16; x++) {
        for (int z = 0; z < 16; z++) {
            float density[49];
            ridge_knots(terrain + (x >> 2) * 245 + (z >> 2) * 49, density, (x & 3) * .25f, (z & 3) * .25f);
            flat_column(out, density, flat, zero);
            out += 384;
        }
    }
    return true;
})

TARGET_IMPL(c2me_natives_final_density, void, (const float *terrain, const float *p, const float *w,
           const float *a, const float *b, float *restrict out, float lo, float hi, float flat, float factor, float zero) {
    ridge_grid(terrain, p, w, a, b, out, lo, hi, flat, factor, zero);
})
#endif

TARGET_IMPL(c2me_natives_aquifer_column, void, (const uint16_t *restrict positions, uint32_t *restrict out,
                uint32_t base, uint32_t width, uint32_t stride, int32_t bx, int32_t bz) {
    math_aquifer_column(positions, out, base, width, stride, bx, bz);
})

// Narrower targets keep the Java column loop.
#if defined(__clang__) && defined(__AVX2__)
#include <aquifer_scan.h>

TARGET_IMPL(c2me_natives_aquifer_air_suffix, int32_t, (const float *densities, int32_t offset, int32_t count) {
    return aquifer_air_suffix(densities + offset, count);
})

TARGET_IMPL(c2me_natives_aquifer_openings, void, (const float *densities, int32_t offset, int32_t count, uint64_t *masks) {
    aquifer_openings(densities + offset, masks, count);
})

typedef double fiddle_f64x4 __attribute__((ext_vector_type(4)));
typedef int64_t fiddle_i64x4 __attribute__((ext_vector_type(4)));
typedef uint8_t fiddle_u8x4 __attribute__((ext_vector_type(4)));

// Nearest of the eight jittered corners for every block of a box inside one noise cell, with
// GenerationBiomeView.getBiome's operation order and first-corner tie break. Jitters start at the
// cell's first corner. Writes the lut byte of the winner into a 16x16x16 section in y, z, x order
// and returns nonzero if a winning biome has not yet joined the palette.
static inline int fiddle_cell(const double *restrict jitters, uint8_t *restrict out, uint64_t lut,
                              double x, double y, double z, int sizeX, int sizeY, int sizeZ) {
    const fiddle_f64x4 dx = x + ((fiddle_f64x4){0.0, 0.25, 0.5, 0.75});
    fiddle_f64x4 xy[8][4];
    double zz[8][4];
    for (int c = 0; c < 8; ++c) {
        const double *const jitter = jitters + 3 * (((c >> 2) * 6 + (c & 1)) * 6 + ((c >> 1) & 1));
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
            missing |= (value >= 128) & written;
            const fiddle_u8x4 bytes = __builtin_convertvector(value, fiddle_u8x4);
            if (sizeX == 4) {
                __builtin_memcpy(out + i * 256 + k * 16, &bytes, 4);
            } else {
                __builtin_memcpy(out + i * 256 + k * 16, &bytes, 2);
            }
        }
    }
    return __builtin_reduce_or(missing) != 0;
}

static inline uint64_t fiddle_mix(uint64_t s, uint64_t v) {
    return s * (s * 6364136223846793005ULL + 1442695040888963407ULL) + v;
}

// Unsigned arithmetic gives SeedMixer's long wraparound. Coordinates are sign-extended after int addition.
static inline void fiddle_jitter(double *out, uint64_t seed, int32_t x, int32_t y, int32_t z) {
    uint64_t s = fiddle_mix(fiddle_mix(fiddle_mix(seed, x), y), z);
    s = fiddle_mix(fiddle_mix(fiddle_mix(s, x), y), z);
    out[0] = math_biome_access_collapse(s);
    s = fiddle_mix(s, seed);
    out[1] = math_biome_access_collapse(s);
    out[2] = math_biome_access_collapse(fiddle_mix(s, seed));
}

// Single call per varied section. A high bit marks an unassigned noise id. Only when a new biome
// actually wins do we revisit its cell in vanilla's x,z,y order to assign the next palette index.
TARGET_IMPL(c2me_natives_biome_fiddle_section, int32_t, (const uint8_t *restrict cells, int32_t height,
            int32_t first, uint64_t seed, uint32_t bx, uint32_t by, uint32_t bz, double *restrict jitters,
            uint8_t *restrict section, int32_t *restrict palette) {
    uint8_t seen[216] = {0};
    uint8_t ids[64];
    for (int i = 0; i < 64; ++i) ids[i] = 128 + i;
    cells += first;
    int count = 1;
    if (cells[7 * height + 1] >= 64) return 0;
    palette[0] = cells[7 * height + 1];
    ids[palette[0]] = 0;
    for (int qx = 0; qx < 5; ++qx) {
        const int x = qx ? 4 * qx - 2 : 0;
        const int sx = qx == 0 || qx == 4 ? 2 : 4;
        for (int qz = 0; qz < 5; ++qz) {
            const int z = qz ? 4 * qz - 2 : 0;
            const int sz = qz == 0 || qz == 4 ? 2 : 4;
            for (int qy = 0; qy < 5; ++qy) {
                const int y = qy ? 4 * qy - 2 : 0;
                const int sy = qy == 0 || qy == 4 ? 2 : 4;
                uint8_t *const out = section + (y << 8) + (z << 4) + x;
                const int col = qx * 6 + qz;
                const uint8_t *const p = cells + col * height + qy;
                const int id = p[0];
                if (id == p[1] && id == p[height] && id == p[height + 1] && id == p[6 * height]
                        && id == p[6 * height + 1] && id == p[7 * height] && id == p[7 * height + 1]) {
                    if (id >= 64) return 0;
                    if (ids[id] >= 128) {
                        ids[id] = count;
                        palette[count++] = id;
                    }
                    const uint32_t row = (uint32_t)ids[id] * 0x01010101U;
                    for (int j = 0; j < sy; ++j) {
                        for (int k = 0; k < sz; ++k) {
                            uint8_t *dest = out + j * 256 + k * 16;
                            if (sx == 4) __builtin_memcpy(dest, &row, 4);
                            else __builtin_memcpy(dest, &row, 2);
                        }
                    }
                    continue;
                }
                const int base = col * 6 + qy;
                uint64_t lut = 0;
                for (int c = 0; c < 8; ++c) {
                    const int cx = c >> 2;
                    const int cy = (c >> 1) & 1;
                    const int cz = c & 1;
                    const int dc = cx * 6 + cz;
                    const int index = base + dc * 6 + cy;
                    if (!seen[index]) {
                        seen[index] = 1;
                        fiddle_jitter(jitters + 3 * index, seed, bx + qx + cx, by + qy + cy, bz + qz + cz);
                    }
                    const int local = p[dc * height + cy];
                    if (local >= 64) return 0;
                    lut |= (uint64_t)ids[local] << (8 * c);
                }
                if (!fiddle_cell(jitters + 3 * base, out, lut, qx ? 0 : .5, qy ? 0 : .5, qz ? 0 : .5, sx, sy, sz))
                    continue;
                for (int i = 0; i < sx; ++i) {
                    for (int k = 0; k < sz; ++k) {
                        for (int j = 0; j < sy; ++j) {
                            uint8_t *dest = out + j * 256 + k * 16 + i;
                            if (*dest < 128) continue;
                            const int local = *dest - 128;
                            if (ids[local] >= 128) {
                                ids[local] = count;
                                palette[count++] = local;
                            }
                            *dest = ids[local];
                        }
                    }
                }
            }
        }
    }
    return count;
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
