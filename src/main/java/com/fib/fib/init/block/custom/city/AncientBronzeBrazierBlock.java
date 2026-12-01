package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.SimpleShapeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 古代青铜巨型火盆方块。
 * <p>
 * 具备 {@code lit} 状态：点亮时发光并持续产生火焰与烟雾粒子；
 * 支持使用打火石、火焰弹点燃，使用水桶、铁锹熄灭，也支持空手右键直接切换开关。
 */
public class AncientBronzeBrazierBlock extends SimpleShapeBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final VoxelShape SHAPE = Block.box(0.5, 0, 0.5, 15.5, 15, 15.5);

    public AncientBronzeBrazierBlock(Properties properties) {
        super(properties, SHAPE);
        this.registerDefaultState(this.defaultBlockState().setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        boolean isLit = state.getValue(LIT);

        if (!isLit && (held.getItem() instanceof FlintAndSteelItem || held.getItem() instanceof FireChargeItem || held.isEmpty())) {
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(LIT, true), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
                        level.getRandom().nextFloat() * 0.4F + 0.8F);
                if (!player.getAbilities().instabuild) {
                    if (held.getItem() instanceof FlintAndSteelItem) {
                        held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                    } else if (held.getItem() instanceof FireChargeItem) {
                        held.shrink(1);
                    }
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (isLit && (held.is(Items.WATER_BUCKET) || held.getItem() instanceof ShovelItem || held.isEmpty())) {
            if (!level.isClientSide) {
                level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 1.0F);
                if (!player.getAbilities().instabuild && held.getItem() instanceof ShovelItem) {
                    held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        return InteractionResult.PASS;
    }

    @Override
    public void animateTick(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        if (!state.getValue(LIT)) {
            return;
        }
        if (random.nextInt(12) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.75, pos.getZ() + 0.5,
                    SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS,
                    0.5F + random.nextFloat() * 0.3F, random.nextFloat() * 0.7F + 0.6F, false);
        }
        double cx = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.45;
        double cy = pos.getY() + 0.85 + random.nextDouble() * 0.15;
        double cz = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.45;
        level.addParticle(ParticleTypes.FLAME, cx, cy, cz, 0.0, 0.02, 0.0);
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.SMOKE, cx, cy + 0.1, cz, 0.0, 0.03, 0.0);
        }
    }
}
