package com.fib.fib.init.block.custom.corpse;

import org.jetbrains.annotations.Nullable;

/**
 * 尸体容器方块实体共享接口：用于一次性标记皮肤是否已确定，
 * 实现结构生成 / {@code /setblock} 无皮肤 NBT 时自动随机抽取，
 * 且不引入任何持续 tick（零常驻性能开销）。
 */
public interface ICorpseSkinCarrier {
    boolean isCorpseSkinRolled();

    void markCorpseSkinRolled(boolean markDirty);

    /** 若方块实体 NBT 显式携带 {@code CorpseSkin}（0..23），返回该编号；否则返回 null。 */
    @Nullable
    Integer getExplicitCorpseSkin();
}
