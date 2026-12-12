package com.kingdomunique.world;

import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

final class StarterVillageSearch {
    private static final ChunkTicketType<ChunkPos> SITE_TICKET =
            ChunkTicketType.create("kingdomunique:starter_site", Comparator.comparingLong(ChunkPos::toLong));
    // Plot searches including the margin used for structure references.
    private static final int PLOT_RADIUS = 64;

    enum Status { SEARCHING, FOUND, EXHAUSTED }

    private final ServerWorld world;
    private final Iterator<BlockPos> candidates;
    private final Set<ChunkPos> tickets = new HashSet<>();
    private BlockPos candidate;
    private BlockPos surface;
    private int radius;

    StarterVillageSearch(ServerWorld world, Iterator<BlockPos> candidates) {
        this.world = world;
        this.candidates = candidates;
    }

    Status advance() {
        if (candidate == null) {
            if (!candidates.hasNext()) {
                return Status.EXHAUSTED;
            }
            candidate = candidates.next();
            requestChunks(0);
            return Status.SEARCHING;
        }
        ServerChunkManager chunks = world.getChunkManager();
        for (ChunkPos pos : tickets) {
            if (chunks.getWorldChunk(pos.x, pos.z) == null) {
                return Status.SEARCHING;
            }
        }

        if (radius == 0) {
            surface = VillageSiteFinder.suitableSurface(world, candidate.getX(), candidate.getZ());
            if (surface == null) {
                rejectCandidate();
            } else {
                requestChunks(PLOT_RADIUS);
            }
        } else if (radius == PLOT_RADIUS) {
            surface = VillageSiteFinder.suitableCenter(world, candidate.getX(), candidate.getZ());
            if (surface == null) {
                rejectCandidate();
            } else {
                requestChunks(StarterSpawn.VILLAGE_CHUNK_RADIUS);
            }
        } else {
            return Status.FOUND;
        }
        return Status.SEARCHING;
    }

    BlockPos center() {
        return surface;
    }

    private void requestChunks(int radius) {
        this.radius = radius;
        for (int x = (candidate.getX() - radius) >> 4; x <= (candidate.getX() + radius) >> 4; x++) {
            for (int z = (candidate.getZ() - radius) >> 4; z <= (candidate.getZ() + radius) >> 4; z++) {
                ChunkPos pos = new ChunkPos(x, z);
                if (tickets.add(pos)) {
                    world.getChunkManager().addTicket(SITE_TICKET, pos, 0, pos);
                }
            }
        }
    }

    private void rejectCandidate() {
        releaseChunks();
        candidate = null;
    }

    void releaseChunks() {
        ServerChunkManager chunks = world.getChunkManager();
        for (ChunkPos pos : tickets) {
            chunks.removeTicket(SITE_TICKET, pos, 0, pos);
        }
        tickets.clear();
    }
}
