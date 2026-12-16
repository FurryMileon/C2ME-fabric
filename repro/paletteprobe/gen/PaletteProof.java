package gen.palettetest;

import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import java.util.function.BooleanSupplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class PaletteProof {
    @Unique private boolean palette$exercised;

    @Inject(method="tickChildren", at=@At("RETURN"))
    private void palette$test(BooleanSupplier running, CallbackInfo ci) throws Exception {
        if (palette$exercised) return;
        var level = ((MinecraftServer) (Object) this).overworld();
        palette$exercised = true;
        gen.paletteutil.DecodeProof.verify();
        var palettes = PalettedContainerFactory.create(level.registryAccess());
        Field[] counts = new Field[4];
        int j = 0;
        for (String id : new String[]{"nonEmptyBlockCount","fluidCount","tickingBlockCount","tickingFluidCount"}) {
            var f = LevelChunkSection.class.getDeclaredField(id);
            f.setAccessible(true);
            counts[j++] = f;
        }
        Block[] blocks = {Blocks.AIR,Blocks.WATER,Blocks.LAVA,Blocks.STONE,Blocks.DEEPSLATE,Blocks.GOLD_ORE,
                Blocks.GRASS_BLOCK,Blocks.REDSTONE_ORE,Blocks.OAK_LEAVES,Blocks.CAVE_AIR,Blocks.SAND,Blocks.SANDSTONE,
                Blocks.ICE,Blocks.OAK_LOG,Blocks.TUFF,Blocks.BEDROCK,Blocks.GRANITE,Blocks.CHEST,Blocks.PUMPKIN};
        var digest=MessageDigest.getInstance("SHA-256");
        var data=new FriendlyByteBuf(Unpooled.buffer());
        long n=0;
        try {
            for (int cap : new int[]{1,2,5,15,16,17,19}) for(boolean lock : new boolean[]{true,false}) {
                var section=new LevelChunkSection(palettes);
                var mirror=new BlockState[4096];
                java.util.Arrays.fill(mirror, Blocks.AIR.defaultBlockState());
                var rand=new Random(1229);
                if (!lock) section.acquire();
                try {
                    for(int i=0;i<12288;i++) {
                        int key=i<4096?i:rand.nextInt(4096);
                        int x=key&15,y=key>>>8,z=key>>>4&15;
                        var value=blocks[i<cap?i:rand.nextInt(cap)].defaultBlockState();
                        var old=section.setBlockState(x,y,z,value,lock);
                        if(old!=mirror[key] || section.getBlockState(x,y,z)!=value) throw new AssertionError("old/new mismatch "+key);
                        mirror[key]=value;
                        for(Field counter:counts)data.writeShort(counter.getShort(section));
                        n++;
                    }
                } finally { if (!lock) section.release(); }
                if (cap==17 && section.getStates().bitsPerEntry()!=5) throw new AssertionError("palette did not expand");
                for(int i=0;i<4096;++i)if(section.getBlockState(i&15,i>>>8,i>>>4&15)!=mirror[i])throw new AssertionError("neighbor changed");
                section.write(data);
                digest.update(data.array(),data.arrayOffset(),data.writerIndex());
                data.clear();
            }
        } finally { data.release(); }
        System.out.println("PALETTE_PROOF writes="+n+" sha256="+HexFormat.of().formatHex(digest.digest()));
    }
}
