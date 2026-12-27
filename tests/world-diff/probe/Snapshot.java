// SPDX-License-Identifier: LGPL-3.0-only
package worlddiff;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Same-tick snapshots; never compare a decorated chunk against a different neighbour visitation order. */
public final class Snapshot {
    private final ServerLevel world;
    private final StringBuilder report = new StringBuilder();
    private final MessageDigest hash;
    private final ByteBuffer buffer = ByteBuffer.allocate(4096 * Integer.BYTES);
    private static final HexFormat HEX = HexFormat.of();

    public Snapshot(ServerLevel world) throws Exception {
        this.world = world;
        this.hash = MessageDigest.getInstance("SHA-256");
    }

    public StringBuilder capture(int x, int z, int edge, boolean light, boolean requireGold) {
        report.append(world.getSeed()).append(' ').append(world.getMinY()).append(' ')
                .append(world.getHeight()).append(' ').append(world.dimensionType().hasSkyLight()).append('\n');
        var source = world.getChunkSource();
        boolean foundGold = false;
        for (var stage : new ChunkStatus[]{ChunkStatus.TERRAIN, ChunkStatus.FEATURES, ChunkStatus.FULL}) {
            // The measured columns need a ring of lit neighbours, plus a further ring of ordered features.
            int pad = (stage == ChunkStatus.FULL ? 0 : 1) + (light ? 1 : 0);
            for (int i = -pad; i < edge + pad; i++) for (int j = -pad; j < edge + pad; j++) {
                source.getChunk(x + i, z + j, stage, true);
            }
            for (int i = 0; i < edge; i++) for (int j = 0; j < edge; j++) {
                var chunk = source.getChunk(x + i, z + j, stage, true);
                if (!chunk.getPersistedStatus().isOrAfter(stage)) throw new AssertionError(chunk.getPos());
                report.append(stage).append(' ').append(x + i).append(' ').append(z + j).append(' ');
                record(chunk, light && stage == ChunkStatus.FULL);
                if (requireGold && !foundGold) {
                    for (var section : chunk.getSections()) {
                        if (section.maybeHas(state -> state.is(Blocks.GOLD_BLOCK))) foundGold = true;
                    }
                }
            }
        }
        if (requireGold && !foundGold) throw new AssertionError("datapack did not place gold blocks");
        return report;
    }

    private void record(ChunkAccess chunk, boolean light) {
        var trees = world.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        var structures = new TreeMap<String, String>();
        for (var start : chunk.getAllStarts().entrySet()) {
            var pieces = new StringBuilder();
            for (var piece : start.getValue().getPieces()) pieces.append(piece.getBoundingBox()).append(';');
            structures.put(trees.getKey(start.getKey()).toString(), pieces.toString());
        }
        for (var ref : chunk.getAllReferences().entrySet()) {
            long[] positions = ref.getValue().toLongArray();
            Arrays.sort(positions);
            structures.put("ref:" + trees.getKey(ref.getKey()), Arrays.toString(positions));
        }
        var heights = new TreeMap<String, String>();
        for (var h : chunk.getHeightmaps()) heights.put(h.getKey().name(), Arrays.toString(h.getValue().getRawData()));
        if (heights.isEmpty()) throw new AssertionError("missing heightmaps at " + chunk.getPos());
        var entities = chunk.getBlockEntitiesPos().stream().mapToLong(BlockPos::asLong).sorted().toArray();
        report.append("old=").append(chunk.isOldNoiseGeneration()).append(" structures=").append(structures)
                .append(" entities=").append(Arrays.toString(entities))
                .append(" heights=").append(HEX.formatHex(hash.digest(heights.toString().getBytes(StandardCharsets.UTF_8))))
                .append(" post=").append(HEX.formatHex(hash.digest(Arrays.toString(chunk.getPostProcessing()).getBytes(StandardCharsets.UTF_8))));
        var biomes = world.registryAccess().lookupOrThrow(Registries.BIOME);
        int sectionY = chunk.getMinSectionY();
        for (var section : chunk.getSections()) {
            buffer.clear();
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                buffer.putInt(Block.getId(section.getBlockState(x, y, z)));
            }
            digest("blocks", sectionY);
            buffer.clear();
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                buffer.putInt(biomes.getId(section.getBiome(x, y, z).value()));
            }
            digest("biomes", sectionY++);
        }
        if (light) {
            if (!chunk.isLightCorrect()) throw new AssertionError("unfinished lighting at " + chunk.getPos());
            collectLight(chunk, LightLayer.BLOCK, "blockLight");
            collectLight(chunk, LightLayer.SKY, "skyLight");
        }
        report.append('\n');
    }

    private void digest(String channel, int sectionY) {
        hash.update(buffer.array(), 0, buffer.position());
        report.append(' ').append(channel).append('[').append(sectionY).append("]=").append(HEX.formatHex(hash.digest()));
    }

    private void collectLight(ChunkAccess chunk, LightLayer layer, String channel) {
        // Public values include implicit skylight in sections without an allocated nibble array.
        var listener = world.getChunkSource().getLightEngine().getLayerListener(layer);
        var cursor = new BlockPos.MutableBlockPos();
        int west = chunk.getPos().x() << 4, north = chunk.getPos().z() << 4;
        for (int i = 0; i < chunk.getSections().length; i++) {
            int sy = chunk.getMinSectionY() + i;
            buffer.clear();
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                cursor.set(west + x, (sy << 4) + y, north + z);
                buffer.put((byte) listener.getLightValue(cursor));
            }
            digest(channel, sy);
        }
    }
}
