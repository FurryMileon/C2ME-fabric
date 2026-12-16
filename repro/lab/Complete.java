package comparison;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Extra post-generation signatures only on separate complete-world checks, outside any timer. */
@Mixin(MinecraftServer.class)
abstract class Complete {
    @Unique private boolean recorded;

    @Inject(method="tickChildren",at=@At("HEAD"))
    private void compareWorld(BooleanSupplier more, CallbackInfo ci) throws Exception {
        if(recorded || !Files.exists(Path.of("interval.end")))return;
        ServerLevel level=((MinecraftServer)(Object)this).overworld();
        recorded=true;
        String[] args=Files.readString(Path.of("bench.start")).split(",");
        int edge=Integer.parseInt(args[0]),width=Integer.parseInt(args[1]),count=Integer.parseInt(args[3]);
        if ("1".equals(System.getenv("GEN_RELOAD"))) {
            var pos = new net.minecraft.core.BlockPos(Integer.parseInt(args[6])*16+1, 314, Integer.parseInt(args[7])*16+1);
            if (!Files.exists(Path.of("reload.marker"))) {
                if (!level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState()))
                    throw new AssertionError("Could not place reload marker");
                var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(pos);
                chest.setItem(7, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD, 37));
                chest.setChanged();
                Files.createFile(Path.of("reload.marker"));
            } else {
                var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(pos);
                if (chest == null || !chest.getItem(7).is(net.minecraft.world.item.Items.AMETHYST_SHARD)
                        || chest.getItem(7).getCount() != 37) throw new AssertionError("Missing or altered saved chest");
                Files.createFile(Path.of("reload.ok"));
            }
        }
        var defs=level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        var rows=new StringBuilder("x\tz\tstructures\theights\tblockEntities\tpostprocessing\tblocks\n");
        ByteBuffer word=ByteBuffer.allocate(8);
        var sha=MessageDigest.getInstance("SHA-256");
        for(int i=0;i<count;i++)for(int dx=0;dx<edge;dx++)for(int dz=0;dz<edge;dz++) {
            int x=Integer.parseInt(args[6])+edge*(i%width)+dx;
            int z=Integer.parseInt(args[7])+edge*(i/width)+dz;
            LevelChunk chunk=level.getChunkSource().getChunkNow(x,z);
            if(chunk==null || !level.areEntitiesLoaded(chunk.getPos().pack())) throw new AssertionError("chunk not ready");
            rows.append(x).append('\t').append(z).append('\t');
            var structures=new TreeMap<String,String>();
            for(var e:chunk.getAllStarts().entrySet()){
                StringBuilder value=new StringBuilder();
                for(var piece:e.getValue().getPieces())value.append(piece.getBoundingBox()).append(';');
                structures.put(defs.getKey(e.getKey()).toString(),value.toString());
            }
            for(var e:chunk.getAllReferences().entrySet()){
                long[] refs=e.getValue().toLongArray();java.util.Arrays.sort(refs);
                structures.put("ref:"+defs.getKey(e.getKey()),java.util.Arrays.toString(refs));
            }
            rows.append(HexFormat.of().formatHex(sha.digest(structures.toString().getBytes(StandardCharsets.UTF_8)))).append('\t');
            var heights=new TreeMap<String,long[]>();
            for(var e:chunk.getHeightmaps())heights.put(e.getKey().name(),e.getValue().getRawData());
            for(var e:heights.entrySet()){
                sha.update(e.getKey().getBytes(StandardCharsets.UTF_8));
                for(long l:e.getValue())sha.update(word.putLong(0,l).array());
            }
            rows.append(HexFormat.of().formatHex(sha.digest())).append('\t');
            long[] entities=chunk.getBlockEntitiesPos().stream().mapToLong(BlockPos::asLong).sorted().toArray();
            for(long l:entities)sha.update(word.putLong(0,l).array());
            rows.append(HexFormat.of().formatHex(sha.digest())).append('\t');
            int section=0;
            for(var list:chunk.getPostProcessing()) {
                sha.update(word.putLong(0,section++).array());
                if(list!=null)for(int idx=0;idx<list.size();idx++)sha.update(word.putLong(0,list.getShort(idx)).array());
            }
            rows.append(HexFormat.of().formatHex(sha.digest())).append('\t');
            var blocks=new TreeMap<Integer,Integer>();
            for(var s:chunk.getSections())for(int sy=0;sy<16;sy++)for(int sz=0;sz<16;sz++)for(int sx=0;sx<16;sx++) {
                int id=Block.getId(s.getBlockState(sx,sy,sz));
                blocks.merge(id,1,Integer::sum);
            }
            rows.append(HexFormat.of().formatHex(sha.digest(blocks.toString().getBytes(StandardCharsets.UTF_8)))).append('\n');
        }
        Files.writeString(Path.of("complete.tsv"),rows);
    }
}
