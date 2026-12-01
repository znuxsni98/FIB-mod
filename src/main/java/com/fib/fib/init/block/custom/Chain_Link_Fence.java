package com.fib.fib.init.block.custom;

import net.minecraft.world.level.block.IronBarsBlock;

/**
 * 铁丝网围栏方块。
 * <p>
 * 继承原版 {@link IronBarsBlock}（底层为 {@code CrossCollisionBlock}），
 * 自动处理 {@code north/east/south/west/waterlogged} 四向连接与 24px 高防翻越碰撞箱。
 */
public class Chain_Link_Fence extends IronBarsBlock {

    public Chain_Link_Fence(Properties pProperties) {
        super(pProperties);
    }
}
