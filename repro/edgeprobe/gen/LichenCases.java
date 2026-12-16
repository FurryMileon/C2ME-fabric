package gen.sculkutil;

import static net.minecraft.core.Direction.DOWN;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.UP;
import static net.minecraft.core.Direction.WEST;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.CaveFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.MultifaceGrowthFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LichenCases {
    private static final Logger LOGGER = LoggerFactory.getLogger(LichenCases.class);
    private static final ChunkPos CENTER = new ChunkPos(-7, -11);
    private static final long SEED = 0x43f37912a8d62c51L;

    private final SculkFixture fixture;
    private final WorldGenRegion region;
    private final ChunkGenerator generator;
    private final int minY;
    private final SculkProbe.Fingerprint hash = new SculkProbe.Fingerprint();
    private final List<BlockPos> targets = new ArrayList<>();
    private int cases;

    private LichenCases(ServerLevel level) throws ReflectiveOperationException {
        fixture = new SculkFixture.Factory(level).at(CENTER.x(), CENTER.z());
        region = fixture.region();
        generator = level.getChunkSource().getGenerator();
        minY = level.getMinY();
    }

    public static void run(ServerLevel level) throws Exception {
        var probe = new LichenCases(level);
        var builtin = level.registryAccess().lookupOrThrow(Registries.FEATURE)
                .getOrThrow(CaveFeatures.GLOW_LICHEN).value();
        var custom = new MultifaceGrowthFeature(Blocks.GLOW_LICHEN, 20, true, true, true, 1.0F,
                HolderSet.direct(List.of(Blocks.OBSIDIAN.defaultBlockState().typeHolder(),
                        Blocks.STONE_BUTTON.defaultBlockState().typeHolder())));
        var noSupport = new MultifaceGrowthFeature(Blocks.GLOW_LICHEN, 20, true, true, true, 0.0F,
                HolderSet.direct(List.of()));

        probe.miss("builtin-empty-section", builtin, probe.at(8, 8));
        var origin = probe.at(8, 8);
        probe.flood(origin);
        probe.miss("builtin-water-without-support", builtin, origin);
        origin = probe.at(8, 8);
        // A cumulative search would reach the air beside this stone, but 26.4 retries one offset.
        probe.fixture.set(origin.relative(EAST, 3), Blocks.STONE.defaultBlockState());
        probe.miss("builtin-support-beyond-first-step", builtin, origin);

        // Same initial shuffle with distinct sole destinations: at least one follows a failed search direction.
        probe.hit("builtin-interior-dry", builtin, probe.at(8, 8), EAST, EAST, Blocks.STONE, false);
        probe.hit("builtin-interior-wet", builtin, probe.at(8, 8), UP, UP, Blocks.STONE, true);
        probe.hit("builtin-min-edge-dry", builtin, probe.at(1, 8), WEST, WEST, Blocks.STONE, false);
        probe.hit("builtin-max-edge-wet", builtin, probe.at(15, 8), EAST, EAST, Blocks.STONE, true);
        probe.hit("builtin-nw-corner-wet", builtin, probe.at(0, 0), WEST, NORTH, Blocks.STONE, true);
        probe.hit("builtin-se-corner-dry", builtin, probe.at(15, 15), SOUTH, EAST, Blocks.STONE, false);

        probe.hit("custom-floor-section-edge", custom, probe.at(8, 1, 8), DOWN, DOWN, Blocks.OBSIDIAN, false);
        probe.hit("custom-nw-corner-wet", custom, probe.at(0, 0), NORTH, WEST, Blocks.OBSIDIAN, true);
        origin = probe.at(8, 8);
        probe.fixture.set(origin.relative(EAST, 2), Blocks.OBSIDIAN.defaultBlockState());
        probe.miss("custom-empty-support-list-dry", noSupport, origin);
        origin = probe.at(15, 15);
        probe.flood(origin);
        probe.fixture.set(origin.offset(1, 0, 1), Blocks.OBSIDIAN.defaultBlockState());
        probe.miss("custom-empty-support-list-wet-corner", noSupport, origin);
        origin = probe.at(8, 8);
        probe.fixture.set(origin.relative(EAST, 2), Blocks.STONE_BUTTON.defaultBlockState());
        probe.miss("custom-listed-but-not-sturdy", custom, origin);

        origin = probe.at(8, 8);
        var target = origin.relative(EAST);
        var upFace = MultifaceBlock.getFaceProperty(UP);
        probe.fixture.set(target, Blocks.GLOW_LICHEN.defaultBlockState().setValue(upFace, true));
        probe.fixture.set(target.above(), Blocks.OBSIDIAN.defaultBlockState());
        probe.fixture.set(origin.above(), Blocks.DIRT.defaultBlockState());
        probe.miss("custom-existing-face-cannot-be-added-again", custom, origin);

        origin = probe.at(8, 8);
        target = origin.relative(EAST);
        probe.flood(origin);
        probe.fixture.set(target, Blocks.GLOW_LICHEN.defaultBlockState().setValue(upFace, true)
                .setValue(BlockStateProperties.WATERLOGGED, true));
        probe.fixture.set(target.above(), Blocks.STONE.defaultBlockState());
        probe.fixture.set(target.relative(EAST), Blocks.OBSIDIAN.defaultBlockState());
        probe.attempt("custom-add-face-to-wet-lichen", custom, origin, target, EAST, true);
        if (!MultifaceBlock.hasFace(probe.fixture.storedState(target), UP)) {
            throw new AssertionError("Adding a face removed the original glow lichen face at " + target);
        }
        probe.finish();
    }

    private BlockPos at(int x, int z) {
        return at(x, 8, z);
    }

    private BlockPos at(int x, int sectionY, int z) {
        // Separate attempts vertically so even spread cannot affect the next fixture.
        return CENTER.getBlockAt(x, minY + 16 * (cases + 1) + sectionY, z);
    }

    private void flood(BlockPos origin) {
        var water = Blocks.WATER.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(origin.offset(-1, -1, -1), origin.offset(1, 1, 1))) {
            fixture.set(pos, water);
        }
    }

    private void hit(String name, Feature feature, BlockPos origin, Direction search, Direction face,
                     Block support, boolean wet) {
        if (wet) flood(origin);
        var target = origin.relative(search);
        fixture.set(target.relative(face), support.defaultBlockState());
        // A diagonal support borders two search destinations; leave only the intended one open.
        if (search.getAxis() != face.getAxis()) fixture.set(origin.relative(face), Blocks.DIRT.defaultBlockState());
        attempt(name, feature, origin, target, face, wet);
    }

    private void miss(String name, Feature feature, BlockPos origin) {
        attempt(name, feature, origin, null, null, false);
    }

    private void attempt(String name, Feature feature, BlockPos origin, BlockPos target, Direction face, boolean wet) {
        var random = new WorldgenRandom(new XoroshiroRandomSource(SEED));
        boolean placed = feature.place(region, generator, random, origin);
        if (placed != (target != null)) throw new AssertionError(name + " at " + origin + ": placed=" + placed);
        if (placed) {
            var state = fixture.storedState(target);
            if (!state.is(Blocks.GLOW_LICHEN) || !MultifaceBlock.hasFace(state, face)
                    || state.getValue(BlockStateProperties.WATERLOGGED) != wet) {
                throw new AssertionError(name + " at " + target + ": unexpected state " + state);
            }
            targets.add(target);
        }
        cases++;
        hash.add(name);
        hash.add(origin.asLong());
        hash.add(placed ? 1 : 0);
        hash.add(random.getCount());
        hash.add(random.nextLong());
        hash.add(random.nextLong());
        // Read storage independently of the region, including all possible spread destinations.
        for (var pos : BlockPos.betweenClosed(origin.offset(-3, -3, -3), origin.offset(3, 3, 3))) {
            hash.add(pos.asLong());
            hash.add(Block.getId(fixture.storedState(pos)));
        }
    }

    private void finish() {
        var marks = fixture.postProcessing();
        if (!marks.containsAll(targets)) throw new AssertionError("Missing glow lichen post-processing mark: " + marks);
        hash.add(marks.size());
        for (var pos : marks) hash.add(pos.asLong());
        LOGGER.info("EDGE_LICHEN cases={} success={} failure={} post={} digest={}",
                cases, targets.size(), cases - targets.size(), marks.size(), hash.hex());
    }
}
