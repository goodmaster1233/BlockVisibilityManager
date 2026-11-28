package com.blockvisibilitymanager;

import com.blockvisibilitymanager.client.ClientEvents;
import com.blockvisibilitymanager.client.KeyBindings;
import com.blockvisibilitymanager.compat.CompatStatus;
import com.blockvisibilitymanager.gui.BlockVisibilityScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point. The mod is purely client-side: {@code dist = Dist.CLIENT} means this class is never constructed on a
 * dedicated server, and all mixins live in the "client" section of the mixin configs.
 */
@Mod(value = BlockVisibilityManagerMod.MOD_ID, dist = Dist.CLIENT)
public final class BlockVisibilityManagerMod {
    public static final String MOD_ID = "blockvisibilitymanager";
    public static final Logger LOGGER = LoggerFactory.getLogger("BlockVisibilityManager");

    public BlockVisibilityManagerMod(IEventBus modBus, ModContainer container) {
        modBus.addListener(KeyBindings::register);
        modBus.addListener(this::onClientSetup);

        NeoForge.EVENT_BUS.register(ClientEvents.class);

        // "Config" button in the NeoForge mod list opens the manager screen.
        container.registerExtensionPoint(IConfigScreenFactory.class, (modContainer, parent) -> new BlockVisibilityScreen(parent));

        DevHooks.maybeStartSelfTest();
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        // Registries are frozen by now, so block IDs from the config can be resolved.
        event.enqueueWork(() -> {
            BvmClient.init();
            CompatStatus.logStatus();
        });
    }

    /**
     * The automated self-test only exists in development builds (it is excluded from the release jar), so it is
     * looked up reflectively and only when explicitly requested with {@code -Dbvm.selftest=<scenario>}.
     */
    private static final class DevHooks {
        static void maybeStartSelfTest() {
            String scenario = System.getProperty("bvm.selftest");
            if (scenario == null || scenario.isBlank()) {
                return;
            }
            try {
                Class<?> clazz = Class.forName("com.blockvisibilitymanager.devtest.SelfTest");
                clazz.getMethod("start", String.class).invoke(null, scenario);
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("Self test requested but not available in this build", e);
            }
        }
    }
}
