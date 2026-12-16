import jdk.jfr.consumer.*;
import java.io.*;
import java.nio.file.*;
import java.util.zip.GZIPOutputStream;

/** Export the measurement interval only. Never combine different event populations. */
public class Samples {
    public static void main(String[] args) throws IOException {
        for (String arg : args) {
            Path in = Path.of(arg);
            try (var f = new RecordingFile(in); var out = new BufferedWriter(new OutputStreamWriter(
                    new GZIPOutputStream(Files.newOutputStream(in.resolveSibling("samples.tsv.gz")))))) {
                while (f.hasMoreEvents()) {
                    var e = f.readEvent();
                    String type = e.getEventType().getName();
                    if (type.equals("jdk.CPUTimeSamplesLost") || type.equals("jdk.DataLoss")) System.err.println(e);
                    if (!type.equals("jdk.CPUTimeSample") && !type.equals("jdk.ExecutionSample") && !type.equals("jdk.ObjectAllocationSample")) continue;
                    var trace = e.getStackTrace();
                    var thread = e.hasField("sampledThread") ? e.getThread("sampledThread") : e.getThread();
                    String name = thread == null ? "?" : thread.getJavaName();
                    StringBuilder b = new StringBuilder(type).append('\t').append(name).append('\t');
                    long weight = e.hasField("samplingPeriod") ? e.getDuration("samplingPeriod").toNanos() : e.hasField("weight") ? e.getLong("weight") : 1;
                    b.append(weight).append('\t').append(trace != null && trace.isTruncated() ? 'T' : '-');
                    if (e.hasField("biased") && e.getBoolean("biased")) b.append('B');
                    if (trace == null || trace.getFrames().isEmpty() || (e.hasField("failed") && e.getBoolean("failed"))) b.append('F');
                    else for (var fr : trace.getFrames()) {
                        var method = fr.getMethod();
                        if (method == null) continue;
                        var owner = method.getType().getName();
                        int from = owner.lastIndexOf('.') + 1;
                        int to = owner.indexOf('/', from);
                        b.append('\t').append(owner, from, to == -1 ? owner.length() : to).append('.').append(method.getName());
                    }
                    out.write(b.toString());out.newLine();
                }
            }
        }
    }
}
