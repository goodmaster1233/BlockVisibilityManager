package com.blockvisibilitymanager.profile;

import com.blockvisibilitymanager.config.ClientConfig;
import com.blockvisibilitymanager.config.ConfigManager;
import com.blockvisibilitymanager.config.GuiPreferences;
import com.blockvisibilitymanager.visibility.BlockVisibility;
import com.blockvisibilitymanager.visibility.Opacity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Owns the profile list, the active profile and the global on/off switch, and is the only place that mutates them.
 * Every mutation ends in {@link #changed()}, which notifies listeners (the visibility manager re-applies render modes and
 * schedules chunk rebuilds; the config manager schedules a save). Client thread only.
 */
public final class ProfileManager {
    public static final int MAX_NAME_LENGTH = 48;

    private final ConfigManager configManager;
    private final List<Runnable> listeners = new ArrayList<>();

    public ProfileManager(ConfigManager configManager) {
        this.configManager = configManager;
    }

    private ClientConfig config() {
        return configManager.get();
    }

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void changed() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    // ------------------------------------------------------------------------------------------------ global switch

    public boolean modificationsEnabled() {
        return config().modificationsEnabled;
    }

    public void setModificationsEnabled(boolean enabled) {
        if (config().modificationsEnabled != enabled) {
            config().modificationsEnabled = enabled;
            changed();
        }
    }

    // ------------------------------------------------------------------------------------------------ profiles

    public List<VisibilityProfile> profiles() {
        return Collections.unmodifiableList(config().profiles);
    }

    public VisibilityProfile active() {
        ClientConfig config = config();
        for (VisibilityProfile profile : config.profiles) {
            if (profile.name().equals(config.activeProfile)) {
                return profile;
            }
        }
        // Should not happen (the config parser guarantees a valid active profile) - recover gracefully.
        if (config.profiles.isEmpty()) {
            config.profiles.add(new VisibilityProfile(ClientConfig.DEFAULT_PROFILE_NAME));
        }
        VisibilityProfile first = config.profiles.getFirst();
        config.activeProfile = first.name();
        return first;
    }

    public Optional<VisibilityProfile> find(String name) {
        return config().profiles.stream().filter(p -> p.name().equalsIgnoreCase(name)).findFirst();
    }

    public void switchTo(String name) {
        find(name).ifPresent(profile -> {
            if (!profile.name().equals(config().activeProfile)) {
                config().activeProfile = profile.name();
                changed();
            }
        });
    }

    /** Validation used by the name dialogs. Returns null when valid, otherwise a translation key. */
    public String validateName(String name, VisibilityProfile renaming) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            return "blockvisibilitymanager.profile.error.empty";
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            return "blockvisibilitymanager.profile.error.too_long";
        }
        Optional<VisibilityProfile> existing = find(trimmed);
        if (existing.isPresent() && existing.get() != renaming) {
            return "blockvisibilitymanager.profile.error.exists";
        }
        return null;
    }

    public String uniqueName(String base) {
        String trimmed = base == null || base.isBlank() ? "Profile" : base.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            trimmed = trimmed.substring(0, MAX_NAME_LENGTH);
        }
        String candidate = trimmed;
        for (int i = 2; find(candidate).isPresent(); i++) {
            String suffix = " (" + i + ")";
            candidate = trimmed.substring(0, Math.min(trimmed.length(), MAX_NAME_LENGTH - suffix.length())) + suffix;
        }
        return candidate;
    }

    /** Creates an empty profile and makes it active. */
    public VisibilityProfile create(String name) {
        VisibilityProfile profile = new VisibilityProfile(uniqueName(name));
        config().profiles.add(profile);
        config().activeProfile = profile.name();
        changed();
        return profile;
    }

    public void renameActive(String newName) {
        VisibilityProfile active = active();
        String trimmed = newName.trim();
        if (validateName(trimmed, active) != null) {
            return;
        }
        active.setName(trimmed);
        config().activeProfile = trimmed;
        changed();
    }

    /** Duplicates the active profile under a new name and makes the copy active. */
    public VisibilityProfile duplicateActive(String newName) {
        VisibilityProfile copy = active().copy(uniqueName(newName));
        config().profiles.add(copy);
        config().activeProfile = copy.name();
        changed();
        return copy;
    }

    /** Deletes a profile. The last remaining profile cannot be deleted. */
    public boolean delete(String name) {
        ClientConfig config = config();
        if (config.profiles.size() <= 1) {
            return false;
        }
        Optional<VisibilityProfile> target = find(name);
        if (target.isEmpty()) {
            return false;
        }
        int index = config.profiles.indexOf(target.get());
        config.profiles.remove(index);
        if (target.get().name().equals(config.activeProfile)) {
            config.activeProfile = config.profiles.get(Math.max(0, index - 1)).name();
        }
        changed();
        return true;
    }

    /** Adds an imported profile (renamed if the name is taken) and makes it active. */
    public VisibilityProfile addImported(VisibilityProfile imported) {
        VisibilityProfile profile = imported.copy(uniqueName(imported.name()));
        config().profiles.add(profile);
        config().activeProfile = profile.name();
        changed();
        return profile;
    }

    // ------------------------------------------------------------------------------------------------ entries (active profile)

    /** Hides the given block types (adds them, or re-enables existing entries at opacity 0). */
    public int hide(Collection<String> blockIds) {
        VisibilityProfile active = active();
        int count = 0;
        for (String id : blockIds) {
            BlockVisibility current = active.get(id);
            if (current == null || !current.enabled() || current.opacity() != Opacity.INVISIBLE) {
                active.put(id, BlockVisibility.HIDDEN);
                count++;
            }
        }
        if (count > 0) {
            changed();
        }
        return count;
    }

    /** Switches entries on or off (the per-entry visibility toggle). Unknown IDs are ignored. */
    public int setEnabled(Collection<String> blockIds, boolean enabled) {
        VisibilityProfile active = active();
        int count = 0;
        for (String id : blockIds) {
            BlockVisibility current = active.get(id);
            if (current != null && current.enabled() != enabled) {
                active.put(id, current.withEnabled(enabled));
                count++;
            }
        }
        if (count > 0) {
            changed();
        }
        return count;
    }

    /** "Restore all": switches every entry off but keeps it in the list. */
    public int restoreAll() {
        return setEnabled(new ArrayList<>(active().entries().keySet()), false);
    }

    public int remove(Collection<String> blockIds) {
        VisibilityProfile active = active();
        int count = 0;
        for (String id : blockIds) {
            if (active.remove(id) != null) {
                count++;
            }
        }
        if (count > 0) {
            changed();
        }
        return count;
    }

    public void clearActive() {
        VisibilityProfile active = active();
        if (!active.isEmpty()) {
            active.clear();
            changed();
        }
    }

    /**
     * Keybind toggle for a whole block type: not listed -> hidden; listed -> flip its per-entry toggle.
     *
     * @return true if the block is hidden afterwards
     */
    public boolean toggle(String blockId) {
        VisibilityProfile active = active();
        BlockVisibility current = active.get(blockId);
        boolean hiddenAfter;
        if (current == null) {
            active.put(blockId, BlockVisibility.HIDDEN);
            hiddenAfter = true;
        } else if (current.enabled() && current.opacity() < Opacity.VISIBLE) {
            active.put(blockId, current.withEnabled(false));
            hiddenAfter = false;
        } else {
            active.put(blockId, current.withEnabled(true).withOpacity(Math.min(current.opacity(), Opacity.INVISIBLE)));
            hiddenAfter = true;
        }
        changed();
        return hiddenAfter;
    }

    // ------------------------------------------------------------------------------------------------ GUI preferences

    public GuiPreferences guiPreferences() {
        return config().gui;
    }

    /** GUI preferences only need saving - they do not affect rendering. */
    public void guiPreferencesChanged() {
        configManager.markDirty();
    }

    public static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
