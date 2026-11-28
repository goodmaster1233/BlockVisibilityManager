package com.blockvisibilitymanager.profile;

import com.blockvisibilitymanager.config.ConfigManager;
import com.blockvisibilitymanager.visibility.BlockVisibility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileManagerTest {
    @TempDir
    Path dir;
    private ConfigManager config;
    private ProfileManager profiles;
    private final AtomicInteger changes = new AtomicInteger();

    @BeforeEach
    void setUp() {
        config = new ConfigManager(dir);
        config.load();
        profiles = new ProfileManager(config);
        profiles.addListener(changes::incrementAndGet);
    }

    @Test
    void firstStartHasEmptyDefaultProfile() {
        assertEquals(1, profiles.profiles().size());
        assertEquals("Default", profiles.active().name());
        assertTrue(profiles.active().isEmpty());
        assertTrue(profiles.modificationsEnabled());
    }

    @Test
    void hideToggleRestoreAndClear() {
        assertEquals(2, profiles.hide(List.of("minecraft:stone", "minecraft:glass")));
        assertEquals(BlockVisibility.HIDDEN, profiles.active().get("minecraft:stone"));
        assertEquals(0, profiles.hide(List.of("minecraft:stone")), "already hidden");

        assertFalse(profiles.toggle("minecraft:stone"));
        assertFalse(profiles.active().get("minecraft:stone").enabled());
        assertTrue(profiles.toggle("minecraft:stone"));
        assertTrue(profiles.toggle("minecraft:dirt"), "unlisted block becomes hidden");

        assertEquals(3, profiles.restoreAll());
        assertEquals(3, profiles.active().size(), "restore keeps entries");
        profiles.clearActive();
        assertTrue(profiles.active().isEmpty());
        assertTrue(changes.get() > 0);
    }

    @Test
    void profileLifecycle() {
        profiles.hide(List.of("minecraft:moss_block"));
        VisibilityProfile copy = profiles.duplicateActive("Landscaping");
        assertEquals("Landscaping", profiles.active().name());
        assertNotNull(copy.get("minecraft:moss_block"));

        profiles.renameActive("Garden");
        assertTrue(profiles.find("Garden").isPresent());
        assertTrue(profiles.find("Landscaping").isEmpty());
        assertEquals("blockvisibilitymanager.profile.error.exists", profiles.validateName("default", null));
        assertNull(profiles.validateName("garden", profiles.active()), "renaming to itself (other case) is allowed");

        profiles.create("Redstone");
        assertEquals("Redstone", profiles.active().name());
        assertTrue(profiles.active().isEmpty());

        assertTrue(profiles.delete("Redstone"));
        assertFalse(profiles.find("Redstone").isPresent());
        assertTrue(profiles.delete("Garden"));
        assertFalse(profiles.delete("Default"), "last profile cannot be deleted");
    }

    @Test
    void uniqueNamesForDuplicatesAndImports() {
        VisibilityProfile imported = profiles.addImported(new VisibilityProfile("Default").with("minecraft:stone", BlockVisibility.HIDDEN));
        assertEquals("Default (2)", imported.name());
        assertEquals(1, imported.size());
    }

    @Test
    void switchingProfilesAndGlobalToggleNotifyListeners() {
        profiles.create("Building");
        int before = changes.get();
        profiles.switchTo("Default");
        profiles.setModificationsEnabled(false);
        profiles.setModificationsEnabled(false);
        assertEquals(before + 2, changes.get(), "no-op changes do not notify");
        assertFalse(profiles.modificationsEnabled());
    }
}
