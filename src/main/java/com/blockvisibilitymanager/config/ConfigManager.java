package com.blockvisibilitymanager.config;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import com.blockvisibilitymanager.profile.VisibilityProfile;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Loads and saves {@link ClientConfig}. Saving is automatic: every change marks the config dirty and it is written a
 * short moment later (debounced, so dragging through many toggles produces one write), plus immediately when the GUI
 * closes and when the game shuts down. Writes go to a temp file first and are then moved into place, so a crash
 * mid-write cannot corrupt the config. A config that cannot be parsed is backed up and replaced with defaults.
 */
public final class ConfigManager {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int SAVE_DELAY_TICKS = 20;

    private final Path directory;
    private final Path file;
    private final Path exportDirectory;
    private ClientConfig config = ClientConfig.createDefault();
    private int saveCountdown = -1;

    public ConfigManager() {
        this(FMLPaths.CONFIGDIR.get().resolve(BlockVisibilityManagerMod.MOD_ID));
    }

    public ConfigManager(Path directory) {
        this.directory = directory;
        this.file = directory.resolve("config.json");
        this.exportDirectory = directory.resolve("profiles");
    }

    public ClientConfig get() {
        return config;
    }

    public Path file() {
        return file;
    }

    /** Folder used for profile export / import. */
    public Path exportDirectory() {
        return exportDirectory;
    }

    public void load() {
        if (!Files.exists(file)) {
            config = ClientConfig.createDefault();
            BlockVisibilityManagerMod.LOGGER.info("No config found, created default profile at {}", file);
            saveNow();
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            config = parse(root);
            BlockVisibilityManagerMod.LOGGER.info("Loaded {} visibility profile(s), active profile '{}'",
                    config.profiles.size(), config.activeProfile);
        } catch (Exception e) {
            BlockVisibilityManagerMod.LOGGER.error("Could not read {}, backing it up and using defaults", file, e);
            backupBrokenFile();
            config = ClientConfig.createDefault();
            saveNow();
        }
    }

    /** Requests a save on a later tick. */
    public void markDirty() {
        saveCountdown = SAVE_DELAY_TICKS;
    }

    /** Called every client tick. */
    public void tick() {
        if (saveCountdown > 0 && --saveCountdown == 0) {
            saveNow();
        }
    }

    public void saveIfDirty() {
        if (saveCountdown > 0) {
            saveNow();
        }
    }

    public void saveNow() {
        saveCountdown = -1;
        try {
            Files.createDirectories(directory);
            Path tmp = directory.resolve("config.json.tmp");
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(serialize(config), writer);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            BlockVisibilityManagerMod.LOGGER.error("Failed to save {}", file, e);
        }
    }

    private void backupBrokenFile() {
        try {
            Path backup = directory.resolve("config.broken-" + System.currentTimeMillis() + ".json");
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            BlockVisibilityManagerMod.LOGGER.warn("Broken config copied to {}", backup);
        } catch (IOException e) {
            BlockVisibilityManagerMod.LOGGER.error("Could not back up broken config", e);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // JSON mapping
    // ---------------------------------------------------------------------------------------------------------------

    static JsonObject serialize(ClientConfig config) {
        JsonObject root = new JsonObject();
        root.addProperty("formatVersion", ClientConfig.FORMAT_VERSION);
        root.addProperty("modificationsEnabled", config.modificationsEnabled);
        root.addProperty("activeProfile", config.activeProfile);

        JsonObject gui = new JsonObject();
        gui.addProperty("sort", config.gui.sortMode.name());
        gui.addProperty("visibilityFilter", config.gui.visibilityFilter.name());
        gui.addProperty("modFilter", config.gui.modFilter);
        gui.addProperty("search", config.gui.lastSearch);
        root.add("gui", gui);

        JsonArray profiles = new JsonArray();
        for (VisibilityProfile profile : config.profiles) {
            JsonObject obj = new JsonObject();
            obj.addProperty("name", profile.name());
            obj.add("blocks", ProfileJson.writeBlocks(profile));
            profiles.add(obj);
        }
        root.add("profiles", profiles);
        return root;
    }

    static ClientConfig parse(JsonElement rootElement) {
        if (rootElement == null || !rootElement.isJsonObject()) {
            throw new IllegalArgumentException("Config root is not a JSON object");
        }
        JsonObject root = rootElement.getAsJsonObject();
        int version = getInt(root, "formatVersion", ClientConfig.FORMAT_VERSION);
        if (version > ClientConfig.FORMAT_VERSION) {
            BlockVisibilityManagerMod.LOGGER.warn("Config was written by a newer version (format {}); unknown data may be ignored", version);
        }

        ClientConfig config = new ClientConfig();
        config.modificationsEnabled = getBoolean(root, "modificationsEnabled", true);
        config.activeProfile = getString(root, "activeProfile", ClientConfig.DEFAULT_PROFILE_NAME);

        if (root.has("gui") && root.get("gui").isJsonObject()) {
            JsonObject gui = root.getAsJsonObject("gui");
            config.gui.sortMode = getEnum(gui, "sort", GuiPreferences.SortMode.class, GuiPreferences.SortMode.NAME_ASC);
            config.gui.visibilityFilter = getEnum(gui, "visibilityFilter", GuiPreferences.VisibilityFilter.class,
                    GuiPreferences.VisibilityFilter.ALL);
            config.gui.modFilter = getString(gui, "modFilter", "");
            config.gui.lastSearch = getString(gui, "search", "");
        }

        Set<String> seenNames = new HashSet<>();
        if (root.has("profiles") && root.get("profiles").isJsonArray()) {
            for (JsonElement element : root.getAsJsonArray("profiles")) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject obj = element.getAsJsonObject();
                String name = getString(obj, "name", "").trim();
                if (name.isEmpty()) {
                    name = "Profile";
                }
                String unique = name;
                for (int i = 2; !seenNames.add(unique.toLowerCase(Locale.ROOT)); i++) {
                    unique = name + " (" + i + ")";
                }
                VisibilityProfile profile = new VisibilityProfile(unique);
                int skipped = ProfileJson.readBlocks(obj.get("blocks"), profile);
                if (skipped > 0) {
                    BlockVisibilityManagerMod.LOGGER.warn("Profile '{}': skipped {} invalid entries", unique, skipped);
                }
                config.profiles.add(profile);
            }
        }
        if (config.profiles.isEmpty()) {
            config.profiles.add(new VisibilityProfile(ClientConfig.DEFAULT_PROFILE_NAME));
        }
        String active = config.activeProfile;
        if (config.profiles.stream().noneMatch(p -> p.name().equals(active))) {
            config.activeProfile = config.profiles.getFirst().name();
        }
        return config;
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        try {
            return obj.has(key) ? obj.get(key).getAsInt() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean fallback) {
        try {
            return obj.has(key) ? obj.get(key).getAsBoolean() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        try {
            return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static <E extends Enum<E>> E getEnum(JsonObject obj, String key, Class<E> type, E fallback) {
        String value = getString(obj, key, null);
        if (value == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
