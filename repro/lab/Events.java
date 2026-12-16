package coverage;

import java.util.concurrent.atomic.LongAdder;

public final class Events {
    private static final String[] NAMES = {"lichen", "verticalScan", "occlusion", "dungeon", "strata", "depth", "oneSection", "deadRule", "pairedMiss",
            "windowRead", "heightMiss", "oreLease", "allRims", "plainRims", "crown", "vegetation",
            "disk", "springRejected", "nearby", "nibble", "quart", "dry", "geode", "activeRidge", "pairMatch"};
    private static final LongAdder[][] FACES = new LongAdder[2][16];
    private static final LongAdder[] COUNTS = new LongAdder[2*NAMES.length];
    static {
        for (int i=0;i<COUNTS.length;i++) COUNTS[i]=new LongAdder();
        for (var row : FACES) for (int i=0;i<row.length;i++) row[i] = new LongAdder();
    }
    public static void guard(boolean ok,String name) { if (!ok) System.out.println("PATH_REJECT " + name); }
    public static void ref(Object value,int id) { record(value==null?0:1,id); }
    public static void record(int value,int id) {
        if (id==12 || id==13) {
            if (value >= 0) {
                FACES[id-12][value].increment();
                COUNTS[2*id].add(25);
                COUNTS[2*id+1].add(25 - (5-Integer.bitCount(value&3))*(5-Integer.bitCount(value>>2)));
            }
            return;
        }
        if(id!=6 || value==0) COUNTS[2*id].increment();
        if(id==3 ? value>=0 : id==10 ? value==0 : value!=0) COUNTS[2*id+1].increment();
    }
    private static void checkAgent() {
        if (!Boolean.getBoolean("coverage.agent")) throw new IllegalStateException("Start with --coverage coverage.jar");
        String failure = System.getProperty("coverage.invalid");
        if (failure != null) throw new IllegalStateException("Coverage instrumentation failed: " + failure);
    }
    public static long[] blendMasks() {
        checkAgent();
        var result = new long[16];
        for (int i=0;i<16;++i) result[i] = FACES[0][i].sum() - FACES[1][i].sum();
        return result;
    }
    public static void finish() {
        checkAgent();
        for (int i=0;i<2;++i) System.out.println("PATH_PROOF masks" + i + " " + java.util.Arrays.toString(FACES[i]));
        for (int i=0;i<NAMES.length;i++) {
            System.out.println("PATH_PROOF "+NAMES[i]+" calls="+COUNTS[2*i].sum()+" hits="+COUNTS[2*i+1].sum());
            if (i == 9 || i == 15) System.out.println("PATH_UNAVAILABLE " + NAMES[i]);
            else if (!Boolean.getBoolean("coverage.woven." + i)) System.out.println("PATH_NOT_WOVEN " + NAMES[i]);
        }
    }
}
