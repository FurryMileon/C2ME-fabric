package checks;

import com.ishland.c2me.rewrites.chunk_serializer.common.NbtWriter;
import com.ishland.c2me.rewrites.chunk_serializer.common.ChunkDataSerializer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.RetroGen;
import net.minecraft.nbt.*;
import java.io.*;
import java.util.Arrays;

final class FormatProof {
    static void check(ServerLevel level,StringBuilder out)throws Exception{
        var p="\u0800".repeat(21845);
        var buf=new ByteArrayOutputStream();new DataOutputStream(buf).writeUTF(p);
        out.append("\nmaxUtf=").append(Arrays.equals(buf.toByteArray(),NbtWriter.getStringBytes(p)));
        out.append("\noverflowUtf=");
        try{out.append(Arrays.toString(NbtWriter.getStringBytes(p+"x")));}catch(RuntimeException e){out.append(e.getClass().getSimpleName());}
        if(!java.nio.file.Files.exists(java.nio.file.Path.of("fast-nbt")))return;
        CompoundTag retro=new CompoundTag();retro.putString("target_status","minecraft:full");
        var list=new ListTag();list.add(StringTag.valueOf("minecraft:features"));
        retro.put("statuses_to_rerun",list);retro.putBoolean("has_below_zero_retrogen",true);retro.putLongArray("missing_bedrock",new long[]{1027,2});
        var rg=RetroGen.CODEC.parse(NbtOps.INSTANCE,retro).getOrThrow();
        var source=SerializableChunkData.copyOf(level,level.getChunk(512,1));
        var sample=new SerializableChunkData(source.containerFactory(),source.chunkPos(),source.minSectionY(),source.lastUpdateTime(),source.inhabitedTime(),source.chunkStatus(),source.blendingData(),rg,source.upgradeData(),source.heightmaps(),source.packedTicks(),source.postProcessingSections(),source.lightCorrect(),source.sectionData(),source.noiseBiomeChunk(),source.entities(),source.blockEntities(),source.structureData());
        var w=new NbtWriter();try{
            w.start((byte)10);ChunkDataSerializer.write(sample,w);w.finishCompound();
            CompoundTag encoded=NbtIo.read(new DataInputStream(new ByteArrayInputStream(w.toByteArray())));
            out.append("\nretro=").append(encoded.get("retrogen")).append("\nsameRetro=").append(sample.write().get("retrogen").equals(encoded.get("retrogen")));
            out.append("\ndecoded=").append(RetroGen.CODEC.parse(NbtOps.INSTANCE,encoded.get("retrogen")).isSuccess());
        }finally{w.release();}
    }
}
