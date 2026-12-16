package gen.sectionutil;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.shorts.ShortList;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class SectionProof {
    // Don't mix into LevelChunkSection: that would deliberately disable the path under test.
    private static final VarHandle NONEMPTY = counter("nonEmptyBlockCount");
    private static final VarHandle FLUIDS = counter("fluidCount");
    private static final VarHandle TICK = counter("tickingBlockCount");
    private static final VarHandle TICK_FLUID = counter("tickingFluidCount");

    private static VarHandle counter(String name) {
        try {
            return MethodHandles.privateLookupIn(LevelChunkSection.class, MethodHandles.lookup())
                    .findVarHandle(LevelChunkSection.class, name, short.class);
        } catch (ReflectiveOperationException failure) { throw new ExceptionInInitializerError(failure); }
    }
    private static final Path BENCH_START = Path.of("bench.start");
    private static final String TARGETS = System.getenv("SECTION_PROOF_TARGETS");
    private static final ResourceKey<Level> DIMENSION = switch (System.getenv().getOrDefault("GEN_DIMENSION", "overworld")) {
        case "nether" -> Level.NETHER;
        case "end" -> Level.END;
        default -> Level.OVERWORLD;
    };
    private static volatile SectionProof active;

    private final int edge;
    private final int width;
    private final int count;
    private final int startX;
    private final int startZ;
    private final int expected;
    private final ConcurrentHashMap<ChunkPos, String> digests = new ConcurrentHashMap<>();
    private boolean printed;

    private SectionProof(int edge, int width, int count, int startX, int startZ) {
        if (edge <= 0 || width <= 0 || count <= 0) {
            throw new IllegalArgumentException("Section proof requires positive edge, width and count");
        }
        this.edge = edge;
        this.width = width;
        this.count = count;
        this.startX = startX;
        this.startZ = startZ;
        this.expected = Math.multiplyExact(Math.multiplyExact(edge, edge), count);
    }

    public static SectionProof forTarget(ServerLevel level, ChunkPos pos) {
        if (!DIMENSION.equals(level.dimension())) return null;
        SectionProof proof = active;
        if (proof == null && (TARGETS != null || Files.exists(BENCH_START))) proof = loadTargets();
        return proof != null && proof.includes(pos) && !proof.digests.containsKey(pos) ? proof : null;
    }

    private static synchronized SectionProof loadTargets() {
        if (active != null) return active;
        if (TARGETS != null) {
            String[] args = TARGETS.strip().split(",", -1);
            if (args.length != 5) {
                throw new IllegalArgumentException("SECTION_PROOF_TARGETS must be edge,width,count,startX,startZ");
            }
            active = new SectionProof(number(args, 0), number(args, 1), number(args, 2), number(args, 3), number(args, 4));
        } else {
            String[] args;
            try {
                args = Files.readString(BENCH_START).strip().split(",", -1);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read bench.start for section proof", e);
            }
            if (args.length != 6 && args.length != 8) {
                throw new IllegalArgumentException("bench.start must be edge,width,warmup,count,profile,verify[,startX,startZ]");
            }
            int x = args.length == 8 ? number(args, 6) : 2560;
            int z = args.length == 8 ? number(args, 7) : -2240;
            active = new SectionProof(number(args, 0), number(args, 1), number(args, 3), x, z);
        }
        return active;
    }

    private static int number(String[] args, int index) {
        return Integer.parseInt(args[index].strip());
    }

    private boolean includes(ChunkPos pos) {
        long x = (long) pos.x() - startX;
        long z = (long) pos.z() - startZ;
        if (x < 0 || z < 0) return false;
        long tileX = x / edge;
        long tileZ = z / edge;
        // Generate submits exactly count tiles, including warmup, and the last row can be partial.
        return tileX < width && tileZ * width + tileX < count;
    }

    public ChunkAccess capture(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        digests.computeIfAbsent(pos, key -> digest(chunk, key));
        if (digests.size() == expected) printRows();
        return chunk;
    }

    private synchronized void printRows() {
        if (printed) return;
        printed = true;
        var order = Comparator.comparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z);
        digests.entrySet().stream().sorted(Map.Entry.comparingByKey(order)).forEachOrdered(entry -> {
            ChunkPos pos = entry.getKey();
            System.out.println("[SectionProof] " + pos.x() + " " + pos.z() + " " + entry.getValue());
        });
    }

    private static String digest(ChunkAccess chunk, ChunkPos pos) {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        var data = new FriendlyByteBuf(Unpooled.buffer(32 * 1024));
        try {
            LevelChunkSection[] sections = chunk.getSections();
            ShortList[] post = chunk.getPostProcessing();
            int minSectionY = chunk.getMinSectionY();
            data.writeInt(minSectionY);
            data.writeInt(sections.length);
            for (int i = 0; i < sections.length; i++) {
                writeSection(data, sections[i], pos, minSectionY + i);
                writePostProcessing(data, post[i]);
                sha.update(data.array(), data.arrayOffset(), data.writerIndex());
                data.clear();
            }
            return HexFormat.of().formatHex(sha.digest());
        } finally {
            data.release();
        }
    }

    private static void writeSection(FriendlyByteBuf data, LevelChunkSection section, ChunkPos pos, int sectionY) {
        int nonEmpty = 0, fluids = 0, tickingBlocks = 0, tickingFluids = 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    var state = section.getBlockState(x, y, z);
                    data.writeInt(Block.getId(state));
                    // Both vanilla setBlockState and recalcBlockCounts exclude air from all four counts.
                    if (state.isAir()) continue;
                    nonEmpty++;
                    if (state.isRandomlyTicking()) tickingBlocks++;
                    var fluid = state.getFluidState();
                    if (!fluid.isEmpty()) {
                        fluids++;
                        if (fluid.isRandomlyTicking()) tickingFluids++;
                    }
                }
            }
        }
        writeCount(data, pos, sectionY, "nonEmptyBlockCount", (short) NONEMPTY.get(section), nonEmpty);
        writeCount(data, pos, sectionY, "fluidCount", (short) FLUIDS.get(section), fluids);
        writeCount(data, pos, sectionY, "tickingBlockCount", (short) TICK.get(section), tickingBlocks);
        writeCount(data, pos, sectionY, "tickingFluidCount", (short) TICK_FLUID.get(section), tickingFluids);
        // 26.4's wire writer emits the live bit width, local palette IDs in index order,
        // and every raw storage long. Global palettes use registry IDs directly in storage.
        section.getStates().write(data);
    }

    private static void writeCount(FriendlyByteBuf data, ChunkPos pos, int sectionY, String name, short actual, int expected) {
        if (actual != expected) {
            throw new AssertionError("Section proof " + pos + " section Y=" + sectionY + " " + name
                    + ": stored " + actual + ", counted " + expected);
        }
        data.writeShort(actual);
    }

    private static void writePostProcessing(FriendlyByteBuf data, ShortList offsets) {
        if (offsets == null) {
            data.writeInt(-1);
        } else {
            int size = offsets.size();
            data.writeInt(size);
            for (int i = 0; i < size; i++) data.writeShort(offsets.getShort(i));
        }
    }
}
