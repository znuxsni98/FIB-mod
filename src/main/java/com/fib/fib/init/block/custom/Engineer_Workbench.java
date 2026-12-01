package com.fib.fib.init.block.custom;

import com.fib.fib.init.block.base.DoubleWorkbenchBlock;
import net.minecraft.world.level.block.Block;

/**
 * 工程师工作台（横向双格多方块）。
 */
public class Engineer_Workbench extends DoubleWorkbenchBlock {

    public Engineer_Workbench(Properties properties) {
        super(properties,
                Block.box(0, 0, 0, 16, 16, 16),
                Block.box(0, 0, 0, 16, 16, 16));
    }
}
