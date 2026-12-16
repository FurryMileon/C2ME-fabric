package gen.supportprobe;

import static net.minecraft.world.level.levelgen.structure.TerrainAdjustment.BEARD_BOX;
import static net.minecraft.world.level.levelgen.structure.TerrainAdjustment.BEARD_THIN;
import static net.minecraft.world.level.levelgen.structure.TerrainAdjustment.BURY;
import static net.minecraft.world.level.levelgen.structure.TerrainAdjustment.ENCAPSULATE;
import static net.minecraft.world.level.levelgen.structure.TerrainAdjustment.NONE;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.Beardifier.Rigid;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection;

public final class BeardifierProof {
    private static final SamplerContext CONTEXT = SamplerContext.EMPTY_UNCACHED;
    private static final float SENTINEL = 42.0f;
    private static final BoundingBox WIDE = new BoundingBox(-44, -48, -39, 40, 44, 38);
    private static final BoundingBox CLAMPED = new BoundingBox(-5, -19, -3, 3, -3, 6);
    private static final List<Rigid> PIECES = List.of(
            piece(BEARD_BOX, 18, -8, -16, -8, 7, -6, 5),
            piece(BURY, -6, -3, -13, -2, 5, -8, 10),
            piece(BEARD_THIN, 11, -2, -22, 2, 8, -9, 6),
            piece(ENCAPSULATE, 15, -10, -18, -4, 10, -5, 7),
            piece(BEARD_THIN, -2, -18, -12, -10, 7, 4, 12),
            piece(NONE, -30, -5, -13, -8, 7, -7, 1));
    private static final List<JigsawJunction> JUNCTIONS = List.of(
            junction(-2, -17, 1, -7), junction(4, -7, -3, 11),
            junction(-7, -11, 7, -3), junction(10, -15, 3, 5), junction(2, 1, -6, -1));

    private BeardifierProof() {}

    public static void run() throws NoSuchAlgorithmException {
        adjustments();
        overlapsAndClips();
        fallbacks();
        extremeCoordinates();
        if ("1".equals(System.getenv("SUPPORT_TIME"))) {
            timings();
        }
    }

    private static void adjustments() throws NoSuchAlgorithmException {
        Digest digest = new Digest();
        BoundingBox box = new BoundingBox(-4, -7, 3, 2, -1, 8);
        BoundingBox affected = box.inflatedBy(48);
        DensityVolume column = new DensityVolume(3, 91, 3, -5, -45, 2);
        for (TerrainAdjustment adjustment : TerrainAdjustment.values()) {
            // For this box, a delta of 28 leaves one BEARD_BOX layer; 29 leaves none.
            for (int delta : new int[] {-19, -3, 0, 3, 7, 19, 28, 29}) {
                Beardifier sampler = beard(List.of(new Rigid(box, adjustment, delta)), List.of(), affected);
                int ground = box.minY() + delta;
                int plane = switch (adjustment) {
                    case BEARD_BOX -> ground <= box.maxY() ? ground : (ground + box.maxY()) / 2;
                    case ENCAPSULATE -> box.minY();
                    default -> ground;
                };
                sample(digest, sampler, column, true);
                sample(digest, sampler, new DensityVolume(33, 3, 35, -17, plane - 1, -11), true);
            }
        }
        digest.print("adjustments");
    }

    private static void overlapsAndClips() throws NoSuchAlgorithmException {
        Digest digest = new Digest();
        Beardifier mixed = beard(PIECES, JUNCTIONS, WIDE);
        Beardifier clipped = beard(PIECES, JUNCTIONS, CLAMPED);
        DensityVolume odd = new DensityVolume(25, 51, 23, -12, -37, -11);
        // Cover both endpoints of the junction kernel and just beyond each of its six faces.
        sample(digest, beard(List.of(), List.of(junction(-4, -3, 3, -4)), WIDE),
                new DensityVolume(29, 29, 29, -18, -17, -11), true);
        sample(digest, beard(List.of(), JUNCTIONS, WIDE), odd, true);
        sample(digest, mixed, odd, true);
        sample(digest, clipped, odd, true);
        sample(digest, beard(PIECES, JUNCTIONS, new BoundingBox(3, -3, 6, 3, -3, 6)), odd, true);
        sample(digest, mixed, new DensityVolume(3, 5, 7, 34, 32, 29), true); // Inside affected, outside support.
        sample(digest, mixed, new DensityVolume(5, 7, 3, 47, -27, -5), true); // Disjoint from affected.
        sample(digest, Beardifier.EMPTY, odd, true);
        sample(digest, beard(List.of(), List.of(), CLAMPED), odd, true);

        DensityVolume small = new DensityVolume(7, 13, 5, -8, -22, -4);
        DensityBuffer backing = DensityBuffer.createUnpooled(small.size() + 7);
        backing.fill(SENTINEL);
        clipped.sampleVolume(CONTEXT, backing.slice(small.size()), small);
        checkPoints(clipped, backing, small);
        digest.add(backing); // Include the untouched tail of the backing array.
        sample(digest, clipped, small, backing, true); // An unsliced oversized output fills the tail.
        digest.print("overlap");
    }

    private static void fallbacks() throws NoSuchAlgorithmException {
        Digest digest = new Digest();
        Beardifier mixed = beard(PIECES, JUNCTIONS, WIDE);
        Beardifier clipped = beard(PIECES, JUNCTIONS, CLAMPED);
        sample(digest, mixed, new DensityVolume(9, 11, 7, -19, -30, -13, 4, 5, 3), true);
        // Vanilla floors a strided lower clip: the first cell in each axis can be outside the box.
        sample(digest, clipped, new DensityVolume(11, 13, 9, -21, -36, -14, 3, 4, 5), false);
        sample(digest, clipped, new DensityVolume(13, 17, 11, -10, -26, -6, 2, 1, 1), false);
        sample(digest, clipped, new DensityVolume(13, 17, 11, -10, -26, -6, 1, 3, 1), false);
        sample(digest, clipped, new DensityVolume(13, 17, 11, -10, -26, -6, 1, 1, 2), false);

        DensityVolume small = new DensityVolume(11, 17, 9, -8, -22, -5);
        sample(digest, clipped, small, new ShiftedBuffer(small.size()), false);
        List<Rigid> livePieces = new ArrayList<>(PIECES);
        Beardifier live = new Beardifier(livePieces, List.copyOf(JUNCTIONS), CLAMPED);
        sample(digest, live, small, true);
        livePieces.removeFirst();
        livePieces.add(piece(BURY, 3, -3, -13, -3, 9, -11, 9));
        sample(digest, live, small, true);

        Beardifier subclass = new Beardifier(List.copyOf(PIECES), List.copyOf(JUNCTIONS), WIDE) {
            @Override
            public float sampleValue(SamplerContext context, int x, int y, int z) {
                return 12.5f; // Inherited sampleVolume must not dispatch to this override.
            }
        };
        sample(digest, subclass, small, false);

        BoundingBox shiftingBox = new BoundingBox(-5, -18, -2, 1, -4, 5) {
            private int reads;

            @Override
            public int minX() {
                return super.minX() + (reads++ & 3);
            }
        };
        sample(digest, beard(List.of(new Rigid(shiftingBox, BURY, 6)), List.of(), WIDE), small, false);
        JigsawJunction shiftingJunction = new JigsawJunction(-3, -12, 1, -3, Projection.RIGID) {
            private int reads;

            @Override
            public int getSourceX() {
                return super.getSourceX() + (reads++ & 3);
            }
        };
        sample(digest, beard(List.of(), List.of(shiftingJunction), WIDE), small, false);
        digest.print("fallback");
    }

    private static void extremeCoordinates() throws NoSuchAlgorithmException {
        Digest digest = new Digest();
        for (int x : new int[] {-29_999_960, 29_999_960}) {
            int z = -x;
            BoundingBox nearby = new BoundingBox(x - 3, -7, z - 5, x + 4, 1, z + 2);
            sample(digest, beard(List.of(new Rigid(nearby, BEARD_BOX, 14)),
                            List.of(junction(x + 1, -3, z - 1, -5)), nearby.inflatedBy(24)),
                    new DensityVolume(19, 31, 17, x - 9, -21, z - 8), true);
        }
        int hi = Integer.MAX_VALUE;
        int lo = Integer.MIN_VALUE;
        BoundingBox limit = new BoundingBox(hi - 17, lo, lo, hi, lo + 24, lo + 20);
        DensityVolume edge = new DensityVolume(9, 19, 13, hi - 8, lo, lo);
        List<Rigid> limitPieces = List.of(
                piece(BEARD_BOX, 9, hi - 6, lo + 4, lo + 2, hi - 2, lo + 12, lo + 8),
                // A remote box whose integer distance wraps back into kernel range.
                piece(BEARD_THIN, 2, lo + 1, lo + 4, lo + 4, lo + 3, lo + 9, lo + 9),
                // minY + delta wraps to a ground level near the volume's minimum Y.
                piece(BURY, 6, hi - 7, hi - 3, lo + 3, hi - 3, hi - 1, lo + 8));
        sample(digest, beard(limitPieces.subList(0, 1), List.of(junction(hi - 2, lo + 5, lo + 2, -2)), limit), edge, true);
        sample(digest, beard(limitPieces, List.of(junction(lo + 1, lo + 5, lo + 2, 2)), limit), edge, true);

        BoundingBox spanning = new BoundingBox(lo, -18, -9, hi, 18, 9);
        // Vanilla's maxX - volume.minBlockX overflows for this valid box and volume.
        sample(digest, beard(List.of(piece(BURY, 0, lo, -3, -3, lo + 6, 3, 3)), List.of(), spanning),
                new DensityVolume(9, 17, 9, lo, -8, -4), false);
        digest.print("extremes");
    }

    private static void timings() throws NoSuchAlgorithmException {
        Timings dense = new Timings("dense", beard(List.of(
                piece(BEARD_BOX, 2, 0, -28, 0, 13, 24, 12),
                piece(ENCAPSULATE, -6, 6, -16, 6, 19, 20, 20),
                piece(BEARD_BOX, 4, -4, -21, 1, 11, 24, 16),
                piece(BEARD_THIN, 1, 5, -8, 6, 13, 2, 15),
                piece(BURY, -2, 3, 0, 6, 8, 4, 11)),
                List.of(junction(6, -10, 3, -3), junction(2, 4, -2, 6), junction(15, 13, 14, -4)),
                new BoundingBox(-4, -28, -2, 19, 24, 20).inflatedBy(24)),
                new DensityVolume(16, 64, 16, 0, -28, 0), new DensityVolume(16, 64, 16, 0, -24, 0),
                new DensityVolume(16, 64, 16, 0, -18, 0));
        Timings sparse = new Timings("sparse", beard(List.of(
                piece(BEARD_THIN, 2, -9, -37, -8, -7, -32, -6),
                piece(ENCAPSULATE, 2, 24, 85, 24, 28, 91, 27)),
                List.of(junction(20, 32, 1, 9), junction(-9, 72, 21, -5)),
                new BoundingBox(-9, -37, -8, 28, 91, 27).inflatedBy(24)),
                new DensityVolume(16, 160, 16, 0, -64, 0), new DensityVolume(16, 160, 16, 0, -60, 0),
                new DensityVolume(16, 160, 16, 0, -58, 0));

        dense.window(180_000_000L);
        sparse.window(180_000_000L);
        for (int round = 0; round < 5; round++) {
            if ((round & 1) == 0) {
                dense.measure(round);
                sparse.measure(round);
            } else {
                sparse.measure(round);
                dense.measure(round);
            }
        }
        dense.print();
        sparse.print();
    }

    private static Rigid piece(TerrainAdjustment adjustment, int delta, int minX, int minY, int minZ,
                               int maxX, int maxY, int maxZ) {
        return new Rigid(new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ), adjustment, delta);
    }

    private static JigsawJunction junction(int x, int y, int z, int delta) {
        return new JigsawJunction(x, y, z, delta, delta < 0 ? Projection.RIGID : Projection.TERRAIN_MATCHING);
    }

    private static Beardifier beard(List<Rigid> pieces, List<JigsawJunction> junctions, BoundingBox affected) {
        return new Beardifier(List.copyOf(pieces), List.copyOf(junctions), affected);
    }

    private static void sample(Digest digest, Beardifier sampler, DensityVolume volume, boolean verifyPoints) {
        sample(digest, sampler, volume, DensityBuffer.createUnpooled(volume.size()), verifyPoints);
    }

    private static void sample(Digest digest, Beardifier sampler, DensityVolume volume, DensityBuffer output,
                               boolean verifyPoints) {
        output.fill(SENTINEL);
        sampler.sampleVolume(CONTEXT, output, volume);
        if (verifyPoints) {
            checkPoints(sampler, output, volume);
        }
        digest.add(output);
    }

    private static void checkPoints(Beardifier sampler, DensityBuffer output, DensityVolume volume) {
        for (int x = 0; x < volume.sizeX(); x++) {
            int bx = volume.blockX(x);
            for (int z = 0; z < volume.sizeZ(); z++) {
                int bz = volume.blockZ(z);
                for (int y = 0; y < volume.sizeY(); y++) {
                    int by = volume.blockY(y);
                    float actual = output.get(volume.indexUnchecked(x, y, z));
                    float expected = sampler.sampleValue(CONTEXT, bx, by, bz);
                    if (Float.floatToRawIntBits(actual) != Float.floatToRawIntBits(expected)) {
                        throw new AssertionError("SUPPORT_PROOF volume/point mismatch at " + bx + "," + by + "," + bz
                                + ": " + Float.toHexString(actual) + " != " + Float.toHexString(expected));
                    }
                }
            }
        }
    }

    private static final class ShiftedBuffer extends DensityBuffer {
        ShiftedBuffer(int size) {
            super(size);
        }

        @Override
        public void fill(float value) {
            super.fill(value == 0f ? -0f : value);
        }

        @Override
        public void set(int index, float value) {
            super.set(index, value + 2f);
        }
    }

    private static final class Digest {
        private final MessageDigest sha256;
        private int cases;
        private long values;
        private long nonzero;

        Digest() throws NoSuchAlgorithmException {
            sha256 = MessageDigest.getInstance("SHA-256");
        }

        void add(DensityBuffer buffer) {
            cases++;
            int size = buffer.size();
            values += size;
            for (int i = 0; i < size; i++) {
                int bits = Float.floatToRawIntBits(buffer.get(i));
                if ((bits & 0x7fff_ffff) != 0) {
                    nonzero++;
                }
                sha256.update((byte) (bits >>> 24));
                sha256.update((byte) (bits >>> 16));
                sha256.update((byte) (bits >>> 8));
                sha256.update((byte) bits);
            }
        }

        String line(String name) {
            return "SUPPORT_PROOF " + name + " cases=" + cases + " values=" + values + " nonzero=" + nonzero
                    + " sha256=" + HexFormat.of().formatHex(sha256.digest());
        }

        void print(String name) {
            System.out.println(line(name));
        }
    }

    private record TimingVolume(DensityVolume volume, DensityBuffer output, int tap) {}
    private record Window(int calls, long nanos) {}

    private static final class Timings {
        private final String name;
        private final Beardifier sampler;
        private final TimingVolume[] inputs;
        private final long expectedTaps;
        private final int[] calls = new int[5];
        private final long[] nsPerCall = new long[calls.length];

        Timings(String name, Beardifier sampler, DensityVolume... volumes) {
            this.name = name;
            this.sampler = sampler;
            inputs = new TimingVolume[volumes.length];
            long taps = 0;
            for (int i = 0; i < volumes.length; i++) {
                DensityVolume volume = volumes[i];
                DensityBuffer output = DensityBuffer.createUnpooled(volume.size());
                sampler.sampleVolume(CONTEXT, output, volume);
                int tap = 0;
                while (tap < output.size() && output.get(tap) == 0f) {
                    tap++;
                }
                if (tap == output.size()) {
                    throw new AssertionError("SUPPORT_PROOF timing fixture has no support: " + name);
                }
                inputs[i] = new TimingVolume(volume, output, tap);
                taps += Integer.toUnsignedLong(Float.floatToRawIntBits(output.get(tap)));
            }
            expectedTaps = taps;
        }

        Window window(long durationNanos) {
            long start = System.nanoTime();
            long elapsed;
            long taps = 0;
            int sweeps = 0;
            do {
                for (TimingVolume input : inputs) {
                    sampler.sampleVolume(CONTEXT, input.output(), input.volume());
                    taps += Integer.toUnsignedLong(Float.floatToRawIntBits(input.output().get(input.tap())));
                }
                sweeps++;
                elapsed = System.nanoTime() - start;
            } while (elapsed < durationNanos);
            if (taps != expectedTaps * sweeps) {
                throw new AssertionError("SUPPORT_PROOF timing result changed: " + name);
            }
            return new Window(sweeps * inputs.length, elapsed);
        }

        void measure(int round) {
            Window window = window(75_000_000L);
            calls[round] = window.calls();
            nsPerCall[round] = window.nanos() / window.calls();
        }

        void print() throws NoSuchAlgorithmException {
            Digest digest = new Digest();
            for (TimingVolume input : inputs) {
                digest.add(input.output());
            }
            System.out.println(digest.line("time-" + name) + " ns/call=" + Arrays.toString(nsPerCall)
                    + " calls=" + Arrays.toString(calls));
        }
    }
}
