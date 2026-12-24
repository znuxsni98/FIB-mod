package com.fib.fib.init.item.custom;

import com.fib.fib.init.entity.custom.AbstractLandmineEntity;
import com.fib.fib.init.entity.custom.TripwireAnchorEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * 绊线物品。
 * <p>右键一次扔出 1 个锚点，或准星指向地雷实体直接绑定；2 个为一组自动连线（最长 16 格）。</p>
 */
public class TripwireItem extends Item {

    private static final String TAG_PENDING_ANCHOR = "PendingTripwireAnchor";

    public TripwireItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (!level.isClientSide && level instanceof ServerLevel sl) {
            CompoundTag tag = stack.getOrCreateTag();
            UUID pendingUuid = tag.hasUUID(TAG_PENDING_ANCHOR) ? tag.getUUID(TAG_PENDING_ANCHOR) : null;

            // 若上一个挂起锚点已消失，则清理
            if (pendingUuid != null) {
                Entity existing = sl.getEntity(pendingUuid);
                if (!(existing instanceof TripwireAnchorEntity) || !existing.isAlive()) {
                    pendingUuid = null;
                    tag.remove(TAG_PENDING_ANCHOR);
                }
            }

            // 优先检测是否近距离指向一个地雷实体，直接绑定到地雷
            AbstractLandmineEntity aimedMine = raycastMine(player, 5.0D);
            TripwireAnchorEntity spawned;
            if (aimedMine != null) {
                spawned = TripwireAnchorEntity.createBoundToMine(sl, aimedMine, player, pendingUuid);
                level.playSound(null, aimedMine.getX(), aimedMine.getY(), aimedMine.getZ(),
                        SoundEvents.TRIPWIRE_ATTACH, SoundSource.PLAYERS, 0.9F, 1.2F);
            } else {
                spawned = new TripwireAnchorEntity(sl, player, pendingUuid);
                spawned.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.35F, 1.0F);
                sl.addFreshEntity(spawned);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.7F, 1.2F);
            }

            if (pendingUuid == null) {
                tag.putUUID(TAG_PENDING_ANCHOR, spawned.getUUID());
                player.displayClientMessage(
                        Component.translatable("message.fib_mod.tripwire.first_set"), true);
            } else {
                tag.remove(TAG_PENDING_ANCHOR);
            }

            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.getCooldowns().addCooldown(this, 6);
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Nullable
    private static AbstractLandmineEntity raycastMine(Player player, double reach) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(reach));
        AABB box = player.getBoundingBox().expandTowards(look.scale(reach)).inflate(0.5D);
        EntityHitResult res = ProjectileUtil.getEntityHitResult(
                player, eye, end, box,
                e -> e instanceof AbstractLandmineEntity && e.isAlive(),
                reach * reach);
        return res != null && res.getEntity() instanceof AbstractLandmineEntity m ? m : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.tripwire.desc1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.tripwire.desc2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
