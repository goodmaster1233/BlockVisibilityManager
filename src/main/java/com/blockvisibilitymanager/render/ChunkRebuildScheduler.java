package com.blockvisibilitymanager.render;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Set;
import java.util.function.Predicate;

/**
 * Re-meshes only the chunk sections affected by a visibility change.
 * <p>
 * For every loaded chunk section within render distance:
 * <ol>
 *     <li>skip it cheaply if its palette cannot contain any changed block ({@link LevelChunkSection#maybeHas});</li>
 *     <li>confirm an actual occurrence by counting palette entries;</li>
 *     <li>mark the section dirty, plus each neighbouring section that touches a changed block on the shared boundary
 *     (their faces and ambient occlusion depend on it) - not blindly all 26 neighbours.</li>
 * </ol>
 * The scan is incremental: chunks are processed nearest-first within a small time budget per client tick, so even a
 * change to a very common block at a large render distance never causes a frame hitch, and nearby chunks update first.
 * Requests are coalesced; a new request while a scan is running restarts it with the union of all changed blocks.
 * <p>
 * Dirty marking goes through {@code LevelRenderer.setSectionDirty}, which Sodium redirects to its own renderer, so the
 * same code drives both pipelines.
 */
public final class ChunkRebuildScheduler {
    private static final long TICK_BUDGET_NANOS = 3_000_000L;
    private static final int ALL_NEIGHBOURS = (1 << 27) - 1;

    private static final ReferenceOpenHashSet<Block> PENDING = new ReferenceOpenHashSet<>();
    private static ScanJob job;

    /** Statistics of the last completed scan (for the debug log and the self test). */
    public static volatile int lastSectionsMarked;
    public static volatile long lastScanNanos;

    private ChunkRebuildScheduler() {
    }

    public static void request(Set<Block> changedBlocks) {
        PENDING.addAll(changedBlocks);
    }

    /** True when no scan is pending or running. */
    public static boolean isIdle() {
        return PENDING.isEmpty() && job == null;
    }

    /** Called once per client tick: starts pending work and continues the current scan within the time budget. */
    public static void tick() {
        step(TICK_BUDGET_NANOS);
    }

    /** Runs all pending work immediately (used by tests and benchmarks). */
    public static void runToCompletion() {
        while (!isIdle()) {
            step(Long.MAX_VALUE);
        }
    }

    private static void step(long budgetNanos) {
        if (!PENDING.isEmpty()) {
            ReferenceOpenHashSet<Block> blocks = new ReferenceOpenHashSet<>(PENDING);
            PENDING.clear();
            if (job != null) {
                blocks.addAll(job.blocks); // restart, covering chunks the old scan already visited
            }
            job = ScanJob.create(blocks);
        }
        if (job != null && job.run(budgetNanos)) {
            lastSectionsMarked = job.marked;
            lastScanNanos = job.workNanos;
            BlockVisibilityManagerMod.LOGGER.debug("Visibility change: marked {} section(s) for rebuild ({} us of scanning over {} chunks)",
                    job.marked, job.workNanos / 1000, job.chunks.size());
            job = null;
        }
    }

    private static final class ScanJob {
        final ReferenceOpenHashSet<Block> blocks;
        final Predicate<BlockState> matches;
        final ClientLevel level;
        final LongArrayList chunks;
        final LongOpenHashSet markedSections = new LongOpenHashSet();
        int next;
        int marked;
        long workNanos;

        private ScanJob(ReferenceOpenHashSet<Block> blocks, ClientLevel level, LongArrayList chunks) {
            this.blocks = blocks;
            this.matches = state -> blocks.contains(state.getBlock());
            this.level = level;
            this.chunks = chunks;
        }

        static ScanJob create(ReferenceOpenHashSet<Block> blocks) {
            Minecraft mc = Minecraft.getInstance();
            LongArrayList chunks = new LongArrayList();
            if (mc.level != null) {
                BlockPos center = mc.gameRenderer.getMainCamera().getBlockPosition();
                int cx = SectionPos.blockToSectionCoord(center.getX());
                int cz = SectionPos.blockToSectionCoord(center.getZ());
                int radius = mc.options.getEffectiveRenderDistance() + 2;
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        chunks.add(ChunkPos.asLong(cx + dx, cz + dz));
                    }
                }
                // Nearest chunks first, so what the player is looking at updates immediately.
                chunks.sort((a, b) -> Integer.compare(distanceSq(a, cx, cz), distanceSq(b, cx, cz)));
            }
            return new ScanJob(blocks, mc.level, chunks);
        }

        private static int distanceSq(long chunk, int cx, int cz) {
            int dx = ChunkPos.getX(chunk) - cx;
            int dz = ChunkPos.getZ(chunk) - cz;
            return dx * dx + dz * dz;
        }

        /** @return true when finished (or aborted because the level changed) */
        boolean run(long budgetNanos) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.level != level || mc.levelRenderer == null) {
                return true;
            }
            long start = System.nanoTime();
            int minSection = level.getMinSection();
            int maxSection = level.getMaxSection();
            while (next < chunks.size()) {
                long chunkPos = chunks.getLong(next++);
                int cx = ChunkPos.getX(chunkPos);
                int cz = ChunkPos.getZ(chunkPos);
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk != null) {
                    LevelChunkSection[] sections = chunk.getSections();
                    for (int i = 0; i < sections.length; i++) {
                        LevelChunkSection section = sections[i];
                        if (section == null || section.hasOnlyAir() || !section.maybeHas(matches)) {
                            continue;
                        }
                        int mask = neighbourMask(section.getStates(), matches);
                        if (mask == 0) {
                            continue;
                        }
                        int sy = chunk.getSectionYFromSectionIndex(i);
                        for (int bit = 0; bit < 27; bit++) {
                            if ((mask & (1 << bit)) == 0) {
                                continue;
                            }
                            int x = cx + bit / 9 - 1;
                            int y = sy + (bit / 3) % 3 - 1;
                            int z = cz + bit % 3 - 1;
                            if (y >= minSection && y < maxSection && markedSections.add(SectionPos.asLong(x, y, z))) {
                                mc.levelRenderer.setSectionDirty(x, y, z);
                                marked++;
                            }
                        }
                    }
                }
                if (System.nanoTime() - start >= budgetNanos) {
                    break;
                }
            }
            workNanos += System.nanoTime() - start;
            return next >= chunks.size();
        }
    }

    /**
     * Returns a 27-bit mask of sections (self + neighbours, bit = (dx+1)*9 + (dy+1)*3 + (dz+1)) that need re-meshing
     * because of matching blocks in this section, or 0 if the section does not actually contain a matching block.
     */
    static int neighbourMask(PalettedContainer<BlockState> states, Predicate<BlockState> matches) {
        boolean[] present = {false};
        states.count((state, count) -> {
            if (!present[0] && matches.test(state)) {
                present[0] = true;
            }
        });
        if (!present[0]) {
            return 0;
        }
        int mask = bit(0, 0, 0);
        for (int y = 0; y < 16; y++) {
            boolean yEdge = y == 0 || y == 15;
            for (int z = 0; z < 16; z++) {
                boolean zEdge = z == 0 || z == 15;
                int step = (yEdge || zEdge) ? 1 : 15; // interior rows: only x = 0 and x = 15 are on the boundary
                for (int x = 0; x < 16; x += step) {
                    if (!matches.test(states.get(x, y, z))) {
                        continue;
                    }
                    int dxMin = x == 0 ? -1 : 0, dxMax = x == 15 ? 1 : 0;
                    int dyMin = y == 0 ? -1 : 0, dyMax = y == 15 ? 1 : 0;
                    int dzMin = z == 0 ? -1 : 0, dzMax = z == 15 ? 1 : 0;
                    for (int dx = dxMin; dx <= dxMax; dx++) {
                        for (int dy = dyMin; dy <= dyMax; dy++) {
                            for (int dz = dzMin; dz <= dzMax; dz++) {
                                mask |= bit(dx, dy, dz);
                            }
                        }
                    }
                    if (mask == ALL_NEIGHBOURS) {
                        return mask;
                    }
                }
            }
        }
        return mask;
    }

    private static int bit(int dx, int dy, int dz) {
        return 1 << ((dx + 1) * 9 + (dy + 1) * 3 + (dz + 1));
    }
}
