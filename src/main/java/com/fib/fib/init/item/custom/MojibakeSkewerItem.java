package com.fib.fib.init.item.custom;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 锟斤拷（整活乱码食物）：
 * 食用回复 6 点饱食度（随时可吃），并随机触发 5 种「编码溢出现象」之一。
 */
public class MojibakeSkewerItem extends Item {

    public static final FoodProperties FOOD = new FoodProperties.Builder()
            .nutrition(6)
            .saturationMod(0.6F)
            .alwaysEat()
            .build();

    private static final String[] GLITCH_LINES = {
            "锟斤拷烫烫烫屯屯屯...",
            "UTF-8 -> GBK -> 锟斤拷锟斤拷锟斤拷！",
            "0xEF 0xBF 0xBD [DECODE_ERR]",
            "警告：味蕾缓冲区溢出！",
            "正在尝试用 GB2312 解析你的胃..."
    };

    public MojibakeSkewerItem(Properties properties) {
        super(properties.food(FOOD));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (!level.isClientSide) {
            RandomSource rand = entity.getRandom();
            int roll = rand.nextInt(5);
            String line = GLITCH_LINES[rand.nextInt(GLITCH_LINES.length)];

            switch (roll) {
                case 0 -> {
                    // 缓冲区溢出：速度 II + 急迫 II + 随机原版怪声
                    entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 300, 1));
                    entity.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 300, 1));
                    SoundEvent[] weird = {
                            SoundEvents.VILLAGER_YES, SoundEvents.ENDERMAN_SCREAM,
                            SoundEvents.SHEEP_AMBIENT, SoundEvents.CHICKEN_EGG
                    };
                    level.playSound(null, entity.blockPosition(), weird[rand.nextInt(weird.length)],
                            SoundSource.PLAYERS, 0.9F, 0.7F + rand.nextFloat() * 0.8F);
                }
                case 1 -> {
                    // 指针越界：安全短距随机瞬移 3~8 格 + 缓降
                    double ox = entity.getX();
                    double oy = entity.getY();
                    double oz = entity.getZ();
                    for (int tries = 0; tries < 10; tries++) {
                        double tx = ox + (rand.nextDouble() - 0.5D) * 14.0D;
                        double ty = oy + (rand.nextInt(5) - 2);
                        double tz = oz + (rand.nextDouble() - 0.5D) * 14.0D;
                        BlockPos bp = BlockPos.containing(tx, ty, tz);
                        if (level.isLoaded(bp) && level.isEmptyBlock(bp) && level.isEmptyBlock(bp.above())
                                && !level.isEmptyBlock(bp.below())) {
                            entity.teleportTo(tx, ty, tz);
                            entity.resetFallDistance();
                            break;
                        }
                    }
                    entity.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0));
                    level.playSound(null, entity.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT,
                            SoundSource.PLAYERS, 0.9F, 1.3F);
                }
                case 2 -> {
                    // 烫烫烫：纯视觉火焰粒子 + 12 秒防火
                    line = "烫烫烫烫烫烫烫烫！";
                    entity.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 240, 0));
                    if (level instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.FLAME, entity.getX(), entity.getY() + 1.0D, entity.getZ(),
                                24, 0.45D, 0.5D, 0.45D, 0.06D);
                    }
                    level.playSound(null, entity.blockPosition(), SoundEvents.FIRE_AMBIENT,
                            SoundSource.PLAYERS, 1.0F, 1.4F);
                }
                case 3 -> {
                    // UTF-8 对齐：净化 1 个负面效果 + 回血 + 掉落经验
                    List<MobEffect> harmful = new ArrayList<>();
                    for (MobEffectInstance inst : entity.getActiveEffects()) {
                        if (inst.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                            harmful.add(inst.getEffect());
                        }
                    }
                    if (!harmful.isEmpty()) {
                        entity.removeEffect(harmful.get(rand.nextInt(harmful.size())));
                    }
                    entity.heal(4.0F);
                    if (level instanceof ServerLevel sl) {
                        sl.addFreshEntity(new ExperienceOrb(sl, entity.getX(), entity.getY() + 0.5D, entity.getZ(), 12));
                        sl.sendParticles(ParticleTypes.PORTAL, entity.getX(), entity.getY() + 1.0D, entity.getZ(),
                                20, 0.4D, 0.5D, 0.4D, 0.12D);
                    }
                    level.playSound(null, entity.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                            SoundSource.PLAYERS, 0.9F, 1.2F);
                }
                default -> {
                    // 内存泄漏：周围 6 格敌对生物发光 + 缓慢，自己轻微反胃 3 秒
                    AABB box = entity.getBoundingBox().inflate(6.0D);
                    for (Mob mob : level.getEntitiesOfClass(Mob.class, box, LivingEntity::isAlive)) {
                        mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0));
                        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
                    }
                    entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0));
                    level.playSound(null, entity.blockPosition(), SoundEvents.BEACON_DEACTIVATE,
                            SoundSource.PLAYERS, 0.8F, 1.6F);
                }
            }

            if (entity instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.literal("§d§kXX§r §b" + line + " §d§kXX"), true);
            }
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("§d§k锟斤拷烫烫烫§r ").append(
                Component.translatable("tooltip.fib_mod.mojibake_skewer.subtitle").withStyle(ChatFormatting.LIGHT_PURPLE)));
        tooltip.add(Component.translatable("tooltip.fib_mod.mojibake_skewer.desc").withStyle(ChatFormatting.GRAY));
    }
}
