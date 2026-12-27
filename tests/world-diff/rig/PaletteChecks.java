// SPDX-License-Identifier: LGPL-3.0-only
package worlddiff;

import com.ishland.c2me.base.common.structs.PackedTicks;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.ContainerNbt;
import com.ishland.c2me.opts.worldgen.vanilla.common.terrain.SectionWrites;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** Run only on the candidate. The regular codec still uses Lithium's actual packer. */
public final class PaletteChecks {
    public static volatile boolean locked, written, packed;

    public static void check(ServerLevel level, boolean unknown) throws IOException {
        if (WorldgenMixins.unmodified(PalettedContainer.class, "lock", "unlock") == unknown
                || SectionWrites.SUPPORTED == unknown) throw new AssertionError("incorrect foreign guard decision");
        var factory = PalettedContainerFactory.create(level.registryAccess());
        var codec = factory.blockStatesContainerCodec();
        var states = BuiltInRegistries.BLOCK.stream().map(Block::defaultBlockState).limit(64).toList();
        for (int size : new int[]{1, 2, 5, 16, 17, 32, 33, 64}) {
            var blocks = new PalettedContainer<>(states.getFirst(), factory.blockStatesStrategy(),
                    Integer.SIZE - Integer.numberOfLeadingZeros(size - 1));
            // Keep id 0 in use but put it last in scan order. Then remove an id to force compaction.
            for (int i = 1; i < size; i++) blocks.setUnchecked((i - 1) & 15, 0, (i - 1) >> 4, states.get(i));
            for (int pass = 0; pass < 2; pass++) {
                var expected = codec.encodeStart(NbtOps.INSTANCE, blocks).getOrThrow();
                var actual = ContainerNbt.encode(factory, codec, blocks);
                if (unknown ? actual != null : !expected.equals(actual))
                    throw new AssertionError("palette " + size + " pass " + pass + ": " + expected + " vs " + actual);
                blocks.setUnchecked(0, 0, 0, states.getFirst());
            }
        }
        var section = new LevelChunkSection(factory);
        section.setBlockState(0, 0, 0, states.get(1));
        if (unknown && !(locked && written && packed)) throw new AssertionError("foreign code not reached");

        var entry = new PackedTicks.Entry(StringTag.valueOf("minecraft:water"), -16, 123, 32, 3, -1);
        var tags = new ListTag();
        tags.add(entry.tag());
        var expanded = new ByteArrayOutputStream();
        tags.write(new DataOutputStream(expanded));
        var packed = new ByteArrayOutputStream();
        if (!new PackedTicks(new PackedTicks.Entry[]{entry}).writeIfPacked(new DataOutputStream(packed))
                || !Arrays.equals(expanded.toByteArray(), packed.toByteArray())) throw new AssertionError("tick bytes differ");
        System.out.println("PALETTE-OK foreign=" + unknown);
    }
}
