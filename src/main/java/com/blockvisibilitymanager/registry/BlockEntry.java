package com.blockvisibilitymanager.registry;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Precomputed, GUI-facing information about one registered block. Everything the block list needs per frame or per
 * keystroke (names, lowercase search keys, icon) is computed once when the index is built.
 *
 * @param block         the block
 * @param id            registry ID
 * @param idString      {@code id.toString()}
 * @param namespace     source namespace (usually the mod ID)
 * @param modName       display name of the owning mod (falls back to the namespace)
 * @param displayName   localized block name
 * @param nameString    {@code displayName.getString()}
 * @param searchName    lowercase name for searching
 * @param searchId      lowercase ID for searching
 * @param iconKind      how to draw the icon
 * @param iconStack     item used as icon when {@code iconKind} is ITEM (block item, or bucket for fluids)
 * @param iconState     state used for MODEL icons
 * @param hasItem       whether the block has its own inventory item
 */
public record BlockEntry(
        Block block,
        ResourceLocation id,
        String idString,
        String namespace,
        String modName,
        Component displayName,
        String nameString,
        String searchName,
        String searchId,
        IconKind iconKind,
        ItemStack iconStack,
        BlockState iconState,
        boolean hasItem
) {
    public enum IconKind {
        /** Draw {@code iconStack} like an inventory item. */
        ITEM,
        /** No item: draw the block model in 3D. */
        MODEL,
        /** Nothing drawable: draw a placeholder. */
        NONE
    }
}
