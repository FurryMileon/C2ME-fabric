// SPDX-License-Identifier: LGPL-3.0-only
package worlddiff.hooks;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import worlddiff.PaletteChecks;

@Mixin(PalettedContainer.class)
abstract class ForeignPalette<T> {
    @WrapMethod(method = "acquire")
    private void worlddiff$observeLock(Operation<Void> original) {
        PaletteChecks.locked = true;
        original.call();
    }

    @WrapMethod(method = "pack")
    private PalettedContainerRO.PackedData<T> worlddiff$observePack(Strategy<T> strategy,
            Operation<PalettedContainerRO.PackedData<T>> original) {
        PaletteChecks.packed = true;
        return original.call(strategy);
    }
}

@Mixin(LevelChunkSection.class)
abstract class ForeignSection {
    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"))
    private void worlddiff$observeWrite(CallbackInfoReturnable<BlockState> ci) {
        PaletteChecks.written = true;
    }
}
