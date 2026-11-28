package com.blockvisibilitymanager.profile;

import com.blockvisibilitymanager.visibility.BlockVisibility;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A named set of per-block visibility entries, keyed by block registry ID string ({@code namespace:path}).
 * <p>
 * IDs are kept as strings on purpose: entries for blocks that are not installed in the current game (e.g. after
 * switching modpacks) are preserved and written back to disk untouched, and simply have no effect until the block
 * exists again. Resolution to {@link net.minecraft.world.level.block.Block} objects happens once, outside the render
 * path, in {@link com.blockvisibilitymanager.visibility.BlockVisibilityManager}.
 */
public final class VisibilityProfile {
    private String name;
    private final LinkedHashMap<String, BlockVisibility> entries = new LinkedHashMap<>();

    public VisibilityProfile(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    void setName(String name) {
        this.name = name;
    }

    /** Read-only view of all entries in insertion order. */
    public Map<String, BlockVisibility> entries() {
        return Collections.unmodifiableMap(entries);
    }

    public BlockVisibility get(String blockId) {
        return entries.get(blockId);
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Package-private: all mutation goes through {@link ProfileManager} so listeners are notified. */
    void put(String blockId, BlockVisibility visibility) {
        entries.put(blockId, visibility);
    }

    BlockVisibility remove(String blockId) {
        return entries.remove(blockId);
    }

    void clear() {
        entries.clear();
    }

    /** Creates a detached copy (used for duplication, import and export). */
    public VisibilityProfile copy(String newName) {
        VisibilityProfile copy = new VisibilityProfile(newName);
        copy.entries.putAll(entries);
        return copy;
    }

    /** Builder-style helper for code that constructs profiles outside the manager (loading, importing). */
    public VisibilityProfile with(String blockId, BlockVisibility visibility) {
        entries.put(blockId, visibility);
        return this;
    }
}
