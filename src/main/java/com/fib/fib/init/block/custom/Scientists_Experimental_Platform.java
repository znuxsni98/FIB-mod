package com.fib.fib.init.block.custom;

import com.fib.fib.init.block.base.DoubleWorkbenchBlock;
import net.minecraft.world.level.block.Block;

/**
 * 科学家实验平台（横向双格多方块）。
 */
public class Scientists_Experimental_Platform extends DoubleWorkbenchBlock {

    public Scientists_Experimental_Platform(Properties properties) {
        super(properties,
                Block.box(0, 0, 0, 16, 16, 16),
                Block.box(0, 0, 0, 16, 16, 16));
    }
}
