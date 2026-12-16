package gen.sculkutil;

import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import it.unimi.dsi.fastutil.shorts.ShortLists;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.Heightmap;

final class SculkFixture {
    private static final ChunkStep STEP = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
    // Sculk's twelve-block movement radius and growth scans fit in the FEATURES write zone.
    private static final int RADIUS = STEP.blockStateWriteRadius();

    private final ServerLevel level;
    private final ChunkPos center;
    private final StaticCache2D<Cell> cells;

    SculkFixture(Factory factory, ChunkPos center) {
        this.level = factory.level;
        this.center = center;
        this.cells = StaticCache2D.create(center.x(), center.z(), RADIUS, (x, z) -> {
            var pos = new ChunkPos(x, z);
            var required = STEP.directDependencies().get(center.getChessboardDistance(x, z));
            var chunk = new ProtoChunk(pos, UpgradeData.EMPTY, level, factory.palettes, null);
            chunk.setPersistedStatus(required);
            chunk.fillBiomes(factory.biome);
            var holder = new ChunkHolder(pos, ChunkLevel.byStatus(required), level,
                    level.getChunkSource().getLightEngine(), factory.levelChanges, level.getChunkSource().chunkMap);
            try {
                // Publish only to a detached holder, not the live ChunkMap or chunk scheduler.
                factory.completeFuture.invoke(holder, required, chunk);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not publish detached sculk fixture chunk " + pos, e);
            }
            return new Cell(holder, chunk);
        });
    }

    BlockPos corner(int y) {
        return new BlockPos(center.getMinBlockX(), y, center.getMaxBlockZ());
    }

    BlockPos middle(int y) {
        return center.getMiddleBlockPosition(y);
    }

    void seedUniformCenterSection(int y, BlockState state) {
        var chunk = cells.get(center).chunk();
        int index = chunk.getSectionIndex(y);
        var previous = chunk.getSection(index);
        // Setting all 4096 cells individually would keep an expanded palette after the first write.
        var uniform = previous.getStates().recreate(state, 0);
        if (uniform.bitsPerEntry() != 0) throw new AssertionError("Expected a single-value block-state palette");
        chunk.getSections()[index] = new LevelChunkSection(uniform, previous.getBiomes());
    }

    void set(BlockPos pos, BlockState state) {
        cells.get(pos.getX() >> 4, pos.getZ() >> 4).chunk().setBlockState(pos, state, Block.UPDATE_NONE);
    }

    BlockState storedState(BlockPos pos) {
        var chunk = cells.get(pos.getX() >> 4, pos.getZ() >> 4).chunk();
        var section = chunk.getSection(chunk.getSectionIndex(pos.getY()));
        return section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    List<BlockPos> postProcessing() {
        var result = new ArrayList<BlockPos>();
        // Chunks and sections are separate queues; order within each queue is significant.
        for (int z = center.z() - RADIUS; z <= center.z() + RADIUS; z++) {
            for (int x = center.x() - RADIUS; x <= center.x() + RADIUS; x++) {
                var chunk = cells.get(x, z).chunk();
                var sections = chunk.getPostProcessing();
                for (int section = 0; section < sections.length; section++) {
                    var positions = sections[section];
                    if (positions == null) continue;
                    int sectionY = chunk.getSectionYFromSectionIndex(section);
                    for (int i = 0; i < positions.size(); i++) {
                        result.add(ProtoChunk.unpackOffsetCoordinates(positions.getShort(i), sectionY, chunk.getPos()));
                    }
                }
            }
        }
        return result;
    }

    WorldGenRegion region() {
        return new WorldGenRegion(level, cells.<GenerationChunkHolder>map((cell, x, z) -> cell.holder()), STEP,
                cells.get(center).chunk());
    }

    Effects traceEffects() {
        var effects = new Effects();
        for (int z = center.z() - RADIUS; z <= center.z() + RADIUS; z++) {
            for (int x = center.x() - RADIUS; x <= center.x() + RADIUS; x++) {
                traceEffects(cells.get(x, z).chunk(), effects);
            }
        }
        return effects;
    }

    private static void traceEffects(ProtoChunk chunk, Effects effects) {
        // ProtoChunk updates this heightmap once per stored write, even on an overwrite.
        // Observe through the real heightmap and queues so all region, chunk and section
        // classes remain vanilla; replacing them would disable the guarded kernels.
        var pos = chunk.getPos();
        var type = chunk.getPersistedStatus().heightmapsAfter().iterator().next();
        var original = chunk.getOrCreateHeightmapUnprimed(type);
        var observed = new Heightmap(chunk, type) {
            @Override
            public boolean update(int x, int y, int z, BlockState state) {
                effects.write(BlockPos.asLong(pos.getBlockX(x), y, pos.getBlockZ(z)), state);
                return super.update(x, y, z, state);
            }
        };
        observed.setRawData(chunk, type, original.getRawData());
        for (var entry : chunk.getHeightmaps()) {
            if (entry.getKey() == type) {
                entry.setValue(observed);
                break;
            }
        }

        var queues = chunk.getPostProcessing();
        for (int i = 0; i < queues.length; i++) {
            int sectionY = chunk.getSectionYFromSectionIndex(i);
            var originalQueue = queues[i];
            queues[i] = new ShortArrayList(originalQueue == null ? ShortLists.EMPTY_LIST : originalQueue) {
                @Override
                public boolean add(short offset) {
                    effects.mark(ProtoChunk.unpackOffsetCoordinates(offset, sectionY, pos).asLong());
                    return super.add(offset);
                }
            };
        }
    }

    void snapshot(SculkProbe.Fingerprint hash, int lowY, int highY) {
        snapshot(hash, lowY, highY, null);
    }

    Outcome finish(SculkProbe.Fingerprint hash) {
        var counts = new GrowthCounts();
        snapshot(hash, level.getMinY(), level.getMaxY(), counts);
        return new Outcome(counts.sculk, counts.veins, counts.wetVeins, counts.growths);
    }

    private void snapshot(SculkProbe.Fingerprint hash, int lowY, int highY, GrowthCounts finalCounts) {
        hash.add(lowY);
        hash.add(highY);
        for (int z = center.z() - RADIUS; z <= center.z() + RADIUS; z++) {
            for (int x = center.x() - RADIUS; x <= center.x() + RADIUS; x++) {
                var chunk = cells.get(x, z).chunk();
                hash.add(chunk.getPos().pack());
                for (int y = lowY; y <= highY; y++) {
                    var section = chunk.getSection(chunk.getSectionIndex(y));
                    var tally = finalCounts != null && !section.hasOnlyAir() ? finalCounts : null;
                    for (int localZ = 0; localZ < 16; localZ++) {
                        for (int localX = 0; localX < 16; localX++) {
                            // Inspect stored states, independent of any optimized WorldGenRegion read.
                            var state = section.getBlockState(localX, y & 15, localZ);
                            hash.add(Block.getId(state));
                            if (tally != null) tally.add(state);
                        }
                    }
                }
                if (finalCounts != null) hashChunkEffects(hash, chunk);
            }
        }
    }

    private void hashChunkEffects(SculkProbe.Fingerprint hash, ProtoChunk chunk) {
        var sections = chunk.getPostProcessing();
        hash.add(sections.length);
        for (var positions : sections) {
            hash.add(positions == null ? 0 : positions.size());
            if (positions != null) {
                for (int j = 0; j < positions.size(); j++) hash.add(positions.getShort(j));
            }
        }
        var ticks = chunk.getTicksForSerialization(0L);
        hash.add(ticks.blocks().size());
        for (var tick : ticks.blocks()) {
            hash.add(BuiltInRegistries.BLOCK.getId(tick.type()));
            hash.add(tick.pos().asLong());
            hash.add(tick.delay());
            hash.add(tick.priority().ordinal());
        }
        hash.add(ticks.fluids().size());
        for (var tick : ticks.fluids()) {
            hash.add(BuiltInRegistries.FLUID.getId(tick.type()));
            hash.add(tick.pos().asLong());
            hash.add(tick.delay());
            hash.add(tick.priority().ordinal());
        }
        var entities = chunk.getBlockEntitiesPos().stream().sorted().toList();
        hash.add(entities.size());
        for (var pos : entities) {
            hash.add(pos.asLong());
            var tag = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
            hash.add(tag == null ? "" : tag.toString());
        }
    }

    static final class Effects {
        private final SculkProbe.Fingerprint order = new SculkProbe.Fingerprint();
        int writes;

        void write(long pos, BlockState state) {
            order.add(0);
            order.add(pos);
            order.add(Block.getId(state));
            writes++;
        }

        void mark(long pos) {
            order.add(1);
            order.add(pos);
        }

        String hex() {
            return order.hex();
        }
    }

    record Outcome(int sculk, int veins, int wetVeins, int growths) {}
    private record Cell(ChunkHolder holder, ProtoChunk chunk) {}

    private static final class GrowthCounts {
        int sculk;
        int veins;
        int wetVeins;
        int growths;

        void add(BlockState state) {
            var block = state.getBlock();
            if (block == Blocks.SCULK) {
                sculk++;
            } else if (block == Blocks.SCULK_VEIN) {
                veins++;
                if (state.getValue(BlockStateProperties.WATERLOGGED)) wetVeins++;
            } else if (block == Blocks.SCULK_SENSOR || block == Blocks.SCULK_SHRIEKER) {
                growths++;
            }
        }
    }

    static final class Factory {
        final ServerLevel level;
        final PalettedContainerFactory palettes;
        final BiomeResolver biome;
        final Method completeFuture;
        final ChunkHolder.LevelChangeListener levelChanges;

        Factory(ServerLevel level) throws ReflectiveOperationException {
            this.level = level;
            this.palettes = PalettedContainerFactory.create(level.registryAccess());
            var deepDark = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.DEEP_DARK);
            this.biome = (x, y, z) -> deepDark;
            this.completeFuture = GenerationChunkHolder.class.getDeclaredMethod("completeFuture", ChunkStatus.class,
                    ChunkAccess.class);
            completeFuture.setAccessible(true);
            var dispatcher = ChunkMap.class.getDeclaredField("worldgenTaskDispatcher");
            dispatcher.setAccessible(true);
            this.levelChanges = (ChunkHolder.LevelChangeListener) dispatcher.get(level.getChunkSource().chunkMap);
        }

        SculkFixture at(int x, int z) {
            return new SculkFixture(this, new ChunkPos(x, z));
        }
    }
}
