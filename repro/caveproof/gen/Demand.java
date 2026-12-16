package gen.measure;

public final class Demand {
    public static volatile Thread driver;
    public static long samples;
    public static long calls;
    public static volatile Thread blendDriver;
    public static long denseSamples,maskedSamples,skipped;
    private Demand() {}
}
