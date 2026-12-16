package gen.cover;
import java.util.concurrent.atomic.LongAdder;
public final class Coverage {
    public static final LongAdder support=new LongAdder(), fallback=new LongAdder(), grid=new LongAdder(), empty=new LongAdder(),
                bytes=new LongAdder(), bits=new LongAdder(), reload=new LongAdder();
    private static final java.util.concurrent.atomic.AtomicBoolean FIRST = new java.util.concurrent.atomic.AtomicBoolean();
    public static void describe(Object out, Object v, Object box, Object pieces, Object junctions) {
        if (!FIRST.compareAndSet(false,true)) return;
        System.out.println("SUPPORT_INPUT "+out.getClass()+" "+v+" "+box+" "+pieces.getClass()+" "+junctions.getClass());
        for (var type : new Class<?>[]{net.minecraft.world.level.levelgen.Beardifier.class,
                net.minecraft.world.level.levelgen.structure.BoundingBox.class, net.minecraft.world.level.levelgen.structure.pools.JigsawJunction.class}) {
            for (var method : type.getDeclaredMethods()) {
                var origin = method.getDeclaredAnnotation(org.spongepowered.asm.mixin.transformer.meta.MixinMerged.class);
                if (origin != null) System.out.println("SUPPORT_MIXIN " + type.getSimpleName()+" "+method.getName()+" "+origin.mixin());
            }
        }
    }
    private static boolean reported;
    public static void tick() {
        if (reported || !java.nio.file.Files.exists(java.nio.file.Path.of("interval.end"))) return;
        reported=true;
        try {
            var flag = net.minecraft.server.level.WorldGenRegion.class.getDeclaredField("c2me$inlineCenter");
            flag.setAccessible(true);
            System.out.println("READ_ZONE inline=" + flag.getBoolean(null));
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        System.out.println("COVERAGE support="+support+" fallback="+fallback+" grids="+grid+
                " empty="+empty+" payload="+bytes+" candidates="+bits+" replays="+reload);
    }
}
