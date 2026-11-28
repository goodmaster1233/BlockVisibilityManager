package com.blockvisibilitymanager.devtest;

import com.blockvisibilitymanager.BvmClient;
import com.blockvisibilitymanager.client.KeybindHandler;
import com.blockvisibilitymanager.compat.CompatStatus;
import com.blockvisibilitymanager.gui.BlockVisibilityScreen;
import com.blockvisibilitymanager.gui.widget.ScrollingListWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.blockvisibilitymanager.profile.ProfileIO;
import com.blockvisibilitymanager.profile.ProfileManager;
import com.blockvisibilitymanager.profile.VisibilityProfile;
import com.blockvisibilitymanager.render.ChunkRebuildScheduler;
import com.blockvisibilitymanager.visibility.BlockVisibility;
import com.blockvisibilitymanager.visibility.RenderVisibility;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Development-only automated in-game test (excluded from the release jar). Started with
 * {@code -Pbvm_selftest=<scenario>[:tag]}. Scenarios:
 * <ul>
 *     <li>{@code full} - creates a superflat test world, builds a test scene, toggles visibility through the public
 *     manager API, takes screenshots and runs functional checks (collision, interaction, ray tracing, particles,
 *     config persistence, profile operations), then quits;</li>
 *     <li>{@code persist} - run after {@code full}: verifies the config written by the previous run was loaded;</li>
 *     <li>{@code multiplayer} - like {@code full} but on a server joined via {@code --quickPlayMultiplayer};</li>
 *     <li>{@code perf} - creates a normal-terrain world and measures full chunk rebuild time with and without hiding.</li>
 * </ul>
 * Results are written to {@code <gamedir>/bvm-selftest/<tag>-results.txt}; screenshots to {@code screenshots/}.
 */
public final class SelfTest {
    private static final Logger LOG = LoggerFactory.getLogger("BVM-SelfTest");
    private static final String WORLD = "bvm-selftest";

    /** Blocks exercised by the visual test, as requested in the spec. */
    static final String[] TEST_BLOCKS = {
            "minecraft:moss_block", "minecraft:azalea_leaves", "minecraft:flowering_azalea_leaves", "minecraft:glass",
            "minecraft:stone", "minecraft:grass_block", "minecraft:chest", "minecraft:oak_fence", "minecraft:oak_stairs"
    };

    private static String scenario;
    private static String tag;
    private static final List<Step> STEPS = new ArrayList<>();
    private static int stepIndex;
    private static int stepTicks;
    private static int passed;
    private static int failed;
    private static PrintWriter results;
    private static Path outDir;

    private interface Step {
        /** @return true when the step is complete */
        boolean tick(Minecraft mc, int ticksInStep);
    }

    private SelfTest() {
    }

    public static void start(String spec) {
        String[] parts = spec.split(":", 2);
        scenario = parts[0];
        tag = parts.length > 1 ? parts[1] : scenario;
        NeoForge.EVENT_BUS.addListener(SelfTest::onTick);
        switch (scenario) {
            case "full" -> scriptFull(false);
            case "multiplayer" -> scriptFull(true);
            case "persist" -> scriptPersist();
            case "perf" -> scriptPerf();
            default -> LOG.error("Unknown self-test scenario {}", scenario);
        }
        LOG.info("Self test '{}' (tag {}) scheduled with {} steps", scenario, tag, STEPS.size());
    }

    // ------------------------------------------------------------------------------------------------------------
    // Engine
    // ------------------------------------------------------------------------------------------------------------

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (stepIndex >= STEPS.size()) {
            return;
        }
        if (results == null) {
            try {
                outDir = mc.gameDirectory.toPath().resolve("bvm-selftest");
                Files.createDirectories(outDir);
                results = new PrintWriter(Files.newBufferedWriter(outDir.resolve(tag + "-results.txt"), StandardCharsets.UTF_8), true);
                results.println("Block Visibility Manager self test: scenario=" + scenario + " tag=" + tag);
                results.println("sodiumPresent=" + CompatStatus.isSodiumPresent() + " sodiumHookMissing=" + CompatStatus.isSodiumHookMissing()
                        + " irisPresent=" + CompatStatus.isIrisPresent());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        try {
            if (STEPS.get(stepIndex).tick(mc, stepTicks++)) {
                stepIndex++;
                stepTicks = 0;
            }
        } catch (Throwable t) {
            LOG.error("Self test step {} crashed", stepIndex, t);
            record(false, "step " + stepIndex + " threw " + t);
            stepIndex++;
            stepTicks = 0;
        }
    }

    private static void record(boolean ok, String description) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        String line = (ok ? "PASS " : "FAIL ") + description;
        LOG.info(line);
        if (results != null) {
            results.println(line);
        }
    }

    private static void note(String text) {
        LOG.info(text);
        if (results != null) {
            results.println("NOTE " + text);
        }
    }

    private static void add(Step step) {
        STEPS.add(step);
    }

    private static void run(Runnable action) {
        add((mc, t) -> {
            action.run();
            return true;
        });
    }

    private static void waitTicks(int ticks) {
        add((mc, t) -> t >= ticks);
    }

    private static void waitFor(String description, BooleanSupplier condition, int timeoutTicks) {
        add((mc, t) -> {
            if (condition.getAsBoolean()) {
                return true;
            }
            if (t >= timeoutTicks) {
                record(false, "timed out waiting for " + description);
                return true;
            }
            return false;
        });
    }

    private static void check(String description, BooleanSupplier condition) {
        run(() -> record(condition.getAsBoolean(), description));
    }

    private static void command(String command) {
        run(() -> Minecraft.getInstance().player.connection.sendCommand(command));
    }

    /** Waits until vanilla's compile queue is empty (and at least a few frames passed for Sodium). */
    private static void waitForChunks() {
        waitTicks(10);
        waitFor("chunk rebuilds", () -> Minecraft.getInstance().levelRenderer.hasRenderedAllSections(), 400);
        waitTicks(30);
    }

    private static void screenshot(String name) {
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            String file = "bvm_" + tag + "_" + name + ".png";
            Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> {
            });
            note("screenshot " + file);
        });
    }

    /** Average luminance (0-255) of a rectangle of the last frame, given as fractions of the screen size. */
    private static double luminance(double x0, double y0, double x1, double y1) {
        Minecraft mc = Minecraft.getInstance();
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int ax = (int) (x0 * image.getWidth()), bx = (int) (x1 * image.getWidth());
            int ay = (int) (y0 * image.getHeight()), by = (int) (y1 * image.getHeight());
            double sum = 0;
            int count = 0;
            for (int y = ay; y < by; y += 2) {
                for (int x = ax; x < bx; x += 2) {
                    int abgr = image.getPixelRGBA(x, y);
                    int r = abgr & 0xFF, g = (abgr >> 8) & 0xFF, b = (abgr >> 16) & 0xFF;
                    sum += 0.299 * r + 0.587 * g + 0.114 * b;
                    count++;
                }
            }
            return count == 0 ? 0 : sum / count;
        }
    }

    private static void finish() {
        run(() -> {
            note("finished: " + passed + " passed, " + failed + " failed");
            results.println("RESULT " + (failed == 0 ? "SUCCESS" : "FAILURE") + " passed=" + passed + " failed=" + failed);
            results.flush();
            Minecraft.getInstance().stop();
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // Shared steps
    // ------------------------------------------------------------------------------------------------------------

    private static void prepareOptions() {
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.options.pauseOnLostFocus = false;
            mc.options.onboardAccessibility = false;
            mc.options.renderDistance().set(8);
            mc.options.ambientOcclusion().set(true);
            mc.options.fov().set(70);
            mc.options.save();
        });
    }

    private static void createWorld(boolean flat) {
        waitFor("title screen", () -> {
            Minecraft mc = Minecraft.getInstance();
            return mc.getOverlay() == null && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen);
        }, 2400);
        prepareOptions();
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            Path save = mc.gameDirectory.toPath().resolve("saves").resolve(WORLD);
            deleteRecursively(save);
            LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                    new GameRules(), WorldDataConfiguration.DEFAULT);
            WorldOptions options = new WorldOptions(20241124L, false, false);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, options,
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(flat ? WorldPresets.FLAT : WorldPresets.NORMAL).value().createWorldDimensions(),
                    new TitleScreen());
        });
        waitFor("world join", () -> Minecraft.getInstance().level != null && Minecraft.getInstance().player != null
                && Minecraft.getInstance().screen == null, 2400);
        waitTicks(60);
    }

    private static void teleport(double x, double y, double z, float yaw, float pitch) {
        command(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.player.getAbilities().flying = true;
        });
        waitTicks(10);
    }

    private static void buildScene() {
        command("gamerule doDaylightCycle false");
        command("gamerule doWeatherCycle false");
        command("gamerule doMobSpawning false");
        command("time set 6000");
        command("weather clear");
        command("kill @e[type=!minecraft:player]");
        // Row A: 3x3 ground patches of each test block, embedded in the surface (z 0..2).
        // Row B: "sandwiches" gold / test block / gold with a gold neighbour to the east (z 5).
        for (int i = 0; i < TEST_BLOCKS.length; i++) {
            int x = i * 4;
            String block = TEST_BLOCKS[i].equals("minecraft:oak_stairs") ? "minecraft:oak_stairs[facing=east]" : TEST_BLOCKS[i];
            command("fill " + x + " -61 0 " + (x + 2) + " -61 2 " + block);
            command("setblock " + (x + 1) + " -60 5 minecraft:gold_block");
            command("setblock " + (x + 1) + " -59 5 " + block);
            command("setblock " + (x + 1) + " -58 5 minecraft:gold_block");
            command("setblock " + (x + 2) + " -59 5 minecraft:gold_block");
        }
        // Row C: multi-state blocks, waterlogged block, thick hidden volume with ores, connected fences.
        command("setblock 0 -60 10 minecraft:oak_stairs[facing=north]");
        command("setblock 1 -60 10 minecraft:oak_stairs[facing=east,half=top]");
        command("setblock 2 -60 10 minecraft:oak_stairs[facing=south,shape=outer_left]");
        command("setblock 3 -60 10 minecraft:oak_stairs[facing=west]");
        command("fill 6 -62 9 8 -61 11 minecraft:water");
        command("setblock 7 -61 10 minecraft:oak_fence[waterlogged=true]");
        command("fill 12 -60 9 16 -56 13 minecraft:stone");
        command("setblock 14 -58 11 minecraft:diamond_ore");
        command("setblock 12 -56 9 minecraft:gold_ore");
        command("setblock 13 -59 11 minecraft:redstone_ore");
        command("fill 20 -60 11 27 -60 11 minecraft:oak_fence");
        command("setblock 30 -60 11 minecraft:chest[facing=south]");
        command("setblock 31 -60 11 minecraft:oak_sign[rotation=0]");
        waitTicks(40);
    }

    private static final double OVERVIEW_X = 16.5, OVERVIEW_Y = -49, OVERVIEW_Z = -12;

    private static void overview() {
        teleport(OVERVIEW_X, OVERVIEW_Y, OVERVIEW_Z, 0f, 32f);
    }

    private static void setHidden(String profileName, String... ids) {
        run(() -> {
            ProfileManager profiles = BvmClient.profiles();
            if (profiles.find(profileName).isEmpty()) {
                profiles.create(profileName);
            } else {
                profiles.switchTo(profileName);
            }
            profiles.clearActive();
            profiles.hide(List.of(ids));
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // Scenario: full / multiplayer
    // ------------------------------------------------------------------------------------------------------------

    private static void scriptFull(boolean multiplayer) {
        if (multiplayer) {
            waitFor("multiplayer join", () -> Minecraft.getInstance().level != null && Minecraft.getInstance().player != null, 3600);
            prepareOptions();
            waitTicks(100);
            check("connected to a server that does not have the mod", () -> !Minecraft.getInstance().isLocalServer());
        } else {
            createWorld(true);
        }
        // Start from a neutral state (the dev config persists between runs - that is the persistence feature).
        run(() -> {
            ProfileManager profiles = BvmClient.profiles();
            profiles.setModificationsEnabled(true);
            if (profiles.find("Default").isEmpty()) {
                profiles.create("Default");
            }
            for (VisibilityProfile profile : List.copyOf(profiles.profiles())) {
                if (!profile.name().equals("Default")) {
                    profiles.delete(profile.name());
                }
            }
            profiles.switchTo("Default");
            profiles.clearActive();
        });
        check("default profile exists and hides nothing", () -> BvmClient.profiles().find("Default").isPresent()
                && !RenderVisibility.isActive());
        check("fresh install creates one empty 'Default' profile", () -> {
            try {
                Path tmp = Files.createTempDirectory("bvm-fresh");
                var fresh = new com.blockvisibilitymanager.config.ConfigManager(tmp);
                fresh.load();
                var cfg = fresh.get();
                boolean ok = cfg.profiles.size() == 1 && cfg.profiles.getFirst().name().equals("Default")
                        && cfg.profiles.getFirst().isEmpty() && cfg.modificationsEnabled && Files.exists(fresh.file());
                deleteRecursively(tmp);
                return ok;
            } catch (IOException e) {
                return false;
            }
        });
        check("corrupt config is backed up and replaced by defaults", () -> {
            try {
                Path tmp = Files.createTempDirectory("bvm-corrupt");
                Files.writeString(tmp.resolve("config.json"), "{ this is not json");
                var broken = new com.blockvisibilitymanager.config.ConfigManager(tmp);
                broken.load();
                boolean backedUp;
                try (Stream<Path> files = Files.list(tmp)) {
                    backedUp = files.anyMatch(p -> p.getFileName().toString().startsWith("config.broken-"));
                }
                boolean ok = backedUp && broken.get().profiles.size() == 1;
                deleteRecursively(tmp);
                return ok;
            } catch (IOException e) {
                return false;
            }
        });
        buildScene();
        run(() -> Minecraft.getInstance().options.hideGui = true);
        overview();
        waitForChunks();
        screenshot("01_baseline");
        run(() -> note("baseline luminance ground=" + fmt(luminance(0.05, 0.55, 0.95, 0.95))));

        // ---- hide every test block type
        setHidden("SelfTest", TEST_BLOCKS);
        waitFor("rebuild scan", ChunkRebuildScheduler::isIdle, 400);
        run(() -> note("rebuild scan marked " + ChunkRebuildScheduler.lastSectionsMarked + " sections, "
                + ChunkRebuildScheduler.lastScanNanos / 1000 + " us of scanning spread over ticks"));
        check("rebuild scheduler marked only a subset of sections", () -> ChunkRebuildScheduler.lastSectionsMarked > 0);
        waitForChunks();
        screenshot("02_all_hidden");
        run(() -> note("all-hidden luminance ground=" + fmt(luminance(0.05, 0.55, 0.95, 0.95))));
        check("world data unchanged: grass still grass on the client", () ->
                Minecraft.getInstance().level.getBlockState(new BlockPos(-5, -61, -5)).is(Blocks.GRASS_BLOCK));
        check("world data unchanged: chest still present", () ->
                Minecraft.getInstance().level.getBlockState(new BlockPos(30, -60, 11)).is(Blocks.CHEST));
        check("render filter maps hidden grass to air", () ->
                RenderVisibility.filter(Blocks.GRASS_BLOCK.defaultBlockState()).isAir());
        check("render filter keeps water of hidden waterlogged fence", () -> RenderVisibility.filter(
                Minecraft.getInstance().level.getBlockState(new BlockPos(7, -61, 10))).is(Blocks.WATER));

        // ---- close-ups
        teleport(4.5, -55.5, -3.5, 0f, 45f);
        waitForChunks();
        screenshot("03_closeup_ground_hidden");
        teleport(6.5, -48, 3.5, 0f, 90f);
        waitForChunks();
        screenshot("03b_topdown_hidden");
        run(SelfTest::dumpLightGrid);
        teleport(14.5, -54, 4, 0f, 30f);
        waitForChunks();
        screenshot("04_closeup_cube_hidden");

        // ---- global pause / resume
        run(() -> BvmClient.profiles().setModificationsEnabled(false));
        overview();
        waitForChunks();
        screenshot("05_paused");
        check("paused: render filter inactive", () -> !RenderVisibility.isActive());
        run(() -> BvmClient.profiles().setModificationsEnabled(true));
        waitForChunks();
        screenshot("06_resumed");
        check("resumed: render filter active", RenderVisibility::isActive);

        // ---- profile switching
        run(() -> BvmClient.profiles().switchTo("Default"));
        waitForChunks();
        screenshot("07_profile_default");
        check("switching to empty profile disables hiding", () -> !RenderVisibility.isActive());
        run(() -> BvmClient.profiles().switchTo("SelfTest"));
        waitForChunks();
        screenshot("08_profile_selftest");
        check("switching back re-enables hiding", () -> RenderVisibility.isHidden(Blocks.MOSS_BLOCK.defaultBlockState()));

        // ---- lighting: only grass hidden, ground close-up
        setHidden("GrassOnly", "minecraft:grass_block");
        teleport(-6.5, -56, -10.5, 0f, 60f);
        waitForChunks();
        screenshot("09_grass_only_closeup");
        run(() -> {
            double lum = luminance(0.2, 0.4, 0.8, 0.9);
            note("grass-hidden dirt luminance=" + fmt(lum));
            record(lum > 60, "dirt below hidden grass is lit normally (luminance " + fmt(lum) + " > 60)");
        });
        run(() -> BvmClient.profiles().setModificationsEnabled(false));
        waitForChunks();
        run(() -> note("grass-visible luminance=" + fmt(luminance(0.2, 0.4, 0.8, 0.9))));
        run(() -> BvmClient.profiles().setModificationsEnabled(true));

        // ---- stone only: ores inside a hidden stone cube must be lit, not black
        setHidden("StoneOnly", "minecraft:stone");
        teleport(14.5, -56.5, 5.5, 0f, 25f);
        waitForChunks();
        screenshot("10_stone_hidden_ores");

        // ---- selection outline: look at a hidden block with the HUD on
        setHidden("SelfTest", TEST_BLOCKS);
        run(() -> Minecraft.getInstance().options.hideGui = false);
        teleport(1.5, -59.5, 2.5, 0f, 12f); // looking south at the moss sandwich (hidden block at 1,-59,5)
        waitForChunks();
        screenshot("11_outline_hidden_target");
        check("ray trace still hits the hidden block", () -> {
            HitResult hit = Minecraft.getInstance().hitResult;
            return hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
                    && Minecraft.getInstance().level.getBlockState(b.getBlockPos()).is(Blocks.MOSS_BLOCK);
        });

        // ---- toggle-targeted-block keybind logic
        run(() -> {
            String id = KeybindHandler.toggleTargetedBlock(Minecraft.getInstance());
            record("minecraft:moss_block".equals(id) && !RenderVisibility.isHidden(Blocks.MOSS_BLOCK.defaultBlockState()),
                    "toggle-target keybind shows the targeted hidden block type (" + id + ")");
        });
        waitForChunks();
        screenshot("12_outline_after_toggle");
        run(() -> {
            KeybindHandler.toggleTargetedBlock(Minecraft.getInstance());
            record(RenderVisibility.isHidden(Blocks.MOSS_BLOCK.defaultBlockState()), "toggle-target keybind hides it again");
        });
        run(() -> {
            KeybindHandler.toggleAll(Minecraft.getInstance());
            boolean off = !RenderVisibility.isActive();
            KeybindHandler.toggleAll(Minecraft.getInstance());
            record(off && RenderVisibility.isActive(), "toggle-all keybind pauses and resumes");
        });

        // ---- block-breaking overlay: none on the hidden block, full cracks on the visible neighbours' exposed faces
        run(() -> {
            var renderer = Minecraft.getInstance().levelRenderer;
            renderer.destroyBlockProgress(9001, new BlockPos(1, -59, 5), 7);  // hidden moss
            renderer.destroyBlockProgress(9002, new BlockPos(1, -60, 5), 7);  // gold below it
            renderer.destroyBlockProgress(9003, new BlockPos(2, -59, 5), 7);  // gold east of it
        });
        waitTicks(3);
        screenshot("12b_breaking_overlay");
        run(() -> {
            var renderer = Minecraft.getInstance().levelRenderer;
            renderer.destroyBlockProgress(9001, new BlockPos(1, -59, 5), -1);
            renderer.destroyBlockProgress(9002, new BlockPos(1, -60, 5), -1);
            renderer.destroyBlockProgress(9003, new BlockPos(2, -59, 5), -1);
        });

        // ---- keybinds are listed in their own category in the Controls menu
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            var screen = new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(null, mc.options);
            mc.setScreen(screen);
        });
        waitTicks(3);
        run(() -> {
            var screen = Minecraft.getInstance().screen;
            for (var child : screen.children()) {
                if (child instanceof net.minecraft.client.gui.components.AbstractSelectionList<?> list) {
                    list.setScrollAmount(Double.MAX_VALUE);
                }
            }
        });
        waitTicks(3);
        screenshot("12c_controls_keybinds");
        run(() -> Minecraft.getInstance().setScreen(null));

        // ---- particles of hidden blocks are suppressed
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            int before = particleCount(mc);
            mc.particleEngine.destroy(new BlockPos(1, -59, 5), Blocks.MOSS_BLOCK.defaultBlockState());
            mc.particleEngine.crack(new BlockPos(1, -59, 5), Direction.UP);
            mc.particleEngine.tick();
            int afterHidden = particleCount(mc);
            mc.particleEngine.destroy(new BlockPos(1, -60, 5), Blocks.GOLD_BLOCK.defaultBlockState());
            mc.particleEngine.tick();
            int afterVisible = particleCount(mc);
            record(afterHidden <= before && afterVisible > afterHidden,
                    "break/hit particles suppressed for hidden block, kept for visible (" + before + " -> " + afterHidden + " -> " + afterVisible + ")");
        });

        // ---- collision: stand on hidden grass / interact with hidden chest
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.player.getAbilities().flying = false;
            mc.player.connection.sendCommand("gamemode survival");
        });
        teleport(-4.5, -59.0, -4.5, 0f, 0f);
        run(() -> Minecraft.getInstance().player.getAbilities().flying = false);
        waitTicks(60);
        check("player stands on hidden grass (collision unchanged)", () -> {
            var player = Minecraft.getInstance().player;
            return player.onGround() && player.getY() > -60.05 && player.getY() < -59.9;
        });
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            BlockPos chest = new BlockPos(30, -60, 11);
            mc.player.connection.sendCommand("tp @s 30.5 -60 9.5 0 30");
        });
        waitTicks(20);
        run(() -> {
            Minecraft mc = Minecraft.getInstance();
            BlockPos chest = new BlockPos(30, -60, 11);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), Direction.NORTH, chest, false));
        });
        waitFor("chest screen", () -> Minecraft.getInstance().screen instanceof ContainerScreen, 60);
        check("hidden chest can still be opened", () -> Minecraft.getInstance().screen instanceof ContainerScreen);
        run(() -> {
            if (Minecraft.getInstance().screen != null) {
                Minecraft.getInstance().player.closeContainer();
            }
            Minecraft.getInstance().player.connection.sendCommand("gamemode creative");
        });

        // ---- modded blocks (only when Farmer's Delight is part of the dev run)
        if (net.neoforged.fml.ModList.get().isLoaded("farmersdelight")) {
            String[] modded = {"farmersdelight:rich_soil", "farmersdelight:cutting_board", "farmersdelight:stove",
                    "farmersdelight:cooking_pot", "farmersdelight:basket", "farmersdelight:tomatoes"};
            command("fill 40 -61 0 42 -61 2 farmersdelight:rich_soil");
            command("setblock 41 -60 5 farmersdelight:cutting_board");
            command("setblock 43 -60 5 farmersdelight:stove");
            command("setblock 45 -60 5 farmersdelight:cooking_pot");
            command("setblock 47 -60 5 farmersdelight:basket[facing=up]");
            command("setblock 40 -61 8 minecraft:farmland");
            command("setblock 40 -60 8 farmersdelight:tomatoes[age=3]");
            command("setblock 43 -59 5 minecraft:gold_block");
            setHidden("Modded");
            teleport(43.5, -55.5, -1.5, 0f, 45f);
            waitForChunks();
            screenshot("19_modded_visible");
            setHidden("Modded", modded);
            waitForChunks();
            screenshot("20_modded_hidden");
            check("modded blocks are indexed with their mod name", () -> {
                var entry = BvmClient.index().get("farmersdelight:cutting_board");
                return entry != null && !entry.modName().equals("farmersdelight")
                        && BvmClient.index().mods().stream().anyMatch(m -> m.namespace().equals("farmersdelight"));
            });
            check("modded block with block entity is hidden", () -> RenderVisibility.isHidden(
                    Minecraft.getInstance().level.getBlockState(new BlockPos(43, -60, 5))));
            run(() -> note("modded mod name in index: " + BvmClient.index().get("farmersdelight:cutting_board").modName()));
            run(() -> BvmClient.profiles().switchTo("SelfTest"));
        }

        // ---- GUI (driven through its real widgets)
        run(() -> Minecraft.getInstance().setScreen(new BlockVisibilityScreen(null)));
        waitTicks(20);
        screenshot("13_gui");
        run(() -> {
            var screen = Minecraft.getInstance().screen;
            EditBox search = widget(screen, EditBox.class, w -> true);
            search.setValue("azalea");
        });
        waitTicks(5);
        run(() -> {
            var screen = Minecraft.getInstance().screen;
            ScrollingListWidget<?> left = widget(screen, ScrollingListWidget.class, w -> w.getX() < screen.width / 2);
            int count = left.items().size();
            note("GUI search 'azalea' shows " + count + " blocks");
            // click rows 0 and 1 (multi-select), then press "Hide Selected"
            left.mouseClicked(left.getX() + 40, left.getY() + 2 + left.rowHeight() / 2.0, 0);
            left.mouseClicked(left.getX() + 40, left.getY() + 2 + left.rowHeight() * 1.5, 0);
            Button hide = widget(screen, Button.class, b -> b.getMessage().getString().startsWith("Hide Selected"));
            record(hide.active && hide.getMessage().getString().contains("(2)"), "GUI multi-select enables 'Hide Selected (2)'");
        });
        screenshot("14_gui_selected");
        run(() -> {
            var screen = Minecraft.getInstance().screen;
            Button hide = widget(screen, Button.class, b -> b.getMessage().getString().startsWith("Hide Selected"));
            int before = BvmClient.profiles().active().size();
            hide.onPress();
            record(BvmClient.profiles().active().size() >= before, "GUI 'Hide Selected' updates the active profile");
            record(BvmClient.profiles().active().get("minecraft:azalea") != null, "GUI hid the selected 'Azalea' block");
        });
        waitTicks(5);
        screenshot("15_gui_after_hide");
        run(() -> {
            var screen = Minecraft.getInstance().screen;
            Button mod = widget(screen, Button.class, b -> b.getMessage().getString().startsWith("Mod:"));
            mod.onPress();
        });
        waitTicks(3);
        screenshot("16_gui_mod_dropdown");
        run(() -> {
            var screen = Minecraft.getInstance().screen;
            screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0); // closes the dropdown only
            widget(screen, EditBox.class, w -> true).setValue("");
            Button profile = widget(screen, Button.class, b -> b.getMessage().getString().startsWith("Profile:"));
            profile.onPress();
        });
        waitTicks(3);
        screenshot("17_gui_profile_dropdown");
        run(() -> {
            Minecraft.getInstance().screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
            Minecraft.getInstance().setScreen(new com.blockvisibilitymanager.gui.ProfileImportScreen(null, p -> {
            }));
        });
        waitTicks(5);
        screenshot("18_gui_import");
        run(() -> Minecraft.getInstance().setScreen(null));
        run(() -> BvmClient.profiles().remove(List.of("minecraft:azalea", "minecraft:potted_azalea_bush")));

        // ---- profile operations + import/export + persistence
        run(SelfTest::profileOperations);
        if (!multiplayer) {
            run(() -> {
                ProfileManager profiles = BvmClient.profiles();
                profiles.switchTo("SelfTest");
                BvmClient.config().saveNow();
                record(verifySavedConfig(), "config file contains the SelfTest profile with all test blocks");
            });
        }
        finish();
    }

    /** Diagnostic: states and (raw / adjusted) sky light around the ground patches. */
    private static void dumpLightGrid() {
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        var filtered = new com.blockvisibilitymanager.visibility.FilteredBlockAndTintGetter(level);
        StringBuilder sb = new StringBuilder("light grid y=-61 (state@-61/state@-60 raw->adjusted sky, block)\n");
        for (int z = -1; z <= 6; z++) {
            for (int x = -1; x <= 10; x++) {
                BlockPos pos = new BlockPos(x, -61, z);
                String s61 = shortName(level.getBlockState(pos));
                String s60 = shortName(level.getBlockState(pos.above()));
                int raw = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos);
                int adj = filtered.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos);
                int blk = filtered.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos);
                sb.append(String.format(Locale.ROOT, "%-14s", s61 + "/" + s60 + " " + raw + ">" + adj + "," + blk));
            }
            sb.append('\n');
        }
        note(sb.toString());
    }

    private static String shortName(BlockState state) {
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return path.length() > 4 ? path.substring(0, 4) : path;
    }

    @SuppressWarnings("unchecked")
    private static <W> W widget(net.minecraft.client.gui.screens.Screen screen, Class<? super W> type,
                                java.util.function.Predicate<W> filter) {
        for (var child : screen.children()) {
            if (type.isInstance(child) && filter.test((W) child)) {
                return (W) child;
            }
        }
        throw new IllegalStateException("No widget of type " + type.getSimpleName() + " on " + screen);
    }

    private static int particleCount(Minecraft mc) {
        try {
            return Integer.parseInt(mc.particleEngine.countParticles());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void profileOperations() {
        ProfileManager profiles = BvmClient.profiles();
        profiles.switchTo("SelfTest");
        VisibilityProfile copy = profiles.duplicateActive("SelfTest Copy");
        record(copy.size() == TEST_BLOCKS.length && profiles.active() == copy, "duplicate profile copies entries and activates copy");
        profiles.renameActive("Renamed Copy");
        record(profiles.find("Renamed Copy").isPresent() && profiles.find("SelfTest Copy").isEmpty(), "rename profile");
        try {
            Path exported = ProfileIO.export(profiles.active(), BvmClient.config().exportDirectory());
            VisibilityProfile read = ProfileIO.read(exported);
            VisibilityProfile imported = profiles.addImported(read);
            record(imported.size() == TEST_BLOCKS.length && !imported.name().equals("Renamed Copy"),
                    "export + import round trip (" + exported.getFileName() + " -> '" + imported.name() + "')");
            profiles.delete(imported.name());
        } catch (IOException e) {
            record(false, "export/import threw " + e);
        }
        boolean deleted = profiles.delete("Renamed Copy");
        record(deleted && profiles.find("Renamed Copy").isEmpty(), "delete profile");
        // Unknown / invalid IDs are kept but ignored.
        profiles.switchTo("SelfTest");
        profiles.hide(List.of("othermod:not_installed_block"));
        record(BvmClient.visibility().resolve("othermod:not_installed_block") == null
                && profiles.active().get("othermod:not_installed_block") != null, "missing modded block ID is kept but ignored");
        profiles.remove(List.of("othermod:not_installed_block"));
        // Toggle semantics.
        profiles.setEnabled(List.of("minecraft:glass"), false);
        record(!RenderVisibility.isHidden(Blocks.GLASS.defaultBlockState()), "per-entry toggle shows glass");
        profiles.setEnabled(List.of("minecraft:glass"), true);
        record(RenderVisibility.isHidden(Blocks.GLASS.defaultBlockState()), "per-entry toggle hides glass again");
    }

    private static boolean verifySavedConfig() {
        try {
            JsonObject root = JsonParser.parseString(Files.readString(BvmClient.config().file())).getAsJsonObject();
            boolean ok = root.get("activeProfile").getAsString().equals("SelfTest");
            for (var element : root.getAsJsonArray("profiles")) {
                JsonObject profile = element.getAsJsonObject();
                if (profile.get("name").getAsString().equals("SelfTest")) {
                    JsonObject blocks = profile.getAsJsonObject("blocks");
                    for (String id : TEST_BLOCKS) {
                        ok &= blocks.has(id) && blocks.getAsJsonObject(id).get("opacity").getAsInt() == 0;
                    }
                    return ok;
                }
            }
        } catch (Exception e) {
            LOG.error("config verification failed", e);
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Scenario: persist (second launch)
    // ------------------------------------------------------------------------------------------------------------

    private static void scriptPersist() {
        waitFor("title screen", () -> Minecraft.getInstance().getOverlay() == null && Minecraft.getInstance().screen instanceof TitleScreen, 2400);
        check("active profile restored after restart", () -> BvmClient.profiles().active().name().equals("SelfTest"));
        check("hidden entries restored after restart", () -> {
            VisibilityProfile active = BvmClient.profiles().active();
            for (String id : TEST_BLOCKS) {
                BlockVisibility entry = active.get(id);
                if (entry == null || entry.effectiveOpacity() != 0) {
                    return false;
                }
            }
            return true;
        });
        check("render modes applied at startup", () -> RenderVisibility.isHidden(Blocks.STONE.defaultBlockState()));
        check("other profiles restored", () -> BvmClient.profiles().find("GrassOnly").isPresent()
                && BvmClient.profiles().find("StoneOnly").isPresent());
        run(() -> {
            // Leave the dev config in a neutral state.
            BvmClient.profiles().switchTo("Default");
            BvmClient.config().saveNow();
        });
        finish();
    }

    // ------------------------------------------------------------------------------------------------------------
    // Scenario: perf
    // ------------------------------------------------------------------------------------------------------------

    private static long rebuildStart;
    private static long stableSince;
    private static int stableTicks;

    /** Waits until all sections are compiled and stay compiled for 20 ticks; records when that streak began. */
    private static void waitRebuildStable(String description) {
        run(() -> {
            stableSince = 0;
            stableTicks = 0;
        });
        add((mc, t) -> {
            if (mc.levelRenderer.hasRenderedAllSections()) {
                if (stableTicks++ == 0) {
                    stableSince = System.nanoTime();
                }
            } else {
                stableTicks = 0;
            }
            if (t > 4800) {
                record(false, "timed out waiting for " + description);
                return true;
            }
            return stableTicks >= 20;
        });
    }

    private static double benchFilter(BlockState[] states) {
        int iterations = 50_000_000;
        int changed = 0;
        for (int i = 0; i < 5_000_000; i++) { // warm-up
            if (RenderVisibility.filter(states[i & 15]) != states[i & 15]) {
                changed++;
            }
        }
        long start = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            if (RenderVisibility.filter(states[i & 15]) != states[i & 15]) {
                changed++;
            }
        }
        double ns = (System.nanoTime() - start) / (double) iterations;
        if (changed == -1) {
            LOG.info("unreachable");
        }
        return ns;
    }

    private static void scriptPerf() {
        createWorld(false);
        run(() -> {
            Minecraft.getInstance().options.hideGui = true;
            Minecraft.getInstance().options.renderDistance().set(12);
        });
        command("gamerule doDaylightCycle false");
        command("time set 6000");
        command("tp @s 0 120 0 0 30");
        run(() -> Minecraft.getInstance().player.getAbilities().flying = true);
        waitTicks(400);
        waitRebuildStable("initial terrain");

        // Hot-path cost of the render filter (called for every block state read during meshing).
        run(() -> {
            BlockState[] states = new BlockState[16];
            BlockState[] pool = {Blocks.STONE.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.OAK_LEAVES.defaultBlockState(),
                    Blocks.WATER.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.AIR.defaultBlockState(),
                    Blocks.ANDESITE.defaultBlockState(), Blocks.COAL_ORE.defaultBlockState()};
            for (int i = 0; i < 16; i++) {
                states[i] = pool[i % pool.length];
            }
            ProfileManager profiles = BvmClient.profiles();
            profiles.switchTo("Default");
            double inactive = benchFilter(states);
            if (profiles.find("Bench").isEmpty()) {
                profiles.create("Bench");
            }
            profiles.switchTo("Bench");
            profiles.clearActive();
            profiles.hide(List.of("minecraft:diamond_ore"));
            double activeNoMatch = benchFilter(states);
            profiles.hide(List.of("minecraft:stone", "minecraft:oak_leaves"));
            double activeSomeHidden = benchFilter(states);
            note(String.format(Locale.ROOT, "render filter cost per block-state read: inactive %.2f ns, active (none of these hidden) %.2f ns, active (4/16 hidden) %.2f ns",
                    inactive, activeNoMatch, activeSomeHidden));
            profiles.switchTo("Default");
            ChunkRebuildScheduler.runToCompletion();
        });
        waitRebuildStable("bench cleanup");

        String[][] configurations = {
                {},
                {"minecraft:oak_leaves", "minecraft:birch_leaves", "minecraft:spruce_leaves", "minecraft:short_grass", "minecraft:tall_grass"},
                {"minecraft:stone", "minecraft:deepslate", "minecraft:dirt", "minecraft:grass_block", "minecraft:andesite",
                        "minecraft:diorite", "minecraft:granite", "minecraft:tuff", "minecraft:gravel", "minecraft:water"},
        };
        String[] names = {"nothing hidden (hooks inactive)", "foliage hidden (5 types)", "x-ray: terrain hidden (10 types)"};
        for (int round = 0; round < 2; round++) {
            for (int c = 0; c < configurations.length; c++) {
                final String[] ids = configurations[c];
                final String name = names[c];
                final int roundNo = round + 1;
                setHidden("Perf", ids);
                waitFor("scan", ChunkRebuildScheduler::isIdle, 400);
                waitRebuildStable("rebuild after switching config");
                run(() -> {
                    rebuildStart = System.nanoTime();
                    Minecraft.getInstance().levelRenderer.allChanged();
                });
                waitTicks(2);
                waitRebuildStable("full rebuild");
                run(() -> {
                    long ms = (stableSince - rebuildStart) / 1_000_000;
                    note("round " + roundNo + ": full rebuild with " + name + ": " + ms + " ms, "
                            + Minecraft.getInstance().levelRenderer.countRenderedSections() + " sections rendered, fps=" + Minecraft.getInstance().getFps());
                });
                if (round == 0) {
                    screenshot("perf_" + c);
                }
            }
        }
        // Incremental update: hide two leaf types and measure the targeted scan + rebuild.
        setHidden("Perf");
        waitFor("scan", ChunkRebuildScheduler::isIdle, 400);
        waitRebuildStable("reset");
        run(() -> {
            rebuildStart = System.nanoTime();
            BvmClient.profiles().hide(List.of("minecraft:oak_leaves", "minecraft:birch_leaves"));
            ChunkRebuildScheduler.runToCompletion();
            note("incremental: hiding 2 leaf types scanned all loaded chunks in " + ChunkRebuildScheduler.lastScanNanos / 1000
                    + " us (spread over ticks in normal use) and marked " + ChunkRebuildScheduler.lastSectionsMarked + " of "
                    + Minecraft.getInstance().levelRenderer.countRenderedSections() + " rendered sections");
        });
        waitRebuildStable("incremental rebuild");
        run(() -> note("incremental rebuild settled after " + (stableSince - rebuildStart) / 1_000_000 + " ms"));
        run(() -> {
            BvmClient.profiles().switchTo("Default");
            BvmClient.config().saveNow();
        });
        finish();
    }

    // ------------------------------------------------------------------------------------------------------------

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static void deleteRecursively(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException e) {
                    LOG.warn("Could not delete {}", p);
                }
            });
        } catch (IOException e) {
            LOG.warn("Could not delete {}", path, e);
        }
    }
}
