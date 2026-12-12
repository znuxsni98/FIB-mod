package com.fib.fib.init.blockentity;

import com.fib.fib.init.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 碳化木堆的方块实体。
 *
 * <p>存在的唯一理由是渲染：木堆的 3D 造型（几根交叉的碳化木板）没法用普通方块模型表达，
 * 交给 GeckoLib 用 {@code charred_wood_pile.geo.json} / {@code charred_wood_pile_large.geo.json}
 * 来画，贴图统一用 {@code carbonized_planks}。</p>
 *
 * <p>「大 / 小」由方块状态 {@code large} 决定，渲染器读方块状态即可，
 * 因此这里不需要额外存数据。</p>
 */
public class CharredWoodPileBlockEntity extends BlockEntity implements GeoBlockEntity {

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public CharredWoodPileBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CHARRED_WOOD_PILE_BE.get(), pos, state);
    }

    // ==================================================================
    // GeckoLib
    // ==================================================================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 静止摆放，不需要动画
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    // ==================================================================
    // 同步：方块状态变化（小↔大）时刷新客户端渲染
    // ==================================================================

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return new CompoundTag();
    }

    @Override
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        // 大小切换时通知客户端重建渲染
        if (this.level != null && this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
        }
    }
}
