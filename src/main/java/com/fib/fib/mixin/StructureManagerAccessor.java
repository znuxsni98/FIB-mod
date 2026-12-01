package com.fib.fib.mixin;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 访问 {@link StructureManager#level} 以在结构生成阶段识别当前所属维度。
 */
@Mixin(StructureManager.class)
public interface StructureManagerAccessor {

    @Accessor("level")
    LevelAccessor fib$getLevel();
}
