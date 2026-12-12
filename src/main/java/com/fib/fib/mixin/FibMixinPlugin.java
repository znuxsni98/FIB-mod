package com.fib.fib.mixin;

import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * FIB 模组 Mixin 条件加载插件。
 * <p>仅当 {@code spore} 模组存在时才启用 {@code com.fib.fib.mixin.spore.*} 下的软兼容 Mixin，
 * 避免独立运行 FIB_MOD（未装 Spore）时因缺少目标类报错。</p>
 */
public final class FibMixinPlugin implements IMixinConfigPlugin {

    private static final String SPORE_MIXIN_PREFIX = "com.fib.fib.mixin.spore.";
    private boolean sporePresent;

    @Override
    public void onLoad(String mixinPackage) {
        this.sporePresent = FMLLoader.getLoadingModList().getModFileById("spore") != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(SPORE_MIXIN_PREFIX)) {
            return sporePresent;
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
    }
}
