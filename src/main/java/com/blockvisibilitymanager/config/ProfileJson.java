package com.blockvisibilitymanager.config;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import com.blockvisibilitymanager.profile.VisibilityProfile;
import com.blockvisibilitymanager.visibility.BlockVisibility;
import com.blockvisibilitymanager.visibility.Opacity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * JSON (de)serialisation of profile block entries, shared by the config file and profile import/export.
 * <p>
 * Reading is deliberately lenient: unparseable entries are skipped with a warning instead of failing the whole file,
 * and IDs of blocks that are not installed are kept as-is.
 */
public final class ProfileJson {
    private ProfileJson() {
    }

    public static JsonObject writeBlocks(VisibilityProfile profile) {
        JsonObject blocks = new JsonObject();
        for (Map.Entry<String, BlockVisibility> entry : profile.entries().entrySet()) {
            JsonObject value = new JsonObject();
            value.addProperty("opacity", entry.getValue().opacity());
            value.addProperty("enabled", entry.getValue().enabled());
            blocks.add(entry.getKey(), value);
        }
        return blocks;
    }

    /**
     * Reads block entries into {@code target}. Accepts:
     * <ul>
     *     <li>{@code {"ns:id": {"opacity": 0, "enabled": true}}} (current format)</li>
     *     <li>{@code {"ns:id": false}} / {@code {"ns:id": 0}} (shorthand: a "visible" flag, or an opacity)</li>
     *     <li>{@code ["ns:id", ...]} (plain list of hidden IDs)</li>
     * </ul>
     *
     * @return number of entries skipped because they were invalid
     */
    public static int readBlocks(JsonElement json, VisibilityProfile target) {
        int skipped = 0;
        if (json == null || json.isJsonNull()) {
            return 0;
        }
        if (json.isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray()) {
                boolean isString = element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
                String id = normalizeId(isString ? element.getAsString() : null);
                if (id == null) {
                    skipped++;
                    continue;
                }
                target.with(id, BlockVisibility.HIDDEN);
            }
            return skipped;
        }
        if (!json.isJsonObject()) {
            return 1;
        }
        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject().entrySet()) {
            String id = normalizeId(entry.getKey());
            BlockVisibility visibility = id == null ? null : readVisibility(entry.getValue());
            if (visibility == null) {
                BlockVisibilityManagerMod.LOGGER.warn("Skipping invalid block visibility entry '{}'", entry.getKey());
                skipped++;
                continue;
            }
            target.with(id, visibility);
        }
        return skipped;
    }

    private static BlockVisibility readVisibility(JsonElement value) {
        try {
            if (value.isJsonObject()) {
                JsonObject obj = value.getAsJsonObject();
                int opacity = obj.has("opacity") ? obj.get("opacity").getAsInt() : Opacity.INVISIBLE;
                boolean enabled = !obj.has("enabled") || obj.get("enabled").getAsBoolean();
                return new BlockVisibility(opacity, enabled);
            }
            if (value.isJsonPrimitive()) {
                JsonPrimitive primitive = value.getAsJsonPrimitive();
                if (primitive.isBoolean()) {
                    // true = "visible" in the shorthand, matching the semantics of a visibility flag
                    return primitive.getAsBoolean() ? new BlockVisibility(Opacity.INVISIBLE, false) : BlockVisibility.HIDDEN;
                }
                if (primitive.isNumber()) {
                    return new BlockVisibility(primitive.getAsInt(), true);
                }
            }
        } catch (RuntimeException ignored) {
            // fall through to "invalid"
        }
        return null;
    }

    /** Normalises an ID string ({@code "stone"} -> {@code "minecraft:stone"}); returns null if it is not a valid ID. */
    public static String normalizeId(String raw) {
        if (raw == null) {
            return null;
        }
        ResourceLocation location = ResourceLocation.tryParse(raw.trim());
        return location == null ? null : location.toString();
    }
}
