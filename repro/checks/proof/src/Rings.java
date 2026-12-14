package checks;

import java.nio.file.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

final class Rings {
    static final ChunkPos home = new ChunkPos(600, 3);
    static final ChunkPos edge = new ChunkPos(601, 3);
    static final ChunkPos border = new ChunkPos(602, 3);
    static int phase;
    static void tick(ServerLevel world) throws Exception {
        if (world.dimension() != Level.OVERWORLD) return;
        var chunks = world.getChunkSource();
        var manager = world.getEntityManager();
        switch (phase) {
            case 0 -> {
                chunks.addTicketWithRadius(TicketType.DRAGON, home, 2);
                phase++;
            }
            case 1 -> {
                if (!world.areEntitiesLoaded(home.pack()) || !manager.isTicking(home) || !world.areEntitiesLoaded(edge.pack()) || !world.areEntitiesLoaded(border.pack())) return;
                if (manager.isTicking(edge) || manager.isTicking(border)) throw new AssertionError("outer chunks tick entities");
                chunks.addTicketWithRadius(TicketType.DRAGON, home, 1);
                chunks.removeTicketWithRadius(TicketType.DRAGON, home, 2);
                phase++;
            }
            case 2 -> {
                if (manager.isTicking(home) || !world.areEntitiesLoaded(home.pack()) || !world.isPositionTickingWithEntitiesLoaded(home.pack())) return;
                chunks.addTicketWithRadius(TicketType.DRAGON, home, 0);
                chunks.removeTicketWithRadius(TicketType.DRAGON, home, 1);
                phase++;
            }
            case 3 -> {
                if (!world.areEntitiesLoaded(home.pack()) || world.isPositionTickingWithEntitiesLoaded(home.pack()) || manager.isTicking(home)) return;
                chunks.addTicketWithRadius(TicketType.DRAGON, home, 2);
                chunks.removeTicketWithRadius(TicketType.DRAGON, home, 0);
                phase++;
            }
            case 4 -> {
                if (!world.areEntitiesLoaded(home.pack()) || !manager.isTicking(home)) return;
                chunks.removeTicketWithRadius(TicketType.DRAGON, home, 2);
                phase++;
            }
            case 5 -> {
                if (manager.isTicking(home) || world.areEntitiesLoaded(home.pack())) return;
                chunks.addTicketWithRadius(TicketType.DRAGON, home, 2);
                phase++;
            }
            case 6 -> {
                chunks.removeTicketWithRadius(TicketType.DRAGON, home, 2);
                phase++;
            }
            case 7 -> {
                chunks.addTicketWithRadius(TicketType.DRAGON, home, 0);
                phase++;
            }
            case 8 -> {
                if (!world.areEntitiesLoaded(home.pack()) || manager.isTicking(home) || world.isPositionTickingWithEntitiesLoaded(home.pack())) return;
                chunks.removeTicketWithRadius(TicketType.DRAGON, home, 0);
                phase++;
            }
            case 9 -> {
                if (world.areEntitiesLoaded(home.pack())) return;
                Files.writeString(Path.of("rings-ok"),"31+32+33 / 32 / 33 / 31 / hidden / 31-drop-33 / hidden");
                phase++;
            }
            default -> {return;}
        }
        System.out.println("RINGS phase="+phase+" gameTime="+world.getGameTime());
    }
}
