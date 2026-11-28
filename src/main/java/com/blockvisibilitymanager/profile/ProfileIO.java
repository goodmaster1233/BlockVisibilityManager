package com.blockvisibilitymanager.profile;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import com.blockvisibilitymanager.config.ConfigManager;
import com.blockvisibilitymanager.config.ProfileJson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Import / export of single profiles as standalone JSON files:
 * <pre>
 * {
 *   "type": "blockvisibilitymanager:profile",
 *   "formatVersion": 1,
 *   "name": "Landscaping",
 *   "blocks": { "minecraft:moss_block": { "opacity": 0, "enabled": true } }
 * }
 * </pre>
 * Import is lenient (see {@link ProfileJson#readBlocks}); a bare list of block IDs is also accepted.
 */
public final class ProfileIO {
    public static final String TYPE = BlockVisibilityManagerMod.MOD_ID + ":profile";
    public static final int FORMAT_VERSION = 1;

    private ProfileIO() {
    }

    public static Path export(VisibilityProfile profile, Path directory) throws IOException {
        Files.createDirectories(directory);
        String base = sanitizeFileName(profile.name());
        Path target = directory.resolve(base + ".json");
        JsonObject root = new JsonObject();
        root.addProperty("type", TYPE);
        root.addProperty("formatVersion", FORMAT_VERSION);
        root.addProperty("name", profile.name());
        root.add("blocks", ProfileJson.writeBlocks(profile));
        try (Writer writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            ConfigManager.GSON.toJson(root, writer);
        }
        return target;
    }

    public static VisibilityProfile read(Path file) throws IOException {
        JsonElement root;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            root = JsonParser.parseReader(reader);
        } catch (RuntimeException e) {
            throw new IOException("Not valid JSON: " + e.getMessage(), e);
        }
        String fallbackName = stripExtension(file.getFileName().toString());
        VisibilityProfile profile;
        if (root.isJsonArray()) {
            profile = new VisibilityProfile(fallbackName);
            ProfileJson.readBlocks(root, profile);
        } else if (root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();
            String name = obj.has("name") && obj.get("name").isJsonPrimitive() ? obj.get("name").getAsString().trim() : "";
            profile = new VisibilityProfile(name.isEmpty() ? fallbackName : name);
            if (obj.has("blocks")) {
                ProfileJson.readBlocks(obj.get("blocks"), profile);
            } else {
                throw new IOException("No \"blocks\" section found");
            }
        } else {
            throw new IOException("Unsupported JSON content");
        }
        return profile;
    }

    public static List<Path> listJsonFiles(Path directory) {
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return files;
        }
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(files::add);
        } catch (IOException e) {
            BlockVisibilityManagerMod.LOGGER.warn("Could not list {}", directory, e);
        }
        return files;
    }

    static String sanitizeFileName(String name) {
        String cleaned = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (cleaned.isEmpty() || cleaned.chars().allMatch(c -> c == '.')) {
            cleaned = "profile";
        }
        return cleaned;
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
