package com.blockvisibilitymanager.mixin.plugin;

import com.blockvisibilitymanager.compat.CompatStatus;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Applies the optional compatibility mixins only when the target mod is installed, so Sodium never becomes a hard
 * dependency, and records whether the hooks were actually applied (reported in the log and the GUI).
 */
public final class CompatMixinPlugin implements IMixinConfigPlugin {
    private static final String SODIUM_PACKAGE = "com.blockvisibilitymanager.mixin.compat.sodium.";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(SODIUM_PACKAGE)) {
            return CompatStatus.isSodiumPresent();
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (mixinClassName.startsWith(SODIUM_PACKAGE)) {
            CompatStatus.markSodiumHooksApplied();
        }
    }
}
