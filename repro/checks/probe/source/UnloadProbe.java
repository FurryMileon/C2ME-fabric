package audit.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
abstract class UnloadProbe {
    @Unique private final ItemEntity[] probes = new ItemEntity[96];
    @Unique private int phase;

    @Inject(method="tick",at=@At("RETURN"))
    private void advance(BooleanSupplier running, CallbackInfo ci) throws Exception {
        ServerLevel world = (ServerLevel)(Object)this;
        if (world.dimension()!=Level.OVERWORLD || phase == 3) return;
        var manager=world.getEntityManager();
        if (phase==0) {
            if (!Files.exists(Path.of("go"))) return;
            for (int i=0; i<probes.length; ++i) {
                int x = 27000+i;
                ChunkPos pos = new ChunkPos(x, 24000);
                if (manager.areEntitiesLoaded(pos.pack())) throw new AssertionError("Test requires cold reads");
                manager.updateChunkStatus(pos, Visibility.TRACKED);
                ItemEntity e = new ItemEntity(world,x*16+8,64,24000*16+8,new ItemStack(Items.PAPER,7));
                if (!manager.addNewEntity(e)) throw new AssertionError("missing entity");
                probes[i]=e;
                manager.updateChunkStatus(pos,Visibility.HIDDEN);
            }
            // Split the tick after processPendingLoads. A read callback can now queue a result,
            // but the main thread cannot have consumed it before processUnloads.
            var drain=PersistentEntitySectionManager.class.getDeclaredMethod("processUnloads");
            drain.setAccessible(true);
            drain.invoke(manager);
            for(int i=64;i<96;i++) manager.updateChunkStatus(probes[i].chunkPosition(),Visibility.TRACKED);
            phase=1;
        } else if (phase==1) {
            for (var e:probes) if (!e.isRemoved() && !manager.areEntitiesLoaded(e.chunkPosition().pack())) return;
            int hidden=0, retained=0, active=0;
            for(int i=0;i<96;i++) {
                var e=probes[i];
                if (i<64) {
                    if (manager.isLoaded(e.getUUID())) retained++;
                    if (manager.areEntitiesLoaded(e.chunkPosition().pack())) hidden++;
                } else if (manager.isLoaded(e.getUUID()) && !e.isRemoved()) active++;
            }
            Files.writeString(Path.of("unload.txt"),hidden+" "+retained+" "+active+"\n");
            for(int i=0;i<64;i++) manager.updateChunkStatus(probes[i].chunkPosition(),Visibility.TRACKED);
            phase=2;
        } else {
            int matched=0;
            for (var e:probes) {
                if (!manager.areEntitiesLoaded(e.chunkPosition().pack())) return;
                if (world.getEntity(e.getUUID()) instanceof ItemEntity item && item.getItem().is(Items.PAPER) && item.getItem().getCount()==7) matched++;
            }
            Files.writeString(Path.of("restored.txt"),matched+"\n");
            for(var e:probes) manager.updateChunkStatus(e.chunkPosition(),Visibility.HIDDEN);
            phase=3;
        }
    }
}
