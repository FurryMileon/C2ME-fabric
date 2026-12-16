package gen.sculkutil;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import org.slf4j.LoggerFactory;

public final class RoomCases {
    private RoomCases() {}

    public static void run(ServerLevel level) throws Exception {
        int minY = level.getMinY();
        var middle = new BlockPos(2408, minY + 39, 2808);
        var edge = new BlockPos(-2480, minY + 32, -2817); // Cross both chunk axes and a vertical section boundary.
        var bottom = middle.atY(minY + 1);
        var cases = new Case[] {
                new Case("zero-doors", 0, middle, Doors.NONE, Breach.NONE, false),
                new Case("one-side-door", 1, middle, Doors.SIDE, Breach.NONE, true),
                new Case("one-corner-door", 4096, edge, Doors.CORNER, Breach.NONE, true),
                new Case("five-doors", 4097, edge, Doors.FIVE, Breach.NONE, true),
                new Case("six-doors", 4097, edge, Doors.SIX, Breach.NONE, false),
                new Case("floor-first", 1, middle, Doors.SIDE, Breach.FLOOR_FIRST, false),
                new Case("floor-last", 4096, edge, Doors.CORNER, Breach.FLOOR_LAST, false),
                new Case("ceiling-first", 1, middle, Doors.SIDE, Breach.CEILING_FIRST, false),
                new Case("ceiling-last", 4096, edge, Doors.CORNER, Breach.CEILING_LAST, false),
                new Case("floor-at-build-min", 99, bottom, Doors.SIDE, Breach.NONE, true),
                new Case("floor-below-build-min", 99, bottom.below(), Doors.SIDE, Breach.NONE, false),
        };
        var factory = new SculkFixture.Factory(level);
        var generator = level.getChunkSource().getGenerator();
        var feature = new MonsterRoomFeature();
        var hash = new SculkProbe.Fingerprint();
        int accepted = 0;
        int chests = 0;
        for (var c : cases) {
            var origin = c.origin();
            // Preview the bounds on a separate RNG, so placement still consumes both size draws.
            var sizes = RandomSource.create(c.seed());
            int x = 3 + sizes.nextInt(2);
            int z = 3 + sizes.nextInt(2);
            var fixture = factory.at(origin.getX() >> 4, origin.getZ() >> 4);
            int low = Math.max(minY, origin.getY() - 2);
            int high = origin.getY() + 4;
            seed(fixture, c, x, z, low, high);
            String before = c.accepts() ? null : blocks(fixture, low, high);
            var region = fixture.region();
            var random = RandomSource.create(c.seed());
            // The original entry point is used for both runs; no direct calls to the optimization.
            boolean placed = feature.place(region, generator, random, origin);
            if (placed != c.accepts()) throw failure(c, "place returned " + placed);
            long nextRandom = random.nextLong();
            String after = blocks(fixture, low, high);
            var post = fixture.postProcessing();
            if (!placed && (!after.equals(before) || nextRandom != sizes.nextLong() || !post.isEmpty())) {
                throw failure(c, "rejected room changed blocks, RNG after sizing, or post-processing");
            }
            hash.add(c.name());
            hash.add(c.seed());
            hash.add(origin.asLong());
            hash.add(placed ? 1 : 0);
            hash.add(nextRandom);
            hash.add(after);
            hash.add(post.size());
            for (var pos : post) hash.add(pos.asLong());
            chests += entities(fixture, region, c, x, z, placed, hash);
            if (placed) accepted++;
        }
        if (accepted == 0 || accepted == cases.length || chests == 0) {
            throw new AssertionError("Room probe did not exercise rejection, placement, and chest generation");
        }
        LoggerFactory.getLogger(RoomCases.class).info("EDGE_ROOMS cases={} accepted={} rejected={} chests={} sha256={}",
                cases.length, accepted, cases.length - accepted, chests, hash.hex());
    }

    private static void seed(SculkFixture fixture, Case c, int x, int z, int low, int high) {
        var origin = c.origin();
        var cursor = new BlockPos.MutableBlockPos();
        var stone = Blocks.STONE.defaultBlockState();
        for (int dx = -x; dx <= x; dx++) {
            for (int y = low; y <= high; y++) {
                for (int dz = -z; dz <= z; dz++) {
                    fixture.set(cursor.set(origin.getX() + dx, y, origin.getZ() + dz), stone);
                }
            }
        }
        switch (c.doors()) {
            case NONE -> {
                // Lower-only, upper-only, and liquid below air are not two-air openings.
                fixture.set(origin.offset(0, 0, -z), Blocks.AIR.defaultBlockState());
                fixture.set(origin.offset(0, 1, z), Blocks.CAVE_AIR.defaultBlockState());
                fixture.set(origin.offset(-x, 0, 0), Blocks.WATER.defaultBlockState());
                fixture.set(origin.offset(-x, 1, 0), Blocks.AIR.defaultBlockState());
            }
            case SIDE -> door(fixture, origin, -x, 0);
            case CORNER -> door(fixture, origin, -x, -z);
            case FIVE, SIX -> {
                door(fixture, origin, -x, -z);
                door(fixture, origin, -x, -1);
                door(fixture, origin, x, 1);
                door(fixture, origin, 0, -z);
                door(fixture, origin, 0, z);
                if (c.doors() == Doors.SIX) door(fixture, origin, x, z);
            }
        }
        var air = Blocks.AIR.defaultBlockState();
        switch (c.breach()) {
            case NONE -> {}
            case FLOOR_FIRST -> fixture.set(origin.offset(-x, -1, -z), air);
            case FLOOR_LAST -> fixture.set(origin.offset(x, -1, z), air);
            case CEILING_FIRST -> fixture.set(origin.offset(-x, 4, -z), air);
            case CEILING_LAST -> fixture.set(origin.offset(x, 4, z), air);
        }
    }

    private static void door(SculkFixture fixture, BlockPos origin, int dx, int dz) {
        fixture.set(origin.offset(dx, 0, dz), Blocks.CAVE_AIR.defaultBlockState());
        fixture.set(origin.offset(dx, 1, dz), Blocks.AIR.defaultBlockState());
    }

    private static String blocks(SculkFixture fixture, int low, int high) {
        var hash = new SculkProbe.Fingerprint();
        fixture.snapshot(hash, low, high); // Actual palette contents throughout the detached neighborhood.
        return hash.hex();
    }

    private static int entities(SculkFixture fixture, WorldGenRegion region, Case c, int x, int z,
                                boolean placed, SculkProbe.Fingerprint hash) {
        int chests = 0;
        int spawners = 0;
        var origin = c.origin();
        var registries = region.registryAccess();
        for (int cx = (origin.getX() - x) >> 4; cx <= (origin.getX() + x) >> 4; cx++) {
            for (int cz = (origin.getZ() - z) >> 4; cz <= (origin.getZ() + z) >> 4; cz++) {
                var chunk = region.getChunk(cx, cz);
                var positions = chunk.getBlockEntitiesPos().stream().sorted().toList();
                hash.add(positions.size());
                for (var pos : positions) {
                    var tag = chunk.getBlockEntityNbtForSaving(pos, registries);
                    if (tag == null) throw failure(c, "missing saved block entity at " + pos);
                    var state = fixture.storedState(pos);
                    if (state.is(Blocks.CHEST)) {
                        if (!tag.getStringOr("LootTable", "").equals(BuiltInLootTables.SIMPLE_DUNGEON.identifier().toString())) {
                            throw failure(c, "chest missing dungeon loot table at " + pos);
                        }
                        chests++;
                    } else if (state.is(Blocks.SPAWNER) && pos.equals(origin)) {
                        String mob = tag.getCompoundOrEmpty("SpawnData").getCompoundOrEmpty("entity").getStringOr("id", "");
                        if (!mob.equals("minecraft:skeleton") && !mob.equals("minecraft:spider") && !mob.equals("minecraft:zombie")) {
                            throw failure(c, "spawner missing a dungeon mob: " + tag);
                        }
                        spawners++;
                    } else {
                        throw failure(c, "unexpected block entity at " + pos);
                    }
                    hash.add(pos.asLong());
                    hash.add(tag.toString()); // Sorted SNBT includes chest loot seeds and spawner settings.
                }
            }
        }
        if (spawners != (placed ? 1 : 0) || (!placed && chests != 0)) {
            throw failure(c, "unexpected chest/spawner counts: " + chests + "/" + spawners);
        }
        return chests;
    }

    private static AssertionError failure(Case c, String reason) {
        return new AssertionError(c.name() + " (seed " + c.seed() + "): " + reason);
    }

    private enum Doors { NONE, SIDE, CORNER, FIVE, SIX }
    private enum Breach { NONE, FLOOR_FIRST, FLOOR_LAST, CEILING_FIRST, CEILING_LAST }
    private record Case(String name, long seed, BlockPos origin, Doors doors, Breach breach, boolean accepts) {}
}
