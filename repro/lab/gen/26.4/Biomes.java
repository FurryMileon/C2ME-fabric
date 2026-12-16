package gen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunkSection;

final class Biomes {
    static final int EDGE=16, COUNT=4096;
    static void capture(net.minecraft.world.level.chunk.ChunkAccess chunk, int sectionY,
                        LevelChunkSection s, java.security.MessageDigest sha) {
        var raw=((net.minecraft.world.level.chunk.ProtoChunk)chunk).getNoiseBiomeChunk().getSection(sectionY);
        var labels=new java.util.IdentityHashMap<Holder<Biome>,byte[]>();
        for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)
            sha.update(labels.computeIfAbsent(raw.get(x,y,z),Biomes::tag));
        for(int y=0;y<EDGE;y++)for(int z=0;z<EDGE;z++)for(int x=0;x<EDGE;x++)
            sha.update(labels.computeIfAbsent(at(s,x,y,z),Biomes::tag));
    }
    private static byte[] tag(Holder<Biome> h) {
        return (h.unwrapKey().orElseThrow().identifier().toString()+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    static Holder<Biome> at(LevelChunkSection section, int x, int y, int z) {
        return section.getBiome(x, y, z);
    }
}
