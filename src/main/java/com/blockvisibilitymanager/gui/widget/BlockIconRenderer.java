package com.blockvisibilitymanager.gui.widget;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import com.blockvisibilitymanager.registry.BlockEntry;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.Set;

/**
 * Draws a 16x16 icon for any block, including blocks without an inventory item (their block model is rendered in the
 * standard 3D item orientation). Icons are drawn through item/single-block rendering, which the visibility hooks never
 * touch - so icons stay visible even for blocks hidden in the world.
 */
public final class BlockIconRenderer {
    /** Blocks whose model failed to render once; drawn as placeholders afterwards instead of retrying every frame. */
    private static final Set<Block> FAILED = new ReferenceOpenHashSet<>();

    private BlockIconRenderer() {
    }

    public static void render(GuiGraphics g, BlockEntry entry, int x, int y) {
        switch (entry.iconKind()) {
            case ITEM -> g.renderFakeItem(entry.iconStack(), x, y);
            case MODEL -> {
                if (FAILED.contains(entry.block()) || !renderModel(g, entry, x, y)) {
                    renderPlaceholder(g, x, y);
                }
            }
            case NONE -> renderPlaceholder(g, x, y);
        }
    }

    private static boolean renderModel(GuiGraphics g, BlockEntry entry, int x, int y) {
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x + 8, y + 8, 150);
            pose.mulPose(new Matrix4f().scaling(1.0F, -1.0F, 1.0F));
            pose.scale(16.0F, 16.0F, 16.0F);
            // Standard "gui" display transform of block items.
            pose.mulPose(Axis.XP.rotationDegrees(30));
            pose.mulPose(Axis.YP.rotationDegrees(225));
            pose.scale(0.625F, 0.625F, 0.625F);
            pose.translate(-0.5F, -0.5F, -0.5F);
            Lighting.setupFor3DItems();
            mc.getBlockRenderer().renderSingleBlock(entry.iconState(), pose, g.bufferSource(), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            g.flush();
            return true;
        } catch (RuntimeException e) {
            FAILED.add(entry.block());
            BlockVisibilityManagerMod.LOGGER.debug("Could not render icon model for {}", entry.idString(), e);
            return false;
        } finally {
            pose.popPose();
        }
    }

    public static void renderPlaceholder(GuiGraphics g, int x, int y) {
        g.fill(x + 1, y + 1, x + 15, y + 15, 0xFF2A2A2A);
        g.renderOutline(x + 1, y + 1, 14, 14, 0xFF8A8A8A);
        g.drawString(Minecraft.getInstance().font, "?", x + 6, y + 4, 0xFFD0D0D0, false);
    }
}
