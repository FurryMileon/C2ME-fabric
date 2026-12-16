package gen.sculkutil;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.CaveFeatures;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SculkSpreader;
import net.minecraft.world.level.block.SculkSpreader.ChargeCursor;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.SculkPatchFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SculkProbe {
    private static final Logger LOGGER = LoggerFactory.getLogger(SculkProbe.class);
    private static final long SEED = 0xD4EE5C01165C0126L;

    private SculkProbe() {}

    public static void run(ServerLevel level) throws ReflectiveOperationException {
        var factory = new SculkFixture.Factory(level);
        var deepDark = level.registryAccess().lookupOrThrow(Registries.FEATURE)
                .getOrThrow(CaveFeatures.SCULK_PATCH_DEEP_DARK).value();
        var twoPhasePatch = new SculkPatchFeature(8, 64, 40, 2, 1);
        cursorTrace(factory);
        patch(factory.at(-193, 271), "configured-deep-dark", deepDark, level, false, false);
        patch(factory.at(201, -281), "water-growth-rounds", twoPhasePatch, level, true, false);
        patch(factory.at(-194, 273), "flowing-water-reject", twoPhasePatch, level, true, true);
        diagonal(factory.at(-195, -284), "bottom-open-diagonal", level.getMinY(), false);
        diagonal(factory.at(-196, -286), "top-blocked-diagonal", level.getMaxY(), true);
        preference(factory.at(-197, 271));
        uniformSupport(factory.at(-198, 274));
        observedCursor(factory.at(-199, 281));
        spreadAllTrace(factory);
        layeredPatch(factory.at(-230, -280), level);
        overwriteOrigin(factory.at(-231, -281), false);
        overwriteOrigin(factory.at(-232, -282), true);
        movementAcrossSections(factory.at(-233, -283), Direction.DOWN, Direction.WEST);
        movementAcrossSections(factory.at(-234, -284), Direction.UP, Direction.SOUTH);
        liveSections(factory.at(-235, -285));
        LOGGER.info("SCULK_PROBE_DONE cases=24 worldSeed={}", level.getSeed());
        if ("1".equals(System.getenv("SCULK_LAYOUT"))) {
            try {
                var hooks = Class.forName("com.ishland.c2me.opts.worldgen.vanilla.common.sculk.WorldgenHooks");
                LOGGER.info("SCULK_LAYOUT reads={} events={}", hooks.getField("PLAIN_READS").get(null),
                        hooks.getField("PLAIN_EVENTS").get(null));
            } catch (ClassNotFoundException baseline) { LOGGER.info("SCULK_LAYOUT absent"); }
            for (var type : new Class<?>[]{WorldGenRegion.class, net.minecraft.world.level.chunk.LevelChunkSection.class,
                    net.minecraft.world.level.levelgen.placement.FeaturePlacer.class}) {
                for (var field : type.getDeclaredFields()) {
                    if (field.getName().endsWith("$plainLookup") || field.getName().endsWith("$inlineCenter")
                            || field.getName().endsWith("$empty")) {
                        field.setAccessible(true);
                        LOGGER.info("LAYOUT_FIELD {} {}", field.getName(), field.get(null));
                    }
                }
                for (var method : type.getDeclaredMethods()) {
                    var merged = method.getDeclaredAnnotation(org.spongepowered.asm.mixin.transformer.meta.MixinMerged.class);
                    if (merged != null && merged.mixin().endsWith("MixinFeatureChain")) {
                        LOGGER.info("PLACER_HOOK {}", method.getName());
                    }
                }
            }
            for (var type : new Class<?>[]{WorldGenRegion.class, net.minecraft.world.level.WorldGenLevel.class,
                    net.minecraft.world.level.LevelAccessor.class, SculkSpreader.class, ChargeCursor.class,
                    MultifaceBlock.class, net.minecraft.world.level.block.MultifaceSpreader.DefaultSpreaderConfig.class,
                    net.minecraft.world.level.chunk.ChunkAccess.class, net.minecraft.world.level.chunk.ProtoChunk.class,
                    net.minecraft.world.level.chunk.LevelChunkSection.class, net.minecraft.world.level.chunk.PalettedContainer.class,
                    BlockState.class, net.minecraft.world.level.block.state.BlockBehaviour.BlockStateBase.class,
                    net.minecraft.world.level.material.FluidState.class, net.minecraft.world.level.material.Fluid.class,
                    net.minecraft.world.level.material.EmptyFluid.class, net.minecraft.util.StaticCache2D.class,
                    net.minecraft.world.level.LevelReader.class, net.minecraft.world.level.chunk.status.ChunkStatus.class,
                    net.minecraft.world.level.chunk.status.ChunkStep.class, net.minecraft.world.level.chunk.status.ChunkDependencies.class}) {
                var origins = new java.util.TreeSet<String>();
                for (var method : type.getDeclaredMethods()) {
                    var merged = method.getDeclaredAnnotation(org.spongepowered.asm.mixin.transformer.meta.MixinMerged.class);
                    if (merged != null) origins.add(merged.mixin());
                }
                origins.forEach(it -> LOGGER.info("SCULK_ORIGIN {} {}", type.getSimpleName(), it));
            }
        }
        if ("1".equals(System.getenv("SCULK_TIME"))) measure(factory, level, deepDark);
    }

    private static void observedCursor(SculkFixture fixture) {
        var pos = fixture.middle(-32);
        terrain(fixture, pos, false);
        var trial = new Trial("observer-after-normal-cursor", fixture, pos);
        var spreader = SculkSpreader.createWorldGenSpreader();
        spreader.addCursors(pos, 760);
        var cursor = new ChargeCursor(pos.south(), 900) {
            int reads;
            @Override public BlockPos getPos() {
                reads++;
                return super.getPos();
            }
        };
        spreader.getCursors().add(cursor);
        // No observation before sampling reads: vanilla's particle pass calls getPos
        // even in WorldGenRegion. Rejecting only after the first cursor would replay it.
        spreader.updateCursors(trial.region, pos, trial.random, true);
        require(cursor.reads > 0, "The cursor did not observe the vanilla particle pass");
        trial.cursors.add(cursor.reads);
        trial.updates++;
        trial.observe(spreader);
        trial.finish();
    }

    private static void measure(SculkFixture.Factory factory, ServerLevel level, Feature feature) {
        var counter = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        var generator = level.getChunkSource().getGenerator();
        long tid = Thread.currentThread().threadId();
        for (int batch = -2; batch < 6; batch++) {
            long cpu = 0, bytes = 0, digest = 0;
            for (int i = 0; i < 32; ++i) {
                var fixture = factory.at(-205 - i, 274);
                var pos = fixture.middle(-32);
                terrain(fixture, pos, (i & 1) != 0);
                var trial = new Trial("sculk-timing", fixture, pos);
                long allocated = counter.getThreadAllocatedBytes(tid);
                long before = counter.getCurrentThreadCpuTime();
                boolean result = feature.place(trial.region, generator, trial.random, pos);
                cpu += counter.getCurrentThreadCpuTime() - before;
                bytes += counter.getThreadAllocatedBytes(tid) - allocated;
                digest = (digest * 31 + trial.random.nextLong()) ^ (result ? trial.random.getCount() : 0L);
            }
            if (batch >= 0) LOGGER.info("SCULK_TIME batch={} ns={} bytes={} digest={}", batch, cpu, bytes, digest);
        }
    }

    private static void cursorTrace(SculkFixture.Factory factory) {
        var fixture = factory.at(-192, 274);
        var pos = fixture.corner(-32);
        terrain(fixture, pos, true);
        var trial = new Trial("wet-corner-cursors", fixture, pos);
        var spreader = SculkSpreader.createWorldGenSpreader();
        trial.observe(spreader);
        spreader.addCursors(pos, 2100);
        spreader.addCursors(pos, 640);
        spreader.addCursors(pos.west(), 420);
        spreader.addCursors(pos.south(), 160);
        spreader.addCursors(pos.offset(1025, 0, 0), 1);
        trial.observe(spreader);
        for (int step = 0; step < 48; step++) {
            if (step == 16) {
                spreader.addCursors(pos, 500);
                spreader.addCursors(pos.south(2), 5);
                trial.observe(spreader);
            }
            trial.update(spreader, step < 32);
            if ((step & 7) == 7) fixture.snapshot(trial.blocks, -36, -26);
        }
        var outcome = trial.finish();
        require(trial.samples > 9 && outcome.sculk() > 0, "Wet cursor trace did not grow any sculk");
    }

    private static void patch(SculkFixture fixture, String name, Feature feature, ServerLevel level, boolean wet,
                              boolean rejected) {
        var pos = fixture.corner(-32);
        terrain(fixture, pos, wet);
        if (rejected) fixture.set(pos, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 4));
        var trial = new Trial(name, fixture, pos);
        boolean placed = feature.place(trial.region, level.getChunkSource().getGenerator(), trial.random, pos);
        trial.cursors.add(placed ? 1 : 0);
        trial.rand.add(trial.random.getCount());
        var outcome = trial.finish();
        // A registered sequence can spread successfully but report false for its later decoration.
        require(rejected ? !placed && outcome.sculk() == 0 : outcome.sculk() > 0,
                "Unexpected sculk placement in " + name);
    }

    private static void layeredPatch(SculkFixture fixture, ServerLevel level) {
        var origin = fixture.corner(-32);
        var layout = new XoroshiroRandomSource(0x24D8FD90D2CD2E4AL);
        var stone = Blocks.STONE.defaultBlockState();
        var deepslate = Blocks.DEEPSLATE.defaultBlockState();
        var bedrock = Blocks.BEDROCK.defaultBlockState();
        var slab = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        var flowing = water.setValue(LiquidBlock.LEVEL, 4);
        var caveAir = Blocks.CAVE_AIR.defaultBlockState();
        var pos = new BlockPos.MutableBlockPos();
        int y = origin.getY();
        for (int z = -10; z <= 10; z++) {
            for (int x = -10; x <= 10; x++) {
                boolean starter = Math.abs(x) <= 1 && Math.abs(z) <= 1;
                int floor = starter ? -1 : layout.nextInt(3) - 2;
                fixture.set(pos.setWithOffset(origin, x, -3, z), deepslate);
                for (int dy = -2; dy <= floor; dy++) {
                    pos.setY(y + dy);
                    fixture.set(pos, starter || layout.nextBoolean() ? stone : deepslate);
                }
                pos.setY(y + floor + 1);
                fixture.set(pos, starter ? water : switch (layout.nextInt(8)) {
                    case 0 -> bedrock;
                    case 1 -> slab;
                    case 2 -> slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
                    case 3, 4 -> water;
                    case 5 -> flowing;
                    default -> caveAir;
                });
                if (!starter && layout.nextInt(4) == 0) {
                    pos.setY(y + 2);
                    fixture.set(pos, layout.nextBoolean() ? deepslate : bedrock);
                }
            }
        }
        fixture.set(origin, veinState(true, Direction.DOWN));

        var trial = new Trial("layered-random-patch", fixture, origin);
        var effects = fixture.traceEffects();
        var feature = new SculkPatchFeature(6, 96, 16, 1, 2);
        trial.checkpointRandom();
        int before = trial.random.getCount();
        require(feature.place(trial.region, level.getChunkSource().getGenerator(), trial.random, origin),
                trial.name + ": feature rejected the wet starter vein");
        trial.checkpointRandom();
        require(trial.random.getCount() > before && effects.writes > 0, trial.name + ": patch did not spread");
        // The starter has stone under both neighboring chunks, and converts its own floor in the lower section.
        var marks = fixture.postProcessing();
        require(marks.contains(origin.west()) && marks.contains(origin.south())
                        && fixture.storedState(origin.below()).is(Blocks.SCULK),
                trial.name + ": patch failed to grow across all three seams");
        trial.blocks.add(effects.hex());
        trial.finish();
    }

    private static void overwriteOrigin(SculkFixture fixture, boolean atSeam) {
        var pos = atSeam ? fixture.corner(-32) : fixture.middle(-31);
        var sculk = Blocks.SCULK.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        fixture.seedUniformCenterSection(pos.getY(), sculk);
        for (var at : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            fixture.set(at, sculk);
        }

        var trial = new Trial(atSeam ? "overwrite-origin-negative-seams" : "overwrite-origin-interior", fixture, pos);
        var pristineRandom = fixture.region().getRandom();
        var actual = fixture.traceEffects();
        var expected = new SculkFixture.Effects();
        spreadAtOverwrittenOrigin(trial, expected);

        // Start on a single-value sculk palette, then change the supports and actual source state.
        overwrite(trial, expected, pos.below(), stone);
        overwrite(trial, expected, pos.south(), stone);
        overwrite(trial, expected, pos.west(), stone);
        overwrite(trial, expected, pos, water);
        spreadAtOverwrittenOrigin(trial, expected,
                veinState(true, Direction.SOUTH),
                veinState(true, Direction.SOUTH, Direction.WEST),
                veinState(true, Direction.SOUTH, Direction.WEST, Direction.DOWN));

        overwrite(trial, expected, pos, water.setValue(LiquidBlock.LEVEL, 4));
        spreadAtOverwrittenOrigin(trial, expected);
        overwrite(trial, expected, pos.south(), sculk);
        overwrite(trial, expected, pos, Blocks.AIR.defaultBlockState());
        spreadAtOverwrittenOrigin(trial, expected,
                veinState(false, Direction.WEST), veinState(false, Direction.WEST, Direction.DOWN));

        var order = actual.hex();
        require(order.equals(expected.hex()), trial.name + ": writes or postprocessing marks were out of order");
        trial.blocks.add(order);
        trial.finish(pristineRandom);
    }

    private static void overwrite(Trial trial, SculkFixture.Effects expected, BlockPos pos, BlockState state) {
        require(trial.region.setBlock(pos, state, Block.UPDATE_KNOWN_SHAPE), trial.name + ": cannot write " + pos);
        expected.write(pos.asLong(), state);
    }

    private static void spreadAtOverwrittenOrigin(Trial trial, SculkFixture.Effects expected, BlockState... placements) {
        var pos = trial.origin;
        var before = trial.fixture.storedState(pos);
        long count = ((SculkVeinBlock) Blocks.SCULK_VEIN).getSpreader()
                .spreadAll(Blocks.SCULK.defaultBlockState(), trial.region, pos, true);
        require(count == placements.length, trial.name + ": unexpected placement count " + count + " from " + before);
        for (var state : placements) {
            expected.mark(pos.asLong());
            expected.write(pos.asLong(), state);
        }
        var end = placements.length == 0 ? before : placements[placements.length - 1];
        require(trial.fixture.storedState(pos) == end, trial.name + ": expected " + end + " after spread");
        trial.cursors.add(count);
        trial.checkpointRandom();
    }

    private static void movementAcrossSections(SculkFixture fixture, Direction vertical, Direction across) {
        boolean up = vertical == Direction.UP;
        var origin = fixture.corner(up ? -17 : -32);
        var verticalGate = origin.relative(vertical);
        var horizontalGate = origin.relative(across);
        var destination = verticalGate.relative(across);
        var stone = Blocks.STONE.defaultBlockState();
        var slab = Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
        var closed = slab.setValue(BlockStateProperties.SLAB_TYPE, up ? SlabType.BOTTOM : SlabType.TOP);
        var open = slab.setValue(BlockStateProperties.SLAB_TYPE, up ? SlabType.TOP : SlabType.BOTTOM);
        fixture.set(verticalGate, closed);
        fixture.set(horizontalGate, stone);
        fixture.set(destination.relative(across), stone);
        fixture.set(destination.relative(vertical), stone);
        fixture.set(destination, veinState(true, across, vertical));

        var trial = new Trial(up ? "movement-mutate-up-south" : "movement-mutate-down-west", fixture, origin);
        var effects = fixture.traceEffects();
        var spreader = SculkSpreader.createWorldGenSpreader();
        spreader.addCursors(origin, 100);
        trial.update(spreader, false);
        trial.checkpointRandom();
        require(spreader.getCursors().isEmpty(), trial.name + ": cursor crossed two sturdy faces");

        // The same slab block exposes the opposite face after the flip.
        trial.region.setBlock(verticalGate, open, Block.UPDATE_KNOWN_SHAPE);
        spreader.addCursors(origin, 100);
        trial.update(spreader, false);
        trial.checkpointRandom();
        var live = spreader.getCursors();
        require(live.size() == 1 && live.getFirst().getPos().equals(destination)
                        && Set.of(across, vertical).equals(live.getFirst().getFacingData()),
                trial.name + ": the opened route did not capture the destination vein faces");

        // Mutate the vein and what was a wall between steps. Discharge must read the new face
        // against the new sculk block, leaving water rather than retaining the obsolete veneer.
        trial.region.setBlock(destination, veinState(true, vertical.getOpposite()), Block.UPDATE_KNOWN_SHAPE);
        trial.region.setBlock(horizontalGate, Blocks.SCULK.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
        int beforeDelay = trial.random.getCount();
        trial.update(spreader, false);
        trial.checkpointRandom();
        require(trial.random.getCount() == beforeDelay, trial.name + ": delayed cursor consumed RNG");
        trial.update(spreader, false);
        trial.checkpointRandom();
        live = spreader.getCursors();
        require(live.size() == 1 && live.getFirst().getPos().equals(horizontalGate)
                        && fixture.storedState(destination) == Blocks.WATER.defaultBlockState(),
                trial.name + ": cursor did not move to new sculk and discharge its edited wet vein");
        trial.blocks.add(effects.hex());
        trial.finish();
    }

    private static void diagonal(SculkFixture fixture, String name, int y, boolean blocked) {
        var pos = fixture.corner(y);
        var destination = pos.offset(-1, 0, 1);
        fixture.set(destination, Blocks.SCULK.defaultBlockState());
        fixture.set(pos.west(), Blocks.BEDROCK.defaultBlockState());
        if (blocked) fixture.set(pos.south(), Blocks.BEDROCK.defaultBlockState());
        var trial = new Trial(name, fixture, pos);
        var spreader = SculkSpreader.createWorldGenSpreader();
        spreader.addCursors(pos, 100);
        trial.observe(spreader);
        trial.update(spreader, false);
        require(blocked ? spreader.getCursors().isEmpty()
                        : spreader.getCursors().size() == 1 && spreader.getCursors().getFirst().getPos().equals(destination),
                "Unexpected sculk movement in " + name);
        trial.finish();
    }

    private static void preference(SculkFixture fixture) {
        var origin = fixture.corner(-32);
        var start = origin.east(12);
        var fallback = start.west();
        var preferred = fallback.south();
        var pastRim = start.east();
        var vein = Blocks.SCULK_VEIN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true);
        fixture.set(fallback, Blocks.SCULK.defaultBlockState());
        fixture.set(preferred.below(), Blocks.STONE.defaultBlockState());
        fixture.set(preferred, vein);
        fixture.set(pastRim.below(), Blocks.STONE.defaultBlockState());
        fixture.set(pastRim, vein);
        var trial = new Trial("prefer-substrate-within-radius", fixture, origin);
        var spreader = SculkSpreader.createWorldGenSpreader();
        spreader.addCursors(start, 100);
        trial.observe(spreader);
        trial.update(spreader, false);
        require(spreader.getCursors().size() == 1 && spreader.getCursors().getFirst().getPos().equals(preferred),
                "Cursor did not prefer the vein with substrate access inside the worldgen radius");
        trial.finish();
    }

    private static void uniformSupport(SculkFixture fixture) {
        var origin = fixture.middle(-32);
        var vein = (SculkVeinBlock) Blocks.SCULK_VEIN;
        var stone = Blocks.STONE.defaultBlockState();
        var floorVein = vein.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true);
        fixture.seedUniformCenterSection(origin.getY() - 1, stone);
        fixture.set(origin, floorVein);
        fixture.set(origin.east(), Blocks.WATER.defaultBlockState());

        // The UP support of this wall vein is in the untouched air section above it.
        var roof = origin.above(15);
        var wallVein = vein.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.WEST), true);
        fixture.set(roof.west(), stone);
        fixture.set(roof, wallVein);

        var trial = new Trial("uniform-center-support", fixture, origin);
        spreadOnPlane(trial, vein, floorVein, Direction.WEST, false);
        spreadOnPlane(trial, vein, floorVein, Direction.EAST, true);
        var unsupported = vein.getSameSpaceSpreader().spreadFromFaceTowardDirection(
                wallVein, trial.region, roof, Direction.WEST, Direction.UP, true);
        require(unsupported.isEmpty(), "Vein attached to empty air above the section boundary");
        trial.cursors.add(unsupported.isPresent() ? 1 : 0);
        trial.finish();
    }

    private static void spreadOnPlane(Trial trial, SculkVeinBlock vein, BlockState source, Direction direction,
                                      boolean wet) {
        var expected = trial.origin.relative(direction);
        var spread = vein.getSpreader().spreadFromFaceTowardDirection(
                source, trial.region, trial.origin, Direction.DOWN, direction, true)
                .orElseThrow(() -> new AssertionError("Vein failed to spread over uniform stone at " + expected));
        require(spread.pos().equals(expected) && spread.face() == Direction.DOWN, "Unexpected vein spread " + spread);
        var state = trial.region.getBlockState(expected);
        require(state.is(vein) && MultifaceBlock.hasFace(state, Direction.DOWN)
                && state.getValue(BlockStateProperties.WATERLOGGED) == wet, "Unexpected vein state at " + expected);
        trial.cursors.add(spread.pos().asLong());
        trial.cursors.add(spread.face().ordinal());
    }

    private static void liveSections(SculkFixture fixture) {
        BlockPos at = fixture.middle(-31);
        var trial = new Trial("live-section-replacement", fixture, at);
        var vein = Blocks.SCULK_VEIN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true);
        BlockPos.MutableBlockPos cursor = at.mutable();
        BlockPos floor = at.below();
        for (int i=0; i<12; ++i) {
            switch (i % 6) {
                case 0 -> fixture.seedUniformCenterSection(-32, Blocks.CAVE_AIR.defaultBlockState());
                case 1 -> fixture.set(floor, Blocks.STONE.defaultBlockState());
                case 2 -> cursor.setX(at.getX()+1);
                case 3 -> fixture.seedUniformCenterSection(-32, Blocks.DEEPSLATE.defaultBlockState());
                case 4 -> fixture.set(cursor.below(), Blocks.WATER.defaultBlockState());
                case 5 -> cursor.set(at);
            }
            boolean accepted = SculkVeinBlock.hasSubstrateAccess(trial.region, vein, cursor);
            boolean expected = i % 2 == 1;
            require(accepted == expected, "stale section at " + i + " " + cursor);
            trial.blocks.add(accepted ? 1 : 0);
        }
        trial.finish();
    }

    private static void spreadAllTrace(SculkFixture.Factory factory) {
        spreadAllUniformSolid(factory.at(-220, 280));
        spreadAllUniformFloor(factory.at(-221, -280));
        spreadAllUniformVein(factory.at(-222, 280));
        spreadAllMixed(factory.at(-223, 280));
        spreadAllWater(factory.at(-224, 280));
        spreadAllCorner(factory.at(-225, 280), false);
        spreadAllCorner(factory.at(-226, 280), true);
        spreadAllSuppliedSculk(factory.at(-227, 280));
        spreadAllSuppliedVein(factory.at(-228, 280));
    }

    private static void spreadAllUniformSolid(SculkFixture fixture) {
        var pos = fixture.middle(-17);
        var sculk = Blocks.SCULK.defaultBlockState();
        fixture.seedUniformCenterSection(pos.getY(), sculk);
        fixture.seedUniformCenterSection(pos.above().getY(), Blocks.STONE.defaultBlockState());
        spreadAll(fixture, "spread-all-uniform-solid", pos, sculk, true, 0, Map.of());
    }

    private static void spreadAllUniformFloor(SculkFixture fixture) {
        var pos = fixture.middle(-32);
        var floorVein = veinState(false, Direction.DOWN);
        fixture.seedUniformCenterSection(pos.below().getY(), Blocks.STONE.defaultBlockState());
        fixture.set(pos, floorVein);
        var north = pos.north();
        var south = pos.south();
        var west = pos.west();
        var east = pos.east();
        spreadAll(fixture, "spread-all-uniform-stone-order", pos, floorVein, true, 4,
                Map.of(north, floorVein, south, floorVein, west, floorVein, east, floorVein),
                north, south, west, east);
    }

    private static void spreadAllUniformVein(SculkFixture fixture) {
        var pos = fixture.corner(-32).north(8);
        var floorVein = veinState(false, Direction.DOWN);
        var stone = Blocks.STONE.defaultBlockState();
        fixture.seedUniformCenterSection(pos.getY(), floorVein);
        fixture.seedUniformCenterSection(pos.below().getY(), stone);
        var west = pos.west();
        fixture.set(west.below(), stone);
        spreadAll(fixture, "spread-all-uniform-vein-edge", pos, floorVein, true, 1,
                Map.of(west, floorVein), west);
    }

    private static void spreadAllMixed(SculkFixture fixture) {
        var pos = fixture.middle(-31);
        var sculk = Blocks.SCULK.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var east = pos.east();
        var diagonal = east.north();
        fixture.set(pos, sculk);
        fixture.set(pos.above(), sculk);
        fixture.set(pos.below(), stone);
        fixture.set(pos.north(), Blocks.DEEPSLATE.defaultBlockState());
        fixture.set(pos.south(), Blocks.DIRT.defaultBlockState());
        fixture.set(pos.west(), stone);
        fixture.set(east, veinState(true, Direction.SOUTH));
        fixture.set(east.south(), stone);
        fixture.set(east.below(), stone);
        // Add DOWN to the existing wet vein before NORTH wraps around it.
        spreadAll(fixture, "spread-all-mixed-solid-vein", pos, sculk, true, 2,
                Map.of(east, veinState(true, Direction.SOUTH, Direction.DOWN),
                        diagonal, veinState(false, Direction.WEST)), east, diagonal);
    }

    private static void spreadAllWater(SculkFixture fixture) {
        var pos = fixture.middle(-32);
        var floorVein = veinState(false, Direction.DOWN);
        var water = Blocks.WATER.defaultBlockState();
        fixture.seedUniformCenterSection(pos.below().getY(), Blocks.STONE.defaultBlockState());
        fixture.set(pos, floorVein);
        fixture.set(pos.north(), water.setValue(LiquidBlock.LEVEL, 4));
        fixture.set(pos.south(), water);
        fixture.set(pos.west(), Blocks.SCULK.defaultBlockState());
        spreadAll(fixture, "spread-all-water-no-postprocess", pos, floorVein, false, 2,
                Map.of(pos.south(), veinState(true, Direction.DOWN), pos.east(), floorVein));
    }

    private static void spreadAllCorner(SculkFixture fixture, boolean occluded) {
        var pos = fixture.corner(-32);
        var sculk = Blocks.SCULK.defaultBlockState();
        fixture.set(pos, sculk);
        fixture.set(pos.above(), sculk);
        fixture.set(pos.below(), sculk);
        fixture.set(pos.north(), sculk);
        fixture.set(pos.east(), sculk);
        fixture.set(pos.south(), Blocks.STONE.defaultBlockState());
        fixture.set(pos.west(), (occluded ? Blocks.DEEPSLATE : Blocks.DEEPSLATE_TILE_SLAB).defaultBlockState());
        var diagonal = pos.west().south();
        // Both corner positions are solid, but the slab does not occlude the wrap into the diagonal chunk.
        if (occluded) {
            spreadAll(fixture, "spread-all-occluded-corner-diagonal", pos, sculk, true, 0, Map.of());
        } else {
            spreadAll(fixture, "spread-all-nonsturdy-corner-diagonal", pos, sculk, true, 1,
                    Map.of(diagonal, veinState(false, Direction.EAST)), diagonal);
        }
    }

    private static void spreadAllSuppliedSculk(SculkFixture fixture) {
        var pos = fixture.middle(-31);
        var sourcePos = pos.east(3);
        var sculk = Blocks.SCULK.defaultBlockState();
        fixture.set(sourcePos, sculk);
        fixture.set(pos, Blocks.WATER.defaultBlockState());
        fixture.set(pos.above(), sculk);
        fixture.set(pos.below(), sculk);
        fixture.set(pos.west(), sculk);
        fixture.set(pos.north(), Blocks.STONE.defaultBlockState());
        fixture.set(pos.south(), Blocks.DEEPSLATE.defaultBlockState());
        fixture.set(pos.east(), Blocks.DIRT.defaultBlockState());
        // The supplied state opens every source face; the actual position accepts three same-space placements.
        spreadAll(fixture, "spread-all-supplied-sculk-on-water", pos, fixture.storedState(sourcePos), true, 3,
                Map.of(pos, veinState(true, Direction.NORTH, Direction.SOUTH, Direction.EAST)), pos, pos, pos);
    }

    private static void spreadAllSuppliedVein(SculkFixture fixture) {
        var pos = fixture.middle(-31);
        var sourcePos = pos.west(3);
        var floorVein = veinState(false, Direction.DOWN);
        var sculk = Blocks.SCULK.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        fixture.set(sourcePos.below(), stone);
        fixture.set(sourcePos, floorVein);
        fixture.set(pos, sculk);
        fixture.set(pos.above(), sculk);
        fixture.set(pos.below(), sculk);
        fixture.set(pos.north(), sculk);
        fixture.set(pos.south(), sculk);
        fixture.set(pos.west(), sculk);
        var east = pos.east();
        fixture.set(east.below(), stone);
        fixture.set(east.above(), stone);
        // The ceiling could support UP if spreadAll took its source faces from the stored sculk.
        spreadAll(fixture, "spread-all-supplied-vein-on-sculk", pos, fixture.storedState(sourcePos), true, 1,
                Map.of(east, floorVein), east);
    }

    private static BlockState veinState(boolean waterlogged, Direction... faces) {
        var state = Blocks.SCULK_VEIN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, waterlogged);
        for (var face : faces) state = state.setValue(MultifaceBlock.getFaceProperty(face), true);
        return state;
    }

    private static void spreadAll(SculkFixture fixture, String name, BlockPos pos, BlockState source,
                                  boolean markPostProcessing, long expectedCount, Map<BlockPos, BlockState> changes,
                                  BlockPos... marked) {
        var neighborhood = BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1));
        var expectedStates = new BlockState[27];
        int i = 0;
        for (var at : neighborhood) {
            var changed = changes.get(at);
            expectedStates[i++] = changed == null ? fixture.storedState(at) : changed;
        }

        var trial = new Trial(name, fixture, pos);
        // The control region has a fresh RNG with the identical world seed and chunk position.
        var pristineRandom = fixture.region().getRandom();
        long count = ((SculkVeinBlock) Blocks.SCULK_VEIN).getSpreader()
                .spreadAll(source, trial.region, pos, markPostProcessing);
        if (count != expectedCount) {
            throw new AssertionError(name + ": expected " + expectedCount + " placements, got " + count);
        }

        i = 0;
        for (var at : neighborhood) {
            var expected = expectedStates[i++];
            var actual = fixture.storedState(at);
            if (actual != expected) {
                throw new AssertionError(name + ": at " + at + " expected " + expected + ", got " + actual);
            }
        }
        var actualMarks = fixture.postProcessing();
        var expectedMarks = List.of(marked);
        if (!actualMarks.equals(expectedMarks)) {
            throw new AssertionError(name + ": expected postprocessing " + expectedMarks + ", got " + actualMarks);
        }

        trial.cursors.add(Block.getId(source));
        trial.cursors.add(markPostProcessing ? 1 : 0);
        trial.cursors.add(count);
        trial.finish(pristineRandom);
    }

    private static void terrain(SculkFixture fixture, BlockPos center, boolean wet) {
        var stone = Blocks.STONE.defaultBlockState();
        var deepslate = Blocks.DEEPSLATE.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        var flowing = water.setValue(LiquidBlock.LEVEL, 4);
        var pos = new BlockPos.MutableBlockPos();
        for (int z = -14; z <= 14; z++) {
            for (int x = -14; x <= 14; x++) {
                int motif = Math.floorMod(x * 13 + z * 19, 31);
                pos.setWithOffset(center, x, -2, z);
                fixture.set(pos, stone);
                pos.setY(center.getY() - 1);
                if (motif != 17) fixture.set(pos, motif % 3 == 0 ? stone : deepslate);
                pos.setY(center.getY());
                if (Math.abs(x) + Math.abs(z) > 2) {
                    switch (motif) {
                        case 0 -> { fixture.set(pos, Blocks.BEDROCK.defaultBlockState()); continue; }
                        case 1 -> { fixture.set(pos, Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState()); continue; }
                        case 2 -> { fixture.set(pos, wet ? flowing : Blocks.CAVE_AIR.defaultBlockState()); continue; }
                        case 3 -> { fixture.set(pos, stone); continue; }
                    }
                }
                if (wet && (x <= 2 || motif > 22)) fixture.set(pos, water);
            }
        }
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private static final class Trial {
        final String name;
        final SculkFixture fixture;
        final BlockPos origin;
        final WorldGenRegion region;
        private final XoroshiroRandomSource randomState = new XoroshiroRandomSource(0L);
        final WorldgenRandom random = new WorldgenRandom(randomState);
        final Fingerprint cursors = new Fingerprint();
        final Fingerprint blocks = new Fingerprint();
        final Fingerprint rand = new Fingerprint();
        final IdentityHashMap<ChargeCursor, Integer> identities = new IdentityHashMap<>();
        int updates;
        int samples;

        Trial(String name, SculkFixture fixture, BlockPos origin) {
            this.name = name;
            this.fixture = fixture;
            this.origin = origin;
            this.region = fixture.region();
            var center = region.getCenter();
            var decorationSeed = random.setDecorationSeed(SEED, center.getMinBlockX(), center.getMinBlockZ());
            random.setFeatureSeed(decorationSeed, 2, 10);
            blocks.add(origin.asLong());
        }

        void update(SculkSpreader spreader, boolean allowSpread) {
            spreader.updateCursors(region, origin, random, allowSpread);
            updates++;
            observe(spreader);
        }

        void observe(SculkSpreader spreader) {
            var current = spreader.getCursors();
            cursors.add(current.size());
            for (var cursor : current) {
                cursors.add(identities.computeIfAbsent(cursor, ignored -> identities.size()));
                cursors.add(cursor.getPos().asLong());
                cursors.add(cursor.getCharge());
                cursors.add(cursor.getDecayDelay());
                var encoded = (CompoundTag) ChargeCursor.CODEC.encodeStart(NbtOps.INSTANCE, cursor).getOrThrow();
                cursors.add(encoded.getIntOr("update_delay", 0));
                var faces = cursor.getFacingData();
                cursors.add(faces == null ? -1 : MultifaceBlock.pack(faces));
                samples++;
            }
            rand.add(random.getCount());
        }

        void checkpointRandom() {
            rand.add(random.getCount());
            // Record the full underlying state at each mutation boundary without consuming a sample.
            var encoded = (LongArrayTag) XoroshiroRandomSource.CODEC.encodeStart(NbtOps.INSTANCE, randomState).getOrThrow();
            for (long word : encoded.getAsLongArray()) rand.add(word);
        }

        SculkFixture.Outcome finish() {
            return finish(null);
        }

        SculkFixture.Outcome finish(RandomSource pristineRegionRandom) {
            // Probe the actual RNGs only after generation so observation cannot shift the workload.
            for (int i = 0; i < 4; i++) {
                rand.add(random.nextLong());
                long regionSample = region.getRandom().nextLong();
                if (pristineRegionRandom != null && regionSample != pristineRegionRandom.nextLong()) {
                    throw new AssertionError(name + ": spreadAll advanced the region RNG");
                }
                rand.add(regionSample);
            }
            var result = fixture.finish(blocks);
            LOGGER.info("SCULK_PROBE_CASE {} updates={} cursorSamples={} cursors={} blocks={} rng={} "
                            + "sculk={} veins={} wetVeins={} growths={}", name, updates, samples, cursors.hex(),
                    blocks.hex(), rand.hex(), result.sculk(), result.veins(), result.wetVeins(), result.growths());
            return result;
        }
    }

    static final class Fingerprint {
        private final MessageDigest digest = sha256();
        private final ByteBuffer scratch = ByteBuffer.allocate(Long.BYTES);

        void add(int value) {
            scratch.putInt(0, value);
            digest.update(scratch.array(), 0, Integer.BYTES);
        }

        void add(long value) {
            scratch.putLong(0, value);
            digest.update(scratch.array(), 0, Long.BYTES);
        }

        void add(String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            add(bytes.length);
            digest.update(bytes);
        }

        String hex() {
            return HexFormat.of().formatHex(digest.digest());
        }

        private static MessageDigest sha256() {
            try {
                return MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new AssertionError(e);
            }
        }
    }
}
