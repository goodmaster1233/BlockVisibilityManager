package com.blockvisibilitymanager.registry;

import com.blockvisibilitymanager.BlockVisibilityManagerMod;
import com.blockvisibilitymanager.config.GuiPreferences.SortMode;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Searchable index of every block in {@link BuiltInRegistries#BLOCK} (vanilla and modded), built lazily the first time
 * the GUI needs it and rebuilt automatically if the game language changes (display names are localized).
 * <p>
 * Sorted views are computed once per sort mode, so filtering while typing is a single linear pass over precomputed
 * lowercase strings - fast even with tens of thousands of blocks.
 */
public final class BlockRegistryIndex {
    /** A mod/namespace that owns at least one block. */
    public record ModInfo(String namespace, String displayName, int blockCount) {
    }

    private List<BlockEntry> entries = List.of();
    private final Map<String, BlockEntry> byId = new HashMap<>();
    private final Map<SortMode, List<BlockEntry>> sorted = new EnumMap<>(SortMode.class);
    private List<ModInfo> mods = List.of();
    private String builtForLanguage;

    public void ensureBuilt() {
        String language = Minecraft.getInstance().options.languageCode;
        if (builtForLanguage == null || !builtForLanguage.equals(language)) {
            build();
            builtForLanguage = language;
        }
    }

    private void build() {
        long start = System.nanoTime();
        List<BlockEntry> list = new ArrayList<>(BuiltInRegistries.BLOCK.size());
        Map<String, String> modNames = new HashMap<>();
        Object2IntOpenHashMap<String> counts = new Object2IntOpenHashMap<>();
        byId.clear();
        sorted.clear();

        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            String namespace = id.getNamespace();
            String modName = modNames.computeIfAbsent(namespace, BlockRegistryIndex::modDisplayName);
            Component name;
            String nameString;
            try {
                name = block.getName();
                nameString = name.getString();
            } catch (RuntimeException e) {
                name = Component.literal(id.toString());
                nameString = id.toString();
            }

            Item item = block.asItem();
            boolean hasItem = item != Items.AIR;
            BlockState defaultState = block.defaultBlockState();
            ItemStack iconStack = ItemStack.EMPTY;
            BlockEntry.IconKind kind;
            if (hasItem) {
                iconStack = new ItemStack(item);
                kind = BlockEntry.IconKind.ITEM;
            } else if (defaultState.getRenderShape() == RenderShape.MODEL) {
                kind = BlockEntry.IconKind.MODEL;
            } else {
                // Fluids (water, lava, modded fluids) have no item and no block model: show their bucket.
                FluidState fluid = defaultState.getFluidState();
                Item bucket = fluid.isEmpty() ? Items.AIR : fluid.getType().getBucket();
                if (bucket != Items.AIR) {
                    iconStack = new ItemStack(bucket);
                    kind = BlockEntry.IconKind.ITEM;
                } else {
                    kind = BlockEntry.IconKind.NONE;
                }
            }

            BlockEntry entry = new BlockEntry(block, id, id.toString(), namespace, modName, name, nameString,
                    nameString.toLowerCase(Locale.ROOT), id.toString().toLowerCase(Locale.ROOT),
                    kind, iconStack, defaultState, hasItem);
            list.add(entry);
            byId.put(entry.idString(), entry);
            counts.addTo(namespace, 1);
        }

        entries = Collections.unmodifiableList(list);
        List<ModInfo> modList = new ArrayList<>();
        for (Map.Entry<String, String> mod : modNames.entrySet()) {
            modList.add(new ModInfo(mod.getKey(), mod.getValue(), counts.getInt(mod.getKey())));
        }
        modList.sort(Comparator.comparing((ModInfo m) -> !m.namespace().equals("minecraft"))
                .thenComparing(m -> m.displayName().toLowerCase(Locale.ROOT)));
        mods = Collections.unmodifiableList(modList);
        BlockVisibilityManagerMod.LOGGER.info("Indexed {} blocks from {} namespaces in {} ms",
                entries.size(), mods.size(), (System.nanoTime() - start) / 1_000_000);
    }

    private static String modDisplayName(String namespace) {
        if (namespace.equals("minecraft")) {
            return "Minecraft";
        }
        return ModList.get().getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElse(namespace);
    }

    public List<BlockEntry> entries() {
        ensureBuilt();
        return entries;
    }

    public List<ModInfo> mods() {
        ensureBuilt();
        return mods;
    }

    public BlockEntry get(String id) {
        ensureBuilt();
        return byId.get(id);
    }

    public String modName(String namespace) {
        for (ModInfo mod : mods()) {
            if (mod.namespace().equals(namespace)) {
                return mod.displayName();
            }
        }
        return namespace;
    }

    /** All entries in the given order (cached). */
    public List<BlockEntry> sorted(SortMode mode) {
        ensureBuilt();
        return sorted.computeIfAbsent(mode, m -> {
            List<BlockEntry> copy = new ArrayList<>(entries);
            copy.sort(comparator(m));
            return Collections.unmodifiableList(copy);
        });
    }

    public static Comparator<BlockEntry> comparator(SortMode mode) {
        Comparator<BlockEntry> byName = Comparator.comparing(BlockEntry::nameString, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(BlockEntry::idString);
        return switch (Objects.requireNonNull(mode)) {
            case NAME_ASC -> byName;
            case NAME_DESC -> byName.reversed();
            case ID_ASC -> Comparator.comparing(BlockEntry::idString);
            case MOD_ASC -> Comparator.comparing((BlockEntry e) -> !e.namespace().equals("minecraft"))
                    .thenComparing(BlockEntry::modName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(byName);
        };
    }
}
