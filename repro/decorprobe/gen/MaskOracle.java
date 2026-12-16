package gen.decorprobe;

import java.util.IdentityHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Shadow-only classification: never substitute the real BiomeFilter result. */
final class MaskOracle {
    private static final LongAdder yes=new LongAdder(), no=new LongAdder(), mixed=new LongAdder(), other=new LongAdder();
    private final ChunkAccess chunk;
    private final IdentityHashMap<Holder<Biome>,Long> index = new IdentityHashMap<>();
    private final IdentityHashMap<PlacedFeature,Long> valid = new IdentityHashMap<>();
    private final long[] masks;
    MaskOracle(ChunkGenerator g, ChunkAccess chunk) {
        this.chunk=chunk;
        var all=g.getBiomeSource().possibleBiomes();
        if (all.size()>64) throw new AssertionError("not a single-word palette");
        for (var b:all) index.put(b,1L<<index.size());
        masks=new long[chunk.getSectionsCount()];
        for(int i=0;i<masks.length;i++) {
            int k=i;
            chunk.getSection(i).getBiomes().forEachInPalette(b -> masks[k] |= index.get(b));
        }
    }
    void check(ChunkGenerator g, PlacedFeature f, BlockPos pos, boolean actual) {
        var center=chunk.getPos();
        if ((pos.getX()>>4)!=center.x() || (pos.getZ()>>4)!=center.z()) { other.increment(); return; }
        long mask=masks[chunk.getSectionIndex(Math.clamp(pos.getY(),chunk.getMinY(),chunk.getMaxY()))];
        if (mask==0) throw new AssertionError("empty biome palette");
        long common=mask&valid.computeIfAbsent(f, feature -> {
            long bits=0;
            for(var e:index.entrySet())if(g.getBiomeGenerationSettings(e.getKey()).hasFeature(feature))bits|=e.getValue();
            return bits;
        });
        if (common!=0 && common!=mask) { mixed.increment(); return; }
        if (actual!=(common!=0)) throw new AssertionError("filter mask mismatch at "+pos);
        (actual?yes:no).increment();
    }
    static void report(){System.out.println("BIOME_MASK yes="+yes.sum()+" no="+no.sum()+" mixed="+mixed.sum()+" outside="+other.sum());}
}
