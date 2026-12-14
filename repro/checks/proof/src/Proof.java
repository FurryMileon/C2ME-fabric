package checks;

import java.io.*;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.feature.stateproviders.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.*;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;

public class Proof {
    public static AtomicInteger writes = new AtomicInteger();
    static int phase;
    static String last="";
    static class Watch extends CompletableFuture<Integer>{
        static int calls;
        public boolean cancel(boolean flag){calls++;return super.cancel(flag);}
    }
    public static void tick(ServerLevel level)throws Exception{
        if (Files.exists(Path.of("test-rings"))) Rings.tick(level);
        if(Files.exists(Path.of("trace"))){
            BlockPos pos=new BlockPos(8200,81,24);
            var chunk=new ChunkPos(512,1);
            var full=level.getChunkSource().getChunkNow(512,1);
            String state="full="+(full!=null)+" loaded="+level.areEntitiesLoaded(chunk.pack())+" ticking="+level.isPositionEntityTicking(pos)+" ready="+level.isPositionTickingWithEntitiesLoaded(chunk.pack())+" cap="+(full==null?"-":full.getBlockState(pos).getOptionalValue(BlockStateProperties.OPEN));
            if(!state.equals(last)){
                System.out.println("PHASE "+level.getGameTime()+" "+state);
                last=state;
            }
        }
        if(phase==0 && Files.exists(Path.of("start-io"))){
            phase=3;
            Thread.startVirtualThread(()->{
                try{IOProof.run();}catch(Throwable e){try{StringWriter sw=new StringWriter();e.printStackTrace(new PrintWriter(sw));Files.writeString(Path.of("io-err"),sw.toString());}catch(IOException ex){throw new AssertionError(ex);}}
                try{Files.createFile(Path.of("io-done"));}catch(IOException ex){throw new AssertionError(ex);}
            });
        }
        if(phase==0&&Files.deleteIfExists(Path.of("begin"))){
            phase=1;
            var context=StructurePieceSerializationContext.fromLevel(level);
            Structure pyramid=level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(Identifier.parse("minecraft:desert_pyramid"));
            var pos=new ChunkPos(0,0);
            var piece=new DesertPyramidPiece(RandomSource.create(1),0,0);
            var start=new StructureStart(pyramid,pos,7,new PiecesContainer(List.of(piece)));
            var data=start.createTag(context,pos);
            StringBuilder out=new StringBuilder("ctor="+start.getReferences()+"\nserialized="+data.getIntOr("references",-1));
            data.putInt("references",7);
            var restored=StructureStart.load(context,data,3L,pyramid);
            out.append("\nreloaded=").append(restored.getReferences()).append("\ncanBeReferencedAgain=").append(restored.canBeReferenced());
            restored.setReferences(18);
            restored.addReference();
            out.append("\nupdated=").append(restored.getReferences());
            if(FabricLoader.getInstance().isModLoaded("c2me")){
                out.append("\nvolatile=").append(java.lang.reflect.Modifier.isVolatile(StructureStart.class.getDeclaredField("references").getModifiers()));
                java.util.stream.IntStream.range(0,60000).parallel().forEach(i->restored.addReference());
                out.append("\nconcurrent=").append(restored.getReferences());
                FormatProof.check(level,out);
            }
            for(int i:new int[]{5,4}){
                var provider=new RandomizedIntStateProvider(BlockStateProvider.holderOf(Blocks.SEA_PICKLE),"pickles",ConstantInt.of(i));
                out.append("\npickles").append(i).append('=');
                try {out.append(provider.getState(level,RandomSource.create(4),BlockPos.ZERO).getValue(BlockStateProperties.PICKLES));}
                catch(IllegalArgumentException ex){out.append(ex.getClass().getSimpleName());}
            }
            Watch a=new Watch(),b=new Watch(),c=new Watch();
            var all=Util.sequenceFailFastAndCancel(List.of(a,b,c));
            a.completeExceptionally(new IllegalStateException("expected"));
            out.append("\ncancelCalls=").append(Watch.calls).append("\ncancelled=").append(all.isCompletedExceptionally()&&b.isCancelled()&&c.isCancelled());
            BlockPos at=new BlockPos(8201,81,24);
            var chunk=level.getChunkAt(at);
            for(var d:net.minecraft.core.Direction.values()) if(d!=net.minecraft.core.Direction.UP)chunk.setBlockState(at.relative(d),Blocks.STONE.defaultBlockState(),16);
            chunk.setBlockState(at,Blocks.GLOW_LICHEN.defaultBlockState().setValue(BlockStateProperties.UP,true).setValue(BlockStateProperties.WATERLOGGED,true),16);
            ChunkAccess.getOrCreateOffsetList(chunk.getPostProcessing(),level.getSectionIndex(at.getY())).add(ProtoChunk.packOffsetCoordinates(at));
            chunk.markUnsaved();
            writes.set(0);
            Files.writeString(Path.of("observations"),out.toString());
        }else if(phase==1&&Files.deleteIfExists(Path.of("after-save"))){
            Files.writeString(Path.of("saves"),String.valueOf(writes.get())); phase=2;
        }
    }
}
