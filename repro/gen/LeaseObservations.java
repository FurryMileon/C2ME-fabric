package gen;

import java.util.*;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

/** Verification only; never registered in the timed runs. */
public final class LeaseObservations {
    private static final Set<DensityBuffer> seen=Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<DensityBuffer,Thread> live=new IdentityHashMap<>();
    private static int plain, borrowed, released, reused;
    private static String failure;
    public static synchronized void acquire(DensityBuffer b) {
        if(!(b instanceof ScopedDensityBuffer)){plain++;return;}
        if(live.put(b,Thread.currentThread())!=null)failure="simultaneously lent buffer";
        if(!seen.add(b))reused++;
        borrowed++;
    }
    public static synchronized void close(DensityBuffer b) {
        Thread owner=live.remove(b);
        if(owner!=null){
            released++;
            if(owner!=Thread.currentThread())failure="returned on a different thread";
        }
    }
    public static synchronized String summary(){
        if(failure!=null||plain+borrowed==0)throw new AssertionError("surface evidence: "+failure);
        // Some workers may still be generating neighbours outside the target rectangle at this instant.
        if(released+live.size()!=borrowed)throw new AssertionError("lost lease");
        return "surface prefill: plain="+plain+" pooled="+borrowed+" reused="+reused+" closed="+released+" in-flight="+live.size()+"\n";
    }
}
