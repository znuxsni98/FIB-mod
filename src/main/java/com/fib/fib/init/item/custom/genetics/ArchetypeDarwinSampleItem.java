package com.fib.fib.init.item.custom.genetics;

import net.minecraft.world.item.ItemStack;

/**
 * 原型基因·达尔文专属样本物品（{@code fib_mod:archetype_darwin_sample}）：
 * <p>生存不可获取且不加入创造物品栏，仅通过指令或自定义任务/整合包魔改发放。
 * 继承自 {@link GeneSampleItem}，可直接装填进基因注射器、放入科学家实验台或基因剪辑台。</p>
 */
public class ArchetypeDarwinSampleItem extends GeneSampleItem {

    public ArchetypeDarwinSampleItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }
}
