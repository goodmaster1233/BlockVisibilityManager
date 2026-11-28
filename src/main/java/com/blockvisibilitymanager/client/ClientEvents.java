package com.blockvisibilitymanager.client;

import com.blockvisibilitymanager.BvmClient;
import com.blockvisibilitymanager.render.ChunkRebuildScheduler;
import com.blockvisibilitymanager.visibility.RenderVisibility;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

/**
 * Game-bus event handlers. Rendering-related events here only consult {@link RenderVisibility}; all state changes go
 * through the profile manager.
 */
public final class ClientEvents {
    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!BvmClient.isReady()) {
            return;
        }
        KeybindHandler.handleKeys(Minecraft.getInstance());
        ChunkRebuildScheduler.tick();
        BvmClient.config().tick();
    }

    /** Hides the selection outline of hidden blocks. Interaction (ray tracing, breaking, using) is unaffected. */
    @SubscribeEvent
    public static void onRenderBlockHighlight(RenderHighlightEvent.Block event) {
        if (!RenderVisibility.isActive()) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        if (level != null && RenderVisibility.isHidden(level.getBlockState(event.getTarget().getBlockPos()))) {
            event.setCanceled(true);
        }
    }

    /** No "inside a block" screen texture for hidden blocks (e.g. spectating through hidden stone). */
    @SubscribeEvent
    public static void onBlockScreenEffect(RenderBlockScreenEffectEvent event) {
        if (event.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.BLOCK && RenderVisibility.isHidden(event.getBlockState())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onShutdown(GameShuttingDownEvent event) {
        if (BvmClient.isReady()) {
            BvmClient.config().saveIfDirty();
        }
    }
}
