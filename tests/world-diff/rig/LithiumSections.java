// SPDX-License-Identifier: LGPL-3.0-only
package worlddiff;

import net.caffeinemc.mods.lithium.common.block.BlockStateFlags;
import net.caffeinemc.mods.lithium.common.world.section.LithiumSectionData;
import net.caffeinemc.mods.lithium.common.world.section.RandomTickingSectionDataHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/** Compare against Lithium's own recount on a separate section, before any getter can repair lazy data. */
public final class LithiumSections {
    private static final int X = 2560, Z = -2240, N = 3;
    private static final BlockPos CORNER = new BlockPos(X * 16 + 15, 287, Z * 16 + 15);
    private static final BlockPos CROP = CORNER.offset(1, 1, 1);
    private final Field counts = LithiumSectionData.SectionData.class.getDeclaredField("countsByFlag");
    private final StringBuilder report = new StringBuilder();
    private CompletableFuture<?> fence;
    private boolean done;

    public LithiumSections() throws ReflectiveOperationException {
        counts.setAccessible(true);
    }

    public void step(ServerLevel level) throws Exception {
        if (done) return;
        if (fence == null) {
            if (!Files.deleteIfExists(Path.of("capture"))) return;
            boolean reload = Files.exists(Path.of("reload"));
            if (Files.exists(Path.of("foreign"))) {
                PaletteChecks.check(level, true);
                Files.createFile(Path.of("result"));
                done = true;
                return;
            }
            if (!reload && Files.exists(Path.of("mod"))) PaletteChecks.check(level, false);
            if (!reload) report.append(new Snapshot(level).capture(X, Z, N, true, false));
            for (int x = X; x < X + N; x++) for (int z = Z; z < Z + N; z++) {
                level.getChunkSource().addTicketWithRadius(TicketType.DRAGON, new ChunkPos(x, z), 0);
                level.getChunk(x, z);
            }
            if (!reload) {
                check(level, "generated");
                level.setBlock(CORNER, Blocks.GLOWSTONE.defaultBlockState(), 2);
                level.setBlock(CROP, Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7), 2);
                check(level, "planted");
                var section = level.getChunkAt(CROP).getSection(level.getSectionIndex(CROP.getY()));
                var data = ((LithiumSectionData) section).lithium$getSectionDataDirect();
                if (data.getBlockCount(BlockStateFlags.RANDOM_TICKING.getIndex()) != 1) throw new AssertionError("tick count");
                RandomTickingSectionDataHelper.randomTickNthBlock(section, 0, data.getRandomTickableBlocksByY(),
                        level, CROP.getX(), CROP.getY(), CROP.getZ(), RandomSource.create(1L));
            }
            var work = new ArrayList<CompletableFuture<?>>();
            var light = level.getChunkSource().getLightEngine();
            for (int x = X; x < X + N; x++) for (int z = Z; z < Z + N; z++) work.add(light.waitForPendingTasks(x, z));
            light.tryScheduleUpdate();
            fence = CompletableFuture.allOf(work.toArray(CompletableFuture[]::new));
            return;
        }
        if (!fence.isDone()) return;
        fence.join();
        if (level.getBlockState(CROP).getValue(BlockStateProperties.MOISTURE) != 6) throw new AssertionError("missing farm tick");
        if (level.getBrightness(LightLayer.BLOCK, CORNER.above()) != 14) throw new AssertionError("border light");
        check(level, "edited");
        for (int dx = -14; dx <= 14; dx++) for (int dy = -14; dy <= 14; dy++) for (int dz = -14; dz <= 14; dz++) {
            var pos = CORNER.offset(dx, dy, dz);
            report.append(Integer.toHexString(level.getBrightness(LightLayer.BLOCK, pos)))
                    .append(Integer.toHexString(level.getBrightness(LightLayer.SKY, pos)));
        }
        Files.writeString(Path.of("result.tmp"), report);
        Files.move(Path.of("result.tmp"), Path.of("result"));
        done = true;
    }

    private void check(ServerLevel level, String phase) throws Exception {
        report.append(phase).append('\n');
        int checked = 0, ticking = 0;
        for (int x = X; x < X + N; x++) for (int z = Z; z < Z + N; z++) {
            for (LevelChunkSection section : level.getChunk(x, z).getSections()) {
                var actual = ((LithiumSectionData) section).lithium$getSectionDataDirect();
                var fresh = new LevelChunkSection(section.getStates(), section.getBiomes());
                var expected = ((LithiumSectionData) fresh).lithium$getSectionDataDirect();
                short[] flags = (short[]) counts.get(actual);
                var ticks = new byte[RandomTickingSectionDataHelper.BYTE_COUNT];
                RandomTickingSectionDataHelper.naiveInitializeData(section.getStates(), ticks);
                if (flags == null || !Arrays.equals(flags, (short[]) counts.get(expected))
                        || !Arrays.equals(ticks, actual.getRandomTickableBlocksByY())) {
                    throw new AssertionError(phase + " section " + checked + ": " + actual + " expected " + expected);
                }
                for (int i = 0; i < flags.length; i++) {
                    if (actual.maybeHasAnyBlock(i) != (flags[i] != 0) || actual.getBlockCount(i) != flags[i])
                        throw new AssertionError("count query disagrees for flag " + i);
                }
                ticking += flags[BlockStateFlags.RANDOM_TICKING.getIndex()];
                checked++;
                report.append(Arrays.toString(flags)).append(Arrays.toString(ticks)).append('\n');
            }
        }
        if (ticking == 0) throw new AssertionError("no ticking blocks");
        System.out.println("TRACKING-OK " + phase + " sections=" + checked + " tickable=" + ticking);
    }
}
