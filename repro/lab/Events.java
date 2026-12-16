package coverage;

import java.util.concurrent.atomic.LongAdder;

public final class Events {
    private static final String[] NAMES = {"lichen", "verticalScan", "occlusion", "dungeon", "strata", "depth", "oneSection", "deadRule", "pairedMiss",
            "windowRead", "heightMiss", "oreLease"};
    private static final LongAdder[] COUNTS = new LongAdder[2*NAMES.length];
    static {
        for (int i=0;i<COUNTS.length;i++) COUNTS[i]=new LongAdder();
    }
    public static void guard(boolean ok,String name) { if (!ok) System.out.println("PATH_REJECT " + name); }
    public static void ref(Object value,int id) { record(value==null?0:1,id); }
    public static void record(int value,int id) {
        if(id!=6 || value==0) COUNTS[2*id].increment();
        if(id==3 ? value>=0 : id==10 ? value==0 : value!=0) COUNTS[2*id+1].increment();
    }
    public static void finish() {
        for(int i=0;i<NAMES.length;i++)System.out.println("PATH_PROOF "+NAMES[i]+" calls="+COUNTS[2*i].sum()+" hits="+COUNTS[2*i+1].sum());
    }
}
