package gen.paletteutil;

import io.netty.buffer.Unpooled;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.IdMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.PaletteResize;

public final class DecodeProof {
    private DecodeProof() {}

    public static void verify() {
        var a = new Object();
        var b = new Object();
        var palette = LinearPalette.create(4, List.of(a,b));
        var resize = PaletteResize.<Object>noResizeExpected();
        int before = palette.idFor(b, resize);
        var ids = new IdMap<Object>() {
            public int getId(Object value) { return value == a ? 0 : 1; }
            public int size() { return 2; }
            public Iterator<Object> iterator() { return List.of(a,b).iterator(); }
            public Object byId(int id) {
                // The first lookup sees the previous [A,B] with B at index 1.
                if (id == 0 && palette.idFor(b, resize) != 1) throw new AssertionError("wrong old id");
                return b;
            }
        };
        var bytes = new FriendlyByteBuf(Unpooled.buffer());
        try {
            bytes.writeVarInt(2).writeVarInt(0).writeVarInt(1);
            palette.read(bytes,ids);
            int after = palette.idFor(b, resize);
            if (before != 1 || after != 0 || palette.valueFor(0)!=b || palette.valueFor(1)!=b) {
                throw new AssertionError("expected first B after packet [B,B]; got id " + after);
            }
            System.out.println("DECODE_PROOF before="+before+" after="+after);
        } finally { bytes.release(); }
    }
}
