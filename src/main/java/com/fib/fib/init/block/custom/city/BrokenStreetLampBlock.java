package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.LitHorizontalModelBlock;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 破损路灯杆（支持应急电源开关与红石点亮）：
 * 继承 {@link LitHorizontalModelBlock}，默认熄灭，右键或红石充能后发出 12 级应急照明。
 */
public class BrokenStreetLampBlock extends LitHorizontalModelBlock {

    public BrokenStreetLampBlock(Properties properties, VoxelShape uniformShape) {
        super(properties, uniformShape, false, false);
    }
}
