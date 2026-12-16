// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.singleore.mixin;

import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BulkSectionAccess.class, remap = false)
public abstract class MixinBulkSectionAccess {
    @Shadow @Final @Mutable private Long2ObjectMap<LevelChunkSection> acquiredSections;
    @Shadow private LevelChunkSection lastSection;
    @Shadow private long lastSectionKey;
    @Unique private boolean c2me$openingFirstSection;
    @Unique private static final boolean c2me$plainAccess = RegionView.unmodified(BulkSectionAccess.class);

    @WrapOperation(method = "<init>(Lnet/minecraft/world/level/LevelAccessor;)V",
            at = @At(value = "NEW", target = "()Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;"),
            require = 1, allow = 1)
    private Long2ObjectOpenHashMap<LevelChunkSection> c2me$deferSectionMap(
            Operation<Long2ObjectOpenHashMap<LevelChunkSection>> original) {
        // OreFeature is the only vanilla caller. Leave subclass construction alone.
        return c2me$plainAccess && ((Object) this).getClass() == BulkSectionAccess.class ? null : original.call();
    }

    @WrapOperation(method = "getSection", at = @At(value = "INVOKE", target =
            "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;computeIfAbsent(JLit/unimi/dsi/fastutil/longs/Long2ObjectFunction;)Ljava/lang/Object;"),
            require = 1, allow = 1)
    private Object c2me$trackSection(Long2ObjectMap<LevelChunkSection> sections, long key,
                                    Long2ObjectFunction<LevelChunkSection> acquire, Operation<Object> original) {
        if (sections != null) return original.call(sections, key, acquire);
        if (this.lastSection != null || this.c2me$openingFirstSection) {
            // Use vanilla's capacity and insert the inline entry first to preserve release order.
            sections = new Long2ObjectOpenHashMap<>();
            if (this.lastSection != null) sections.put(this.lastSectionKey, this.lastSection);
            this.acquiredSections = sections;
            return original.call(sections, key, acquire);
        }

        this.c2me$openingFirstSection = true;
        try {
            // Vanilla records the returned section in its last-section cache only after acquire succeeds.
            LevelChunkSection section = acquire.get(key);
            // If acquisition reentered this access, the inline slot now belongs to the table.
            if (this.acquiredSections != null) this.acquiredSections.put(key, section);
            return section;
        } finally {
            this.c2me$openingFirstSection = false;
        }
    }

    @ModifyExpressionValue(method = "close()V", at = @At(value = "FIELD", target =
            "Lnet/minecraft/world/level/chunk/BulkSectionAccess;acquiredSections:Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;"),
            require = 1, allow = 1)
    private Long2ObjectMap<LevelChunkSection> c2me$releaseInlineSection(Long2ObjectMap<LevelChunkSection> sections) {
        if (sections != null) return sections;
        if (this.lastSection != null) this.lastSection.release();
        // Like vanilla, close releases entries without clearing the cache.
        return Long2ObjectMaps.emptyMap();
    }
}
