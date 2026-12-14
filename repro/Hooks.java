package trail.hooks;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.core.BlockPos;
import java.util.function.BooleanSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import trail.Order;

@Mixin(ServerLevel.class)
abstract class LevelHooks {
    @Inject(method="tick", at=@At("HEAD"))
    private void begin(BooleanSupplier running,CallbackInfo ci) {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()==Level.OVERWORLD) { Order.world=level;Order.tick=level.getServer().getTickCount(); if(Order.tick%40==0)Order.dump(); }
    }
    @Inject(method="startTickingChunk",at=@At("HEAD"))
    private void ready(LevelChunk chunk, CallbackInfo ci) {
        if((Object)this==Order.world) Order.log(chunk.getPos(),"unpack-"+chunk.getFullStatus());
    }
    @Inject(method="tickBlock", at=@At("HEAD"))
    private void block(BlockPos pos,Block block, CallbackInfo ci) {
        if(block==Blocks.REPEATER) Order.log(new ChunkPos(pos.getX() >> 4,pos.getZ() >> 4),"repeater");
        if(block==Blocks.DROPPER || block==Blocks.REDSTONE_LAMP) Order.log(ChunkPos.containing(pos),block.toString());
    }
    @Inject(method="tickNonPassenger",at=@At("HEAD"))
    private void entity(Entity e, CallbackInfo ci) {
        if(e instanceof ThrownEnderpearl && e.tickCount==0)Order.log(e.chunkPosition(),"first-pearl");
    }
    @Inject(method="close",at=@At("HEAD"))
    private void dump(CallbackInfo ci) { Order.dump(); }
}
@Mixin(ChunkMap.class)
abstract class Chunks {
    @Inject(method="onFullChunkStatusChange",at=@At("RETURN"))
    private void change(ChunkPos pos,FullChunkStatus status,CallbackInfo ci) {Order.log(pos,status.name());}
}
@Mixin(PistonMovingBlockEntity.class)
abstract class Motion {
    @Inject(method="tick",at=@At("HEAD"))
    private static void piston(Level level,BlockPos pos,BlockState state,PistonMovingBlockEntity block,CallbackInfo ci){
        Order.log(ChunkPos.containing(pos),"piston-"+pos.getX()+"-"+block.getProgress(1.0f));
    }
}
@Mixin(ThrownEnderpearl.class)
abstract class Pearl {
    @Inject(method="onHit",at=@At("HEAD"))
    private void impact(CallbackInfo ci){Order.log(((ThrownEnderpearl)(Object)this).chunkPosition(),"hit");}
}
