package com.fib.fib.init.item.custom;

import com.fib.fib.client.render.item.LandmineItemRenderer;
import com.fib.fib.init.entity.custom.AbstractLandmineEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 通用实体地雷投掷物品（反坦克地雷 / 地雷 / 跳雷 / 冰冻地雷共用）。
 * <p>右键向前抛出地雷实体，物品渲染直接复用实体 3D 模型与平滑贴图。</p>
 */
public class LandmineItem extends Item {

    @FunctionalInterface
    public interface MineFactory {
        AbstractLandmineEntity create(Level level, double x, double y, double z);
    }

    private final MineFactory factory;
    private final String tooltipKey;
    private final int mineKindId;

    public LandmineItem(Properties properties, MineFactory factory, String tooltipKey, int mineKindId) {
        super(properties);
        this.factory = factory;
        this.tooltipKey = tooltipKey;
        this.mineKindId = mineKindId;
    }

    public LandmineItem(Properties properties, MineFactory factory, String tooltipKey) {
        this(properties, factory, tooltipKey, inferKind(tooltipKey));
    }

    private static int inferKind(String key) {
        if (key == null) return 1;
        if (key.contains("anti_tank")) return 0;
        if (key.contains("bouncing")) return 2;
        if (key.contains("cryo")) return 3;
        return 1;
    }

    public int getMineKindId() {
        return mineKindId;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return LandmineItemRenderer.getInstance();
            }
        });
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.75F,
                0.72F + level.getRandom().nextFloat() * 0.14F);

        if (!level.isClientSide) {
            Vec3 look = player.getLookAngle();
            Vec3 spawnPos = player.getEyePosition()
                    .add(look.scale(0.45D))
                    .add(0.0D, -0.18D, 0.0D);

            AbstractLandmineEntity mine = factory.create(level, spawnPos.x, spawnPos.y, spawnPos.z);
            mine.setYRot(player.getYRot());

            double throwSpeed = 0.68D;
            double vy = Math.max(-0.25D, look.y * throwSpeed + 0.18D);
            mine.setDeltaMovement(look.x * throwSpeed, vy, look.z * throwSpeed);

            level.addFreshEntity(mine);
        }

        player.getCooldowns().addCooldown(this, 8);
        player.awardStat(Stats.ITEM_USED.get(this));
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(tooltipKey).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.landmine.bury_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
