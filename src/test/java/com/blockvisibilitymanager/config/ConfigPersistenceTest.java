package com.blockvisibilitymanager.config;

import com.blockvisibilitymanager.profile.ProfileIO;
import com.blockvisibilitymanager.profile.ProfileManager;
import com.blockvisibilitymanager.profile.VisibilityProfile;
import com.blockvisibilitymanager.visibility.BlockVisibility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigPersistenceTest {
    @TempDir
    Path dir;

    @Test
    void everythingSurvivesASaveLoadRoundTrip() {
        ConfigManager config = new ConfigManager(dir);
        config.load();
        ProfileManager profiles = new ProfileManager(config);
        profiles.hide(List.of("minecraft:stone", "othermod:missing_block"));
        profiles.setEnabled(List.of("minecraft:stone"), false);
        profiles.create("Landscaping");
        profiles.hide(List.of("minecraft:azalea_leaves"));
        profiles.setModificationsEnabled(false);
        profiles.guiPreferences().sortMode = GuiPreferences.SortMode.ID_ASC;
        profiles.guiPreferences().visibilityFilter = GuiPreferences.VisibilityFilter.HIDDEN;
        profiles.guiPreferences().modFilter = "minecraft";
        profiles.guiPreferences().lastSearch = "leaves";
        config.saveNow();

        ConfigManager reloaded = new ConfigManager(dir);
        reloaded.load();
        ClientConfig c = reloaded.get();
        assertFalse(c.modificationsEnabled);
        assertEquals("Landscaping", c.activeProfile);
        assertEquals(2, c.profiles.size());
        VisibilityProfile def = c.profiles.get(0);
        assertEquals(new BlockVisibility(0, false), def.get("minecraft:stone"));
        assertNotNull(def.get("othermod:missing_block"), "IDs of blocks that are not installed are preserved");
        assertEquals(BlockVisibility.HIDDEN, c.profiles.get(1).get("minecraft:azalea_leaves"));
        assertEquals(GuiPreferences.SortMode.ID_ASC, c.gui.sortMode);
        assertEquals(GuiPreferences.VisibilityFilter.HIDDEN, c.gui.visibilityFilter);
        assertEquals("minecraft", c.gui.modFilter);
        assertEquals("leaves", c.gui.lastSearch);
    }

    @Test
    void invalidEntriesAreSkippedAndBadActiveProfileIsRepaired() throws IOException {
        Files.writeString(dir.resolve("config.json"), """
                {
                  "formatVersion": 1,
                  "activeProfile": "Does Not Exist",
                  "gui": { "sort": "NOT_A_SORT" },
                  "profiles": [
                    { "name": "A", "blocks": {
                        "minecraft:stone": { "opacity": 0, "enabled": true },
                        "Invalid Id!!": { "opacity": 0 },
                        "minecraft:dirt": "garbage",
                        "glass": false
                    } },
                    { "name": "a", "blocks": {} }
                  ]
                }
                """);
        ConfigManager config = new ConfigManager(dir);
        config.load();
        ClientConfig c = config.get();
        assertEquals("A", c.activeProfile);
        assertEquals(GuiPreferences.SortMode.NAME_ASC, c.gui.sortMode);
        VisibilityProfile a = c.profiles.get(0);
        assertEquals(2, a.size());
        assertEquals(BlockVisibility.HIDDEN, a.get("minecraft:stone"));
        assertEquals(new BlockVisibility(0, true), a.get("minecraft:glass"), "short IDs are normalised, false = hidden");
        assertEquals("a (2)", c.profiles.get(1).name(), "duplicate names are made unique");
    }

    @Test
    void unreadableConfigIsBackedUpAndReplaced() throws IOException {
        Files.writeString(dir.resolve("config.json"), "{ broken");
        ConfigManager config = new ConfigManager(dir);
        config.load();
        assertEquals(1, config.get().profiles.size());
        try (Stream<Path> files = Files.list(dir)) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().startsWith("config.broken-")));
        }
    }

    @Test
    void profileExportImportRoundTrip() throws IOException {
        VisibilityProfile profile = new VisibilityProfile("My: Profile?")
                .with("minecraft:moss_block", BlockVisibility.HIDDEN)
                .with("minecraft:glass", new BlockVisibility(0, false));
        Path file = ProfileIO.export(profile, dir.resolve("profiles"));
        assertEquals("My_ Profile_.json", file.getFileName().toString(), "file name is sanitised");
        VisibilityProfile read = ProfileIO.read(file);
        assertEquals("My: Profile?", read.name());
        assertEquals(profile.entries(), read.entries());
        assertEquals(List.of(file), ProfileIO.listJsonFiles(dir.resolve("profiles")));
    }

    @Test
    void importAcceptsPlainIdListAndRejectsGarbage() throws IOException {
        Path list = dir.resolve("xray.json");
        Files.writeString(list, "[\"minecraft:stone\", \"deepslate\", 5]");
        VisibilityProfile read = ProfileIO.read(list);
        assertEquals("xray", read.name());
        assertEquals(2, read.size());

        Path bad = dir.resolve("bad.json");
        Files.writeString(bad, "not json at all {");
        assertThrows(IOException.class, () -> ProfileIO.read(bad));
    }
}
