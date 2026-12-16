package gen.nativetest;

import gen.nativeutil.NativeProof;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Each wrapper has one normal return after its downcall; failures throw instead.
@Pseudo
@Mixin(targets = "com.ishland.c2me.opts.natives_math.common.Bindings", remap = false)
abstract class BindingsMixin {
    @Inject(method = "c2me_natives_noise_perlin_sample_base_area"
            + "(Ljava/lang/foreign/MemorySegment;DDDLjava/lang/foreign/MemorySegment;IIIIIIIIIDDF)V",
            at = @At("RETURN"), require = 1, allow = 1)
    private static void nativeproof$base(CallbackInfo ci) {
        NativeProof.record(NativeProof.BASE_AREA);
    }

    @Inject(method = "c2me_natives_noise_perlin_sample_legacy_area"
            + "(Ljava/lang/foreign/MemorySegment;DDDDLjava/lang/foreign/MemorySegment;IIIIIIIIIDDF)V",
            at = @At("RETURN"), require = 1, allow = 1)
    private static void nativeproof$legacy(CallbackInfo ci) {
        NativeProof.record(NativeProof.LEGACY_AREA);
    }

    @Inject(method = "c2me_natives_noise_perlin_sample_shifted_base_area"
            + "(Ljava/lang/foreign/MemorySegment;DDDLjava/lang/foreign/MemorySegment;IIIIIIIIIDD"
            + "Ljava/lang/foreign/MemorySegment;Ljava/lang/foreign/MemorySegment;Ljava/lang/foreign/MemorySegment;DDF)V",
            at = @At("RETURN"), require = 1, allow = 1)
    private static void nativeproof$shiftedBase(CallbackInfo ci) {
        NativeProof.record(NativeProof.SHIFTED_BASE_AREA);
    }

    @Inject(method = "c2me_natives_noise_perlin_sample_shifted_legacy_area"
            + "(Ljava/lang/foreign/MemorySegment;DDDDLjava/lang/foreign/MemorySegment;IIIIIIIIIDD"
            + "Ljava/lang/foreign/MemorySegment;Ljava/lang/foreign/MemorySegment;Ljava/lang/foreign/MemorySegment;DDF)V",
            at = @At("RETURN"), require = 1, allow = 1)
    private static void nativeproof$shiftedLegacy(CallbackInfo ci) {
        NativeProof.record(NativeProof.SHIFTED_LEGACY_AREA);
    }
}
