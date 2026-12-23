package com.fib.fib.init.item.custom;

import com.fib.fib.mindcontrol.MindControlManager;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.MindControlActionPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 红警尤里的复仇：心灵控制仪（手持物品形态）。
 * <ul>
 *   <li>Shift + 右键：切换模式（脉冲控制 / 移动驻守 / 集火攻击 / 跟随护卫）</li>
 *   <li>右键：执行当前模式指令</li>
 *   <li>Shift + 左键挥空：一键释放全部受控单位</li>
 * </ul>
 */
public class PsychicDominatorItem extends Item {

    public static final String TAG_MODE = "MindControlMode";

    public enum Mode {
        PULSE("item.fib_mod.psychic_dominator.mode.pulse", ChatFormatting.LIGHT_PURPLE),
        MOVE_HOLD("item.fib_mod.psychic_dominator.mode.move", ChatFormatting.AQUA),
        ATTACK("item.fib_mod.psychic_dominator.mode.attack", ChatFormatting.RED),
        FOLLOW("item.fib_mod.psychic_dominator.mode.follow", ChatFormatting.GREEN);

        public final String langKey;
        public final ChatFormatting color;

        Mode(String langKey, ChatFormatting color) {
            this.langKey = langKey;
            this.color = color;
        }

        public Mode next() {
            Mode[] vals = values();
            return vals[(this.ordinal() + 1) % vals.length];
        }

        public static Mode byOrdinal(int ord) {
            Mode[] vals = values();
            return vals[Mth.clamp(ord, 0, vals.length - 1)];
        }
    }

    public PsychicDominatorItem(Properties properties) {
        super(properties);
    }

    public static Mode getMode(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_MODE)) {
            return Mode.PULSE;
        }
        return Mode.byOrdinal(tag.getInt(TAG_MODE));
    }

    public static void setMode(ItemStack stack, Mode mode) {
        stack.getOrCreateTag().putInt(TAG_MODE, mode.ordinal());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // Shift + 右键切换模式
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                Mode next = getMode(stack).next();
                setMode(stack, next);
                player.displayClientMessage(
                        Component.translatable("message.fib_mod.psychic_dominator.mode_switch",
                                Component.translatable(next.langKey).withStyle(next.color)),
                        true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.7F, 1.3F);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }

        Mode mode = getMode(stack);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            switch (mode) {
                case PULSE -> {
                    if (sp.getCooldowns().isOnCooldown(this)) {
                        return InteractionResultHolder.fail(stack);
                    }
                    MindControlManager.triggerDominatorPulse(sp);
                    sp.getCooldowns().addCooldown(this, MindControlManager.PULSE_COOLDOWN_TICKS);
                }
                case FOLLOW -> {
                    MindControlManager.issueFollowOrder(sp);
                    sp.getCooldowns().addCooldown(this, 8);
                }
                case ATTACK -> {
                    LivingEntity target = raycastLivingTarget(sp, 40.0);
                    if (target != null) {
                        MindControlManager.issueAttackOrder(sp, target);
                    } else {
                        sp.displayClientMessage(
                                Component.translatable("message.fib_mod.psychic_dominator.no_target"), true);
                    }
                    sp.getCooldowns().addCooldown(this, 8);
                }
                case MOVE_HOLD -> {
                    var hit = sp.pick(40.0, 0.0F, false);
                    if (hit != null) {
                        BlockPos pos = BlockPos.containing(hit.getLocation());
                        MindControlManager.issueMoveOrder(sp, pos);
                    }
                    sp.getCooldowns().addCooldown(this, 8);
                }
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        Mode mode = getMode(ctx.getItemInHand());
        if (mode == Mode.MOVE_HOLD && !ctx.getLevel().isClientSide && player instanceof ServerPlayer sp) {
            MindControlManager.issueMoveOrder(sp, ctx.getClickedPos());
            sp.getCooldowns().addCooldown(this, 8);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player,
                                                  LivingEntity target, InteractionHand hand) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        Mode mode = getMode(stack);
        if (mode == Mode.ATTACK && !player.level().isClientSide && player instanceof ServerPlayer sp) {
            MindControlManager.issueAttackOrder(sp, target);
            sp.getCooldowns().addCooldown(this, 8);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
        if (entity instanceof Player player && player.isShiftKeyDown() && player.level().isClientSide) {
            ModMessages.sendToServer(new MindControlActionPacket(MindControlActionPacket.ACTION_RELEASE_ALL));
            return true;
        }
        return false;
    }

    @Nullable
    private static LivingEntity raycastLivingTarget(ServerPlayer player, double maxDist) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(maxDist));
        AABB search = player.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.5);
        EntityHitResult res = ProjectileUtil.getEntityHitResult(
                player, eye, end, search,
                e -> e instanceof LivingEntity le && le.isAlive() && e != player,
                maxDist * maxDist);
        if (res != null && res.getEntity() instanceof LivingEntity le) {
            return le;
        }
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        Mode mode = getMode(stack);
        tooltip.add(Component.translatable("tooltip.fib_mod.psychic_dominator.mode",
                Component.translatable(mode.langKey).withStyle(mode.color)));
        tooltip.add(Component.translatable("tooltip.fib_mod.psychic_dominator.usage1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.psychic_dominator.usage2")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.psychic_dominator.usage3")
                .withStyle(ChatFormatting.DARK_PURPLE));
    }
}
