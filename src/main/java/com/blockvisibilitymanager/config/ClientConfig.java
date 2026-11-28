package com.blockvisibilitymanager.config;

import com.blockvisibilitymanager.profile.VisibilityProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory model of {@code config/blockvisibilitymanager/config.json}.
 * <pre>
 * {
 *   "formatVersion": 1,
 *   "modificationsEnabled": true,          // global toggle
 *   "activeProfile": "Default",            // last selected profile
 *   "gui": { "sort": "NAME_ASC", "visibilityFilter": "ALL", "modFilter": "", "search": "" },
 *   "profiles": [
 *     { "name": "Default", "blocks": {} },
 *     { "name": "Landscaping", "blocks": { "minecraft:moss_block": { "opacity": 0, "enabled": true } } }
 *   ]
 * }
 * </pre>
 * {@code opacity} is a percentage (0 = invisible ... 100 = visible) so partial transparency can be added later without
 * a format change; {@code enabled} is the per-entry visibility toggle.
 */
public final class ClientConfig {
    public static final int FORMAT_VERSION = 1;
    public static final String DEFAULT_PROFILE_NAME = "Default";

    public boolean modificationsEnabled = true;
    public String activeProfile = DEFAULT_PROFILE_NAME;
    public GuiPreferences gui = new GuiPreferences();
    public final List<VisibilityProfile> profiles = new ArrayList<>();

    /** The first-install state: one empty "Default" profile, so nothing is hidden until the player chooses to. */
    public static ClientConfig createDefault() {
        ClientConfig config = new ClientConfig();
        config.profiles.add(new VisibilityProfile(DEFAULT_PROFILE_NAME));
        return config;
    }
}
