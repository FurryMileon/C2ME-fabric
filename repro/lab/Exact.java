package gen;

import com.mojang.datafixers.util.Pair;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Random;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.minecraft.world.level.biome.Climate;

public class Exact implements DedicatedServerModInitializer {
    private static long count;
    private static MessageDigest digest;
    static void value(double x) { add(Double.doubleToRawLongBits(x)); }
    static void add(long x) {
        for(int b=0;b<8;b++) digest.update((byte)(x >>> (8*b)));
        count++;
    }
    static void finish(String label) {
        System.out.println("PROOFSUM " + label + " " + count + " " + HexFormat.of().formatHex(digest.digest()));
        count=0;
    }
    public void onInitializeServer() {
        try {
            digest=MessageDigest.getInstance("SHA-256");
            var left=new Climate.Parameter(0,5);
            var right=new Climate.Parameter(5,8);
            var s=new Climate.Parameter(0,0);
            var pair=new Climate.ParameterList<>(java.util.List.of(
                Pair.of(new Climate.ParameterPoint(left,s,s,s,s,s,0),1),
                Pair.of(new Climate.ParameterPoint(right,s,s,s,s,s,0),2)));
            for(int x:new int[]{3,4,5,6,5,4,3})add(pair.findValue(new Climate.TargetPoint(x,0,0,0,0,0)));
            finish("exclusive-endpoint");
            var rng=new Random(799119L);
            for(int n:new int[]{1,2,5,6,8,32,200,1000}) {
                var points=new ArrayList<Pair<Climate.ParameterPoint,Integer>>();
                for(int i=0;i<n;i++) {
                    var a=new Climate.Parameter[6];
                    for(int d=0;d<6;d++) {
                        long min=d==4? (i%4)*3900-2000 : rng.nextInt(12)*1000-6000;
                        a[d]=new Climate.Parameter(min,min+rng.nextInt(4)*1000);
                    }
                    var pt=new Climate.ParameterPoint(a[0],a[1],a[2],a[3],a[4],a[5],i%3*200);
                    points.add(Pair.of(i%7==4?points.get(i-1).getFirst():pt,i));
                }
                var tree=new Climate.ParameterList<>(points);
                for(int i=0;i<8192;i++) {
                    long x=switch(i%31) {case 1->Long.MAX_VALUE;case 2->Long.MIN_VALUE;case 3->-(1L<<29);case 4->(1L<<29)-1;default->rng.nextInt(17)*1000L-8000;};
                    var target=new Climate.TargetPoint(x,rng.nextInt(20)*1000L-10000,rng.nextInt(16001)-8000,rng.nextInt(5)*1000L-2000, (i/8)%97*170L-6200,rng.nextInt(121)*100L-6000);
                    add(tree.findValue(target));add(tree.findValueIndex(target));
                }
            }
            finish("climate-ties");
            VersionProof.run();
        } catch(Exception failure) { throw new AssertionError(failure); }
    }
}
