package gen.sculkutil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.placement.EnvironmentScanPlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

public final class VerticalCases {
    private static final long SEED = 0x76E471CA15264L;
    private static final BlockPredicate AIR = BlockPredicate.ONLY_IN_AIR_PREDICATE;
    private static final BlockPredicate SOLID = BlockPredicate.solid();
    private static final BlockPredicate STURDY_UP = BlockPredicate.hasSturdyFace(Direction.UP);
    private static final BlockPredicate STURDY_DOWN = BlockPredicate.hasSturdyFace(Direction.DOWN);

    private final PlacementContext context;
    private final MessageDigest digest;
    private final RandomSource random = RandomSource.create(SEED);
    private final RandomSource control = RandomSource.create(SEED);
    private final ArrayList<MutableBlockPos> retained = new ArrayList<>();
    private int cases;

    private VerticalCases(PlacementContext context, MessageDigest digest) {
        this.context = context;
        this.digest = digest;
    }

    public static void run(ServerLevel level) throws Exception {
        var fixture = new SculkFixture.Factory(level).at(-41, -37);
        var region = fixture.region();
        var probe = new VerticalCases(new PlacementContext(region, level.getChunkSource().getGenerator(),
                Optional.empty()), MessageDigest.getInstance("SHA-256"));
        var base = fixture.corner(0);
        var stone = Blocks.STONE.defaultBlockState();
        var slab = Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
        boolean air = tagged(Blocks.AIR);
        boolean caveAir = tagged(Blocks.CAVE_AIR);
        boolean voidAir = tagged(Blocks.VOID_AIR);
        var up = scan(Direction.UP, SOLID);
        var down = scan(Direction.DOWN, SOLID);
        var upFace = scan(Direction.UP, STURDY_DOWN);
        var downFace = scan(Direction.DOWN, STURDY_UP);

        // The entire cave-air section reads as AIR through ProtoChunk, unlike the mixed section below.
        fixture.seedUniformCenterSection(-16, Blocks.CAVE_AIR.defaultBlockState());
        var above = base.atY(1);
        var below = base.atY(-18);
        fixture.set(above, stone);
        fixture.set(below, stone);
        probe.check("up-across-negative-sections", up, base.atY(-17), air ? above : null);
        probe.check("down-across-negative-section", down, base.atY(-14), air ? below : null);
        probe.check("solid-at-start", down, below, tagged(Blocks.STONE) ? below : null);

        var mixed = base.offset(1, 8, 0);
        fixture.set(mixed.above(), Blocks.CAVE_AIR.defaultBlockState());
        fixture.set(mixed.above(2), Blocks.VOID_AIR.defaultBlockState());
        fixture.set(mixed.above(3), stone);
        probe.check("mixed-air", up, mixed, air && caveAir && voidAir ? mixed.above(3) : null);
        probe.check("start-in-cave-air", up, mixed.above(), caveAir && voidAir ? mixed.above(3) : null);

        var wet = base.offset(2, 16, 0);
        fixture.set(wet.above(), Blocks.WATER.defaultBlockState());
        fixture.set(wet.above(3), stone);
        probe.check("water-in-air-scan", up, wet, air && tagged(Blocks.WATER) ? wet.above(3) : null);
        probe.check("water-explicitly-allowed", EnvironmentScanPlacement.scanningFor(Direction.UP, SOLID,
                BlockPredicate.ONLY_IN_AIR_OR_WATER_PREDICATE, 32), wet, air ? wet.above(3) : null);

        var leaves = base.offset(3, 24, 0);
        fixture.set(leaves.below(), Blocks.OAK_LEAVES.defaultBlockState());
        fixture.set(leaves.below(3), stone);
        probe.check("leaves-before-floor", downFace, leaves,
                air && tagged(Blocks.OAK_LEAVES) ? leaves.below(3) : null);

        var ceiling = base.offset(4, 26, 0);
        fixture.set(ceiling.above(), slab);
        fixture.set(ceiling.above(2), stone);
        probe.check("slab-sturdy-underside", upFace, ceiling, air ? ceiling.above() : null);
        probe.check("slab-not-sturdy-on-top", scan(Direction.UP, STURDY_UP), ceiling,
                air && tagged(Blocks.STONE_SLAB) ? ceiling.above(2) : null);

        var top = base.offset(5, region.getMaxY(), 0);
        var bottom = top.atY(region.getMinY());
        fixture.set(top, stone);
        fixture.set(bottom, stone);
        probe.check("hit-top", up, top.below(), air ? top : null);
        probe.check("hit-bottom", downFace, bottom.above(), air ? bottom : null);
        probe.check("start-above-build-height", down, top.above(), voidAir ? top : null);
        probe.check("start-below-build-height", up, bottom.below(), voidAir ? bottom : null);
        probe.check("escape-top", up, top.east(), null);
        probe.check("escape-bottom", downFace, bottom.east(), null);
        // VOID_AIR would match outside the build height if an outward step evaluated the target.
        var voidTarget = BlockPredicate.matchesBlocks(Blocks.VOID_AIR);
        probe.check("no-outside-target-top", scan(Direction.UP, voidTarget), top.east(), null);
        probe.check("no-outside-target-bottom", scan(Direction.DOWN, voidTarget), bottom.east(), null);

        var cap = base.offset(7, 31, 0);
        var at32 = cap.above(32); // Last cell of an otherwise empty section until the region write.
        var at33 = cap.above(33);
        fixture.set(at33, stone);
        probe.check("target-at-33-misses", up, cap, null);
        probe.check("direct-33-step-scan", EnvironmentScanPlacement.scanningFor(Direction.UP, SOLID, AIR, 33),
                cap, air ? at33 : null);
        if (!region.setBlock(at32, stone, Block.UPDATE_NONE, 0)) {
            throw new AssertionError("Detached region rejected the scan fixture write at " + at32);
        }
        probe.check("target-at-32-after-write", up, cap, air ? at32 : null);
        probe.check("mutable-origin", up, cap.mutable(), air ? at32 : null);
        if (!region.setBlock(at32, Blocks.AIR.defaultBlockState(), Block.UPDATE_NONE, 0)) {
            throw new AssertionError("Detached region rejected the scan fixture clear at " + at32);
        }
        probe.check("target-removed-by-write", up, cap, null);

        var offset = base.offset(8, 12, 0);
        fixture.set(offset.above(3), stone);
        fixture.set(offset.east().above(2), slab);
        var zero = BlockPredicate.matchesTag(BlockPos.ZERO, BlockTags.AIR);
        probe.check("explicit-zero-offset", EnvironmentScanPlacement.scanningFor(Direction.UP, SOLID, zero, 32),
                offset, air ? offset.above(3) : null);
        probe.check("offset-solid", scan(Direction.UP, BlockPredicate.solid(Direction.UP)),
                offset, air ? offset.above(2) : null);
        probe.check("offset-sturdy-face", scan(Direction.UP, BlockPredicate.hasSturdyFace(Direction.EAST, Direction.DOWN)),
                offset, air ? offset.above(2) : null);
        var eastAir = BlockPredicate.matchesTag(Direction.EAST, BlockTags.AIR);
        probe.check("offset-allowed-at-start", EnvironmentScanPlacement.scanningFor(Direction.DOWN, SOLID, eastAir, 32),
                offset.above(3), air ? offset.above(3) : null);
        probe.finish();
    }

    private static EnvironmentScanPlacement scan(Direction direction, BlockPredicate target) {
        return EnvironmentScanPlacement.scanningFor(direction, target, AIR, 32);
    }

    private static boolean tagged(Block block) {
        return block.defaultBlockState().is(BlockTags.AIR);
    }

    private void check(String label, EnvironmentScanPlacement placement, BlockPos origin, BlockPos expected) {
        int hitsBefore = retained.size();
        long savedOrigin = origin.asLong();
        placement.modify(context, random, origin, result -> {
            if (!(result instanceof MutableBlockPos mutable) || retained.size() != hitsBefore || !result.equals(expected)) {
                throw new AssertionError(label + ": expected one mutable result " + expected + ", got " + result);
            }
            trace(label + ':' + result.asLong() + ':' + draw(label));
            // A downstream modifier may both mutate the result and retain its reference.
            mutable.set(0, 1000 + hitsBefore, 0);
            retained.add(mutable);
        });
        boolean hit = retained.size() != hitsBefore;
        if (hit != (expected != null) || origin.asLong() != savedOrigin) {
            throw new AssertionError(label + ": missing result or changed origin; expected " + expected);
        }
        trace(label + ':' + (hit ? "hit" : "miss") + ':' + draw(label));
        cases++;
    }

    private long draw(String label) {
        long observed = random.nextLong();
        if (observed != control.nextLong()) {
            throw new AssertionError(label + ": scan consumed RNG state");
        }
        return observed;
    }

    private void trace(String line) {
        digest.update((line + '\n').getBytes(StandardCharsets.UTF_8));
    }

    private void finish() {
        for (int i = 0; i < retained.size(); i++) {
            if (retained.get(i).asLong() != BlockPos.asLong(0, 1000 + i, 0)) {
                throw new AssertionError("Scan changed or reused callback position " + i);
            }
        }
        System.out.println("EDGE_SNOW cases=" + cases + " hits=" + retained.size() + " misses=" + (cases - retained.size())
                + " digest=" + HexFormat.of().formatHex(digest.digest()));
    }
}
