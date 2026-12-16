package comparison;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.util.HexFormat;
import net.minecraft.world.level.block.Block;

/** Correctness only: drive the actual chunk generator through FEATURES in a known order. */
@Mixin(MinecraftServer.class)
abstract class Ordered {
    @Unique private boolean started;
    @Inject(method="tickChildren", at=@At("HEAD"))
    private void generateOrdered(BooleanSupplier more, CallbackInfo ci) throws Exception {
        Path signal=Path.of("ordered.start");
        if(started || !Files.exists(signal))return;
        ServerLevel level=((MinecraftServer)(Object)this).overworld();
        started=true;
        String[] args=Files.readString(signal).split(",");
        int edge=Integer.parseInt(args[0]),width=Integer.parseInt(args[1]),count=Integer.parseInt(args[3]);
        int x0=Integer.parseInt(args[6]),z0=Integer.parseInt(args[7]);
        int nx=edge*Math.min(width,count),nz=edge*((count+width-1)/width);
        var source=level.getChunkSource();
        if ("1".equals(System.getenv("V7_SITES"))) {
            var sites = new StringBuilder();
            int[][] origins = {{1500,224},{-812,311},{-119,-1092},{812,-654},{16,5},{-7777,4387}};
            var registry = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
            var ids = ByteBuffer.allocate(4096 * 8);
            var hash = MessageDigest.getInstance("SHA-256");
            boolean pin = "1".equals(System.getenv("HOLD_SITES"));
            int replaced = 0;
            int visited = 0;
            for (int[] at : origins) {
                if ("1".equals(System.getenv("LICHEN_SITE_ONLY")) && at[0] != -7777) continue;
                var seen = new net.minecraft.world.level.chunk.ChunkAccess[81];
                for (int dz=-1;dz<=7;dz++) for (int dx=-1;dx<=7;dx++) {
                    var requested = source.getChunk(at[0]+dx,at[1]+dz,ChunkStatus.FEATURES,true);
                    if (requested == null) throw new AssertionError("Site missing");
                    seen[(dz+1)*9+dx+1] = requested;
                    if (pin) source.addTicket(new net.minecraft.server.level.Ticket(net.minecraft.server.level.TicketType.DRAGON,
                            net.minecraft.server.level.ChunkLevel.byStatus(ChunkStatus.FEATURES)), requested.getPos());
                }
                for (int dz=0;dz<7;dz++) for (int dx=0;dx<7;dx++) {
                    var c=source.getChunk(at[0]+dx,at[1]+dz,ChunkStatus.FEATURES,true);
                    visited++;
                    if (c != seen[(dz+1)*9+dx+1]) replaced++;
                    for (var section:c.getSections()) {
                        ids.clear();
                        for (int y=0;y<16;y++) for (int z=0;z<16;z++) for (int x=0;x<16;x++) {
                            ids.putInt(Block.getId(section.getBlockState(x,y,z)));
                            ids.putInt(registry.getId(section.getBiome(x,y,z).value()));
                        }
                        hash.update(ids.array());
                    }
                    sites.append(at[0]+dx).append('\t').append(at[1]+dz).append('\t')
                         .append(HexFormat.of().formatHex(hash.digest())).append('\n');
                }
            }
            Files.writeString(Path.of("sites.tsv"),sites);
            System.out.println("SITE_OBSERVATION held=" + pin + " visited=" + visited + " changedInstance=" + replaced);
        }
        for(int x=x0-1;x<=x0+nx;x++)for(int z=z0-1;z<=z0+nz;z++) {
            if (source.getChunk(x,z,ChunkStatus.FEATURES,true)==null) throw new AssertionError("Missing FEATURES");
        }
        var digest=MessageDigest.getInstance("SHA-256");
        var block=ByteBuffer.allocate(4096*4);
        var result=new StringBuilder();
        for(int x=x0;x<x0+nx;x++)for(int z=z0;z<z0+nz;z++) {
            var chunk=source.getChunk(x,z,ChunkStatus.FEATURES,true);
            for(var section:chunk.getSections()) {
                block.clear();
                for(int by=0;by<16;by++)for(int bz=0;bz<16;bz++)for(int bx=0;bx<16;bx++)
                    block.putInt(Block.getId(section.getBlockState(bx,by,bz)));
                digest.update(block.array());
            }
            result.append(x).append('\t').append(z).append('\t').append(HexFormat.of().formatHex(digest.digest())).append('\n');
        }
        Files.writeString(Path.of("features.tsv"),result);
        Files.move(signal,Path.of("bench.start"));
    }
}
