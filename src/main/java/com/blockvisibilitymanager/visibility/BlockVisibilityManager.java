package com.blockvisibilitymanager.visibility;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import com.blockvisibilitymanager.profile.ProfileManager;
import com.blockvisibilitymanager.profile.VisibilityProfile;
import com.blockvisibilitymanager.render.ChunkRebuildScheduler;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ByteMap;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns the active profile + global switch into per-block render modes.
 * <p>
 * {@link #refresh()} runs on the client thread whenever profiles change. It resolves registry IDs (once - results are
 * cached), computes the desired render mode for every block, diffs that against what is currently applied, writes only
 * the changed blocks' fields and hands exactly those blocks to {@link ChunkRebuildScheduler}, which re-meshes only the
 * chunk sections that contain them.
 */
public final class BlockVisibilityManager {
    private final ProfileManager profiles;
    /** Block -> render mode id currently written to the block objects (NORMAL entries are not stored). */
    private Reference2ByteOpenHashMap<Block> applied = new Reference2ByteOpenHashMap<>();
    /** ID -> block cache. Registries are frozen after startup, so this never goes stale. */
    private final Map<String, Optional<Block>> resolved = new Object2ObjectOpenHashMap<>();
    private final Set<String> reportedMissing = new HashSet<>();

    public BlockVisibilityManager(ProfileManager profiles) {
        this.profiles = profiles;
    }

    public void refresh() {
        Reference2ByteOpenHashMap<Block> desired = new Reference2ByteOpenHashMap<>();
        Reference2ByteOpenHashMap<Block> desiredOpacity = new Reference2ByteOpenHashMap<>();
        if (profiles.modificationsEnabled()) {
            VisibilityProfile active = profiles.active();
            for (Map.Entry<String, BlockVisibility> entry : active.entries().entrySet()) {
                RenderMode mode = entry.getValue().effectiveRenderMode();
                if (mode == RenderMode.NORMAL) {
                    continue;
                }
                Block block = resolve(entry.getKey());
                if (block == null) {
                    continue;
                }
                desired.put(block, mode.id());
                desiredOpacity.put(block, (byte) entry.getValue().effectiveOpacity());
            }
        }

        ReferenceOpenHashSet<Block> changed = new ReferenceOpenHashSet<>();
        for (Reference2ByteMap.Entry<Block> entry : applied.reference2ByteEntrySet()) {
            if (desired.getOrDefault(entry.getKey(), RenderMode.NORMAL_ID) != entry.getByteValue()) {
                changed.add(entry.getKey());
            }
        }
        for (Reference2ByteMap.Entry<Block> entry : desired.reference2ByteEntrySet()) {
            if (applied.getOrDefault(entry.getKey(), RenderMode.NORMAL_ID) != entry.getByteValue()) {
                changed.add(entry.getKey());
            }
        }

        for (Block block : changed) {
            byte mode = desired.getOrDefault(block, RenderMode.NORMAL_ID);
            byte opacity = desiredOpacity.getOrDefault(block, (byte) Opacity.VISIBLE);
            ((VisibilityHolder) block).bvm$setVisibility(mode, opacity);
        }
        applied = desired;
        RenderVisibility.setActive(!desired.isEmpty());

        if (!changed.isEmpty()) {
            BlockVisibilityManagerMod.LOGGER.debug("Visibility changed for {} block type(s)", changed.size());
            ChunkRebuildScheduler.request(changed);
        }
    }

    /** Resolves a registry ID to an installed block, or null if the ID is unknown in this game instance. */
    public Block resolve(String id) {
        return resolved.computeIfAbsent(id, key -> {
            ResourceLocation location = ResourceLocation.tryParse(key);
            Optional<Block> block = location == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(location);
            if (block.isEmpty() && reportedMissing.add(key)) {
                BlockVisibilityManagerMod.LOGGER.info("Block '{}' from the visibility profile is not installed; keeping the entry but ignoring it", key);
            }
            return block;
        }).orElse(null);
    }

    public boolean isInstalled(String id) {
        return resolve(id) != null;
    }

    /** Render mode currently applied to the block (NORMAL when modifications are paused). */
    public RenderMode appliedMode(Block block) {
        return RenderMode.byId(applied.getOrDefault(block, RenderMode.NORMAL_ID));
    }

    public int appliedCount() {
        return applied.size();
    }
}
