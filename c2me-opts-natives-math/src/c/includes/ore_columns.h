#pragma once

#include <stdint.h>

static inline int32_t ore_max(int32_t a, int32_t b) { return a > b ? a : b; }
static inline int32_t ore_min(int32_t a, int32_t b) { return a < b ? a : b; }
static inline int32_t ore_floor(double value) {
    int32_t i = (int32_t)value;
    return i - (value < (double)i);
}
static inline int32_t ore_ceil(double value) {
    int32_t i = (int32_t)value;
    return i + (value > (double)i);
}

#if defined(__AVX__)
#define ORE_LANES 4
static const double __attribute__((vector_size(32))) ore_z_offsets = {0., 1., 2., 3.};
#else
#define ORE_LANES 2
static const double __attribute__((vector_size(16))) ore_z_offsets = {0., 1.};
#endif

typedef double OreDouble __attribute__((vector_size(ORE_LANES * sizeof(double))));
typedef int64_t OreMask __attribute__((vector_size(ORE_LANES * sizeof(int64_t))));
typedef int32_t OreInt __attribute__((vector_size(ORE_LANES * sizeof(int32_t))));

static inline int64_t ore_columns(const double *restrict spheres, int32_t *restrict low, int32_t *restrict high,
                                  int32_t size, int32_t lowest, int32_t highest, int32_t x, int32_t z, int32_t width) {
    // The caller provides three padding elements. Tail lanes leave adjacent columns unmodified.
    const int32_t cells = width * width + 3;
    for (int32_t i = 0; i < cells; ++i) {
        low[i] = INT32_MAX;
        high[i] = INT32_MIN;
    }
    int32_t min_y = INT32_MAX, max_y = INT32_MIN;
    const int32_t grid_max_x = x + width - 1, grid_max_z = z + width - 1;
    for (int32_t i = 0; i < size; ++i) {
        const double r = spheres[4*i + 3];
        if (r < 0.) continue;
        const double xx = spheres[4*i], yy = spheres[4*i + 1], zz = spheres[4*i + 2];
        const double center_y = yy - 0.5;
        int32_t x_min, z_min, x_max, z_max;
        if (r <= 1.) {
            // Only the two centres bracketing the coordinate can be strictly less than one away.
            const int32_t ix = ore_floor(xx), iz = ore_floor(zz);
            const int32_t x0 = ix - (xx < ix + 0.5), z0 = iz - (zz < iz + 0.5);
            x_min = ore_max(x0, x);
            z_min = ore_max(z0, z);
            x_max = ore_min(x0 + 1, grid_max_x);
            z_max = ore_min(z0 + 1, grid_max_z);
        } else {
            x_min = ore_max(ore_floor(xx - r), x);
            z_min = ore_max(ore_floor(zz - r), z);
            x_max = ore_max(x_min, ore_min(ore_floor(xx + r), grid_max_x));
            z_max = ore_max(z_min, ore_min(ore_floor(zz + r), grid_max_z));
            if (x_min < grid_max_x && x_min + 0.5 < xx - r) ++x_min;
            if (z_min < grid_max_z && z_min + 0.5 < zz - r) ++z_min;
            if (x_max > x_min && x_max + 0.5 > xx + r) --x_max;
            if (z_max > z_min && z_max + 0.5 > zz + r) --z_max;
        }
        min_y = ore_min(min_y, ore_max(ore_floor(yy - r) - 1, lowest));
        max_y = ore_max(max_y, ore_min(ore_ceil(yy + r) + 1, highest));
        // Reuse the squared Z offsets and tail mask across X. Each cell still receives
        // the same spheres in order and uses the same two rounded subtractions.
        for (int32_t cz = z_min; cz <= z_max; cz += ORE_LANES) {
            const OreDouble centers = (cz + 0.5) + ore_z_offsets;
            const OreDouble dz = centers - zz;
            const OreDouble dz2 = dz*dz;
            const OreInt in_z = __builtin_convertvector(centers < z_max + 1., OreInt);
            for (int32_t cx = x_min; cx <= x_max; ++cx) {
                const double dx = cx + 0.5 - xx;
                const OreDouble remaining = (r*r - dx*dx) - dz2;
                const OreMask positive = (OreMask)(remaining > 0.);
                const OreDouble span = __builtin_elementwise_sqrt((OreDouble)(positive & (OreMask)remaining));
                const OreDouble ly = center_y - span, hy = center_y + span;
#if defined(__SSE4_1__)
                const OreInt floor_low = __builtin_convertvector(__builtin_elementwise_floor(ly), OreInt);
                const OreInt ceil_high = __builtin_convertvector(__builtin_elementwise_ceil(hy), OreInt);
#else
                const OreInt trunc_low = __builtin_convertvector(ly, OreInt);
                const OreInt trunc_high = __builtin_convertvector(hy, OreInt);
                const OreInt floor_low = trunc_low + __builtin_convertvector(ly < __builtin_convertvector(trunc_low, OreDouble), OreInt);
                const OreInt ceil_high = trunc_high - __builtin_convertvector(hy > __builtin_convertvector(trunc_high, OreDouble), OreInt);
#endif
                const OreInt new_low = __builtin_elementwise_max(floor_low + 1, (OreInt){0} + lowest);
                const OreInt new_high = __builtin_elementwise_min(ceil_high - 1, (OreInt){0} + highest);
                // Non-positive remainders have a zero span, hence an empty open interval.
                const OreInt valid = in_z & (new_low <= new_high);
                OreInt old_low, old_high;
                const int32_t index = (cx - x) * width + (cz - z);
                __builtin_memcpy(&old_low, low + index, sizeof(old_low));
                __builtin_memcpy(&old_high, high + index, sizeof(old_high));
                const OreInt merged_low = old_low ^ (valid & (__builtin_elementwise_min(new_low, old_low) ^ old_low));
                const OreInt merged_high = old_high ^ (valid & (__builtin_elementwise_max(new_high, old_high) ^ old_high));
                __builtin_memcpy(low + index, &merged_low, sizeof(merged_low));
                __builtin_memcpy(high + index, &merged_high, sizeof(merged_high));
            }
        }
    }
    return (int64_t)(((uint64_t)(uint32_t)min_y << 32) | (uint32_t)max_y);
}
