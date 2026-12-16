package gen.sculkutil;

import java.util.Arrays;
import java.util.SplittableRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HeightProbe {
    private static final Logger LOGGER = LoggerFactory.getLogger(HeightProbe.class);
    private static final Types FLOOR = Types.OCEAN_FLOOR_WG;
    private static final Types SURFACE = Types.WORLD_SURFACE;
    private static final Types[] TYPES = {FLOOR, SURFACE};
    private static final int MIN = -32, MAX = 15, SIDE = 48;
    private static final int SHALLOW = 3, INITIAL = 37, WATER = 71, RAISED = 95;
    private static final int RAW_LOW = 11, RAW_HIGH = 83, RAW_MARKER = 131;
    private static final Rect[] RECTS = {
            new Rect(MIN, MIN, MAX, MAX), new Rect(-16, -16, -1, -1), new Rect(-15, -15, -2, -2),
            new Rect(-17, -17, -16, -16), new Rect(-1, -1, 0, 0),
            new Rect(-4, -1, 3, -1), new Rect(-1, -4, -1, 3),
            new Rect(-16, -16, -1, -16), new Rect(-16, -16, -16, -1),
            new Rect(-9, -8, -9, -8), new Rect(MIN, MAX, MIN, MAX), new Rect(-16, -16, -16, -16),
            new Rect(-2, -1, -2, -1), new Rect(-1, -1, -1, -1),
            new Rect(0, -2, -1, -1), new Rect(-1, -2, -2, -1),
            new Rect(-2, 0, -1, -1), new Rect(-2, -1, -1, -2)
    };

    private final SculkFixture fixture;
    private final WorldGenRegion region;
    private final int minY;
    private final int height;
    private final int[] floor = new int[SIDE * SIDE];
    private final int[] surface = new int[SIDE * SIDE];
    private final SculkProbe.Fingerprint actual = new SculkProbe.Fingerprint();
    private final SculkProbe.Fingerprint expected = new SculkProbe.Fingerprint();
    private int cases, hits, mismatches, columnMismatches;
    private String firstMismatch;

    private HeightProbe(SculkFixture fixture) {
        this.fixture = fixture;
        this.region = fixture.region();
        this.minY = region.getMinY();
        this.height = region.getHeight();
        Arrays.fill(floor, minY);
        Arrays.fill(surface, minY);
    }

    public static void run(ServerLevel level) throws ReflectiveOperationException {
        var probe = new HeightProbe(new SculkFixture.Factory(level).at(-1, -1));
        probe.stone(-1, -1, SHALLOW);
        probe.stone(-1, -1, INITIAL);
        probe.stone(-16, -16, 1);
        probe.stone(-17, -17, 7);
        probe.stone(0, 0, 19);
        probe.stone(MIN, MAX, probe.height);
        probe.fixture.set(probe.pos(-2, -1, WATER), Blocks.WATER.defaultBlockState());
        probe.surface[index(-2, -1)] = probe.minY + WATER;
        probe.phase("seeded");

        var chunk = probe.region.getChunk(-1, -1);
        var floorMap = chunk.getHeightmap(FLOOR);
        var top = probe.pos(-1, -1, INITIAL);
        var air = Blocks.AIR.defaultBlockState();
        probe.fixture.set(top, air);
        probe.surface[index(-1, -1)] = probe.minY + SHALLOW;
        // At TERRAIN, a ProtoChunk write maintains the final maps but not the WG maps.
        probe.phase("block-lowered");
        floorMap.update(15, top.getY(), 15, air);
        probe.floor[index(-1, -1)] = probe.minY + SHALLOW;
        probe.phase("wg-lowered");

        probe.stone(-1, -1, RAISED);
        floorMap.update(15, probe.pos(-1, -1, RAISED).getY(), 15, Blocks.STONE.defaultBlockState());
        probe.phase("wg-raised");

        chunk.setHeightmap(FLOOR, probe.rawFloor(15));
        probe.phase("raw-set");
        long[] live = chunk.getHeightmap(FLOOR).getRawData();
        probe.phase("raw-exposed");
        long[] replacement = probe.rawFloor(0);
        System.arraycopy(replacement, 0, live, 0, replacement.length);
        probe.phase("raw-mutated");
        probe.report();
    }

    private BlockPos pos(int x, int z, int firstAvailableOffset) {
        return new BlockPos(x, minY + firstAvailableOffset - 1, z);
    }

    private void stone(int x, int z, int firstAvailableOffset) {
        fixture.set(pos(x, z, firstAvailableOffset), Blocks.STONE.defaultBlockState());
        floor[index(x, z)] = surface[index(x, z)] = minY + firstAvailableOffset;
    }

    private long[] rawFloor(int markerCorner) {
        int bits = Mth.ceillog2(height + 1);
        var storage = new SimpleBitStorage(bits, 256);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int value = (3 * x + 5 * z) % 11 < 3 ? RAW_HIGH : RAW_LOW;
                if (x == markerCorner && z == markerCorner) value = RAW_MARKER;
                // The raw encoding can represent a value above the build ceiling.
                if (x == 7 && z == 8) value = Math.min(height + 1, (1 << bits) - 1);
                storage.set(x + 16 * z, value);
                floor[index(x - 16, z - 16)] = minY + value;
            }
        }
        return storage.getRaw();
    }

    private void phase(String phase) {
        actual.add(phase);
        expected.add(phase);
        int[] offsets = {-1, 0, 1, SHALLOW - 1, SHALLOW, 7, 19, INITIAL - 1, INITIAL, INITIAL + 1,
                WATER - 1, WATER, RAISED - 1, RAISED, RAW_LOW, RAW_HIGH, RAW_MARKER, height - 1, height, height + 1};
        for (var rect : RECTS) {
            for (var type : TYPES) {
                for (int offset : offsets) compare(phase, type, rect, minY + offset, minY + offset);
                compare(phase, type, rect, minY + RAW_LOW + 1, minY + RAW_HIGH - 1);
                compare(phase, type, rect, Integer.MIN_VALUE, minY - 1);
                compare(phase, type, rect, minY + WATER, Integer.MAX_VALUE);
                compare(phase, type, rect, Integer.MIN_VALUE, Integer.MAX_VALUE);
                compare(phase, type, rect, minY + RAISED, minY + SHALLOW);
                compare(phase, type, rect, Integer.MAX_VALUE, Integer.MIN_VALUE);
            }
        }
        var random = new SplittableRandom(0x484549474854L);
        for (int i = 0; i < 64; i++) {
            int x = random.nextInt(MIN, MAX + 1);
            int z = random.nextInt(MIN, MAX + 1);
            var rect = new Rect(x, z, Math.min(MAX, x + random.nextInt(21)), Math.min(MAX, z + random.nextInt(21)));
            int low = minY + random.nextInt(-2, height + 3);
            int high = low + random.nextInt(12);
            for (var type : TYPES) compare(phase, type, rect, low, high);
        }
        compareColumns(phase);
    }

    private void compare(String phase, Types type, Rect rect, int low, int high) {
        boolean want = matches(type == FLOOR ? floor : surface, rect, low, high);
        boolean got = region.anyHeightMatches(type, rect.minX, rect.minZ, rect.maxX, rect.maxZ, low, high);
        expected.add(want ? 1 : 0);
        actual.add(got ? 1 : 0);
        cases++;
        if (got) hits++;
        if (want != got) {
            mismatches++;
            if (firstMismatch == null) {
                firstMismatch = phase + " " + type + " " + rect + " y=" + low + ".." + high
                        + " expected=" + want + " actual=" + got;
            }
        }
    }

    // Flat oracle over the independently scripted first-free heights, without the chunk partition.
    private static boolean matches(int[] columns, Rect rect, int low, int high) {
        for (int z = rect.minZ; z <= rect.maxZ; z++) {
            for (int x = rect.minX; x <= rect.maxX; x++) {
                int y = columns[index(x, z)];
                if (y >= low && y <= high) return true;
            }
        }
        return false;
    }

    // Check that the scalar vanilla heightmap API agrees with the script, after the region queries.
    private void compareColumns(String phase) {
        for (int cz = -2; cz <= 0; cz++) {
            for (int cx = -2; cx <= 0; cx++) {
                var chunk = region.getChunk(cx, cz);
                for (var type : TYPES) {
                    var map = chunk.getHeightmap(type);
                    int[] columns = type == FLOOR ? floor : surface;
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            int wx = (cx << 4) + x, wz = (cz << 4) + z;
                            int want = columns[index(wx, wz)], got = map.getFirstAvailable(x, z);
                            if (want == got) continue;
                            columnMismatches++;
                            if (firstMismatch == null) {
                                firstMismatch = phase + " " + type + " column=" + wx + "," + wz
                                        + " expected=" + want + " actual=" + got;
                            }
                        }
                    }
                }
            }
        }
    }

    private void report() {
        LOGGER.info("HEIGHT_PROOF cases={} hits={} actual={} expected={} mismatches={} columnMismatches={} first={}",
                cases, hits, actual.hex(), expected.hex(), mismatches, columnMismatches,
                firstMismatch == null ? "none" : firstMismatch);
        if (firstMismatch != null) throw new AssertionError(firstMismatch);
    }

    private static int index(int x, int z) {
        return (z - MIN) * SIDE + x - MIN;
    }

    private record Rect(int minX, int minZ, int maxX, int maxZ) {}
}
