package com.fib.fib.init.entity.custom;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.SporeHierarchy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * 真菌邪教徒：崇拜真菌但不被真菌接纳的狂热破坏者。
 * <ul>
 *   <li>不带 Spore 友军免疫标记，会被真菌生物主动攻击，自身也会躲避近身真菌；</li>
 *   <li>主动向周围真菌生物投放弱化“祭品”生物供其击杀进化，投放后立即远离；</li>
 *   <li>主动破坏玩家/村民设施（门、光源、工作台、熔炉、箱子、耕地、炮塔等）；</li>
 *   <li>死亡时变异为 Spore 真菌进化体（被冰冻/寒冷伤害击杀时抑制变异）。</li>
 * </ul>
 */
public class FungalCultistEntity extends Monster implements GeoEntity {

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public static final TagKey<Block> SABOTAGE_TARGETS = TagKey.create(
            Registries.BLOCK, new ResourceLocation(FIBMod.MOD_ID, "cultist_sabotage_targets"));

    private static final EntityDataAccessor<Integer> DATA_SABOTAGE_TICKS =
            SynchedEntityData.defineId(FungalCultistEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_OFFERING_TICKS =
            SynchedEntityData.defineId(FungalCultistEntity.class, EntityDataSerializers.INT);

    /** Spore 进化体候选池（运行时按注册表存在性过滤，零编译期硬依赖）。 */
    private static final List<String> EVOLVED_SPORE_POOL = List.of(
            "spore:knight",
            "spore:griefer",
            "spore:leaper",
            "spore:slasher",
            "spore:braiomil",
            "spore:spitter",
            "spore:stalker",
            "spore:brute",
            "spore:thorn",
            "spore:scamper"
    );

    private int offeringsRemaining = 3;
    private int fleeAfterOfferingTicks = 0;
    @Nullable
    private Vec3 lastFedFungusPos = null;

    public FungalCultistEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 10;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 24.0D)
                .add(Attributes.ARMOR, 2.0D)
                .add(Attributes.ATTACK_DAMAGE, 4.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.33D)
                .add(Attributes.FOLLOW_RANGE, 28.0D);
    }


    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle_controller", 4, event ->
                event.setAndContinue(RawAnimation.begin().thenLoop("idle"))));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_SABOTAGE_TICKS, 0);
        this.entityData.define(DATA_OFFERING_TICKS, 0);
    }

    public int getSabotageTicks() {
        return this.entityData.get(DATA_SABOTAGE_TICKS);
    }

    public void setSabotageTicks(int ticks) {
        this.entityData.set(DATA_SABOTAGE_TICKS, Math.max(0, ticks));
    }

    public int getOfferingTicks() {
        return this.entityData.get(DATA_OFFERING_TICKS);
    }

    public void setOfferingTicks(int ticks) {
        this.entityData.set(DATA_OFFERING_TICKS, Math.max(0, ticks));
    }

    public int getOfferingsRemaining() {
        return offeringsRemaining;
    }

    public void consumeOffering(Vec3 fungusPos) {
        if (this.offeringsRemaining > 0) {
            this.offeringsRemaining--;
        }
        this.lastFedFungusPos = fungusPos;
        this.fleeAfterOfferingTicks = 60;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        // 躲避贴脸的 Spore 真菌（会被真菌攻击，因此保持距离）
        this.goalSelector.addGoal(1, new AvoidEntityGoal<>(this, LivingEntity.class,
                SporeHierarchy::isSporeMob, 9.0F, 1.15D, 1.35D, LivingEntity::isAlive));
        // 投放完毕后短暂反向疾跑远离
        this.goalSelector.addGoal(2, new FleeAfterOfferingGoal(this));
        // 主动向周围真菌投放弱化生物并远离
        this.goalSelector.addGoal(3, new CultistFeedFungiGoal(this));
        // 破坏玩家/村民设施与炮塔
        this.goalSelector.addGoal(4, new CultistSabotageGoal(this));
        // 受击时的撬棍近战自卫
        this.goalSelector.addGoal(5, new MeleeAttackGoal(this, 1.05D, false));
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.85D));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));

        // 仅在被非真菌实体攻击时反击（绝不反打自己崇拜的真菌）
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                LivingEntity attacker = FungalCultistEntity.this.getLastHurtByMob();
                if (attacker != null && SporeHierarchy.isSporeMob(attacker)) {
                    return false;
                }
                return super.canUse();
            }
        });
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!level().isClientSide) {
            if (getSabotageTicks() > 0) {
                setSabotageTicks(getSabotageTicks() - 1);
            }
            if (getOfferingTicks() > 0) {
                setOfferingTicks(getOfferingTicks() - 1);
            }
            if (fleeAfterOfferingTicks > 0) {
                fleeAfterOfferingTicks--;
            }
        } else if (getOfferingTicks() > 0 && this.tickCount % 2 == 0) {
            level().addParticle(ParticleTypes.WITCH,
                    this.getX() + (random.nextDouble() - 0.5D) * 0.6D,
                    this.getY() + 1.2D + random.nextDouble() * 0.4D,
                    this.getZ() + (random.nextDouble() - 0.5D) * 0.6D,
                    0.0D, 0.05D, 0.0D);
        }
    }

    @Override
    public void die(@NotNull DamageSource damageSource) {
        super.die(damageSource);
        if (level().isClientSide || !(level() instanceof ServerLevel sl)) {
            return;
        }
        // 被寒冷/冰冻伤害击杀时抑制死亡变异（形成清理者克制闭环）
        if (SporeHierarchy.isColdDamage(damageSource) || this.getTicksFrozen() >= this.getTicksRequiredToFreeze()) {
            sl.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY() + 1.0D, getZ(),
                    28, 0.5D, 0.7D, 0.5D, 0.04D);
            return;
        }
        spawnEvolvedFormOnDeath(sl);
    }

    private void spawnEvolvedFormOnDeath(ServerLevel level) {
        EntityType<?> chosen = null;
        if (ModList.get().isLoaded("spore")) {
            List<EntityType<?>> validTypes = new ArrayList<>();
            for (String idStr : EVOLVED_SPORE_POOL) {
                ResourceLocation rl = ResourceLocation.tryParse(idStr);
                if (rl != null && ForgeRegistries.ENTITY_TYPES.containsKey(rl)) {
                    EntityType<?> et = ForgeRegistries.ENTITY_TYPES.getValue(rl);
                    if (et != null) {
                        validTypes.add(et);
                    }
                }
            }
            if (!validTypes.isEmpty()) {
                chosen = validTypes.get(this.random.nextInt(validTypes.size()));
            }
        }
        // 未安装 Spore 时的安全降级
        if (chosen == null) {
            chosen = EntityType.HUSK;
        }

        Entity spawned = chosen.create(level);
        if (spawned == null) return;
        spawned.moveTo(this.getX(), this.getY(), this.getZ(), this.getYRot(), this.getXRot());
        if (spawned instanceof Mob mob) {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(this.blockPosition()),
                    MobSpawnType.CONVERSION, null, null);
        }
        level.addFreshEntity(spawned);
        level.sendParticles(ParticleTypes.CRIMSON_SPORE, getX(), getY() + 1.0D, getZ(),
                36, 0.6D, 0.8D, 0.6D, 0.06D);
        level.sendParticles(ParticleTypes.WITCH, getX(), getY() + 1.0D, getZ(),
                20, 0.5D, 0.6D, 0.5D, 0.04D);
        level.playSound(null, getX(), getY(), getZ(),
                SoundEvents.ZOMBIE_VILLAGER_CONVERTED, this.getSoundSource(), 1.1F, 0.75F);
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("OfferingsRemaining", this.offeringsRemaining);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("OfferingsRemaining")) {
            this.offeringsRemaining = Math.max(0, tag.getInt("OfferingsRemaining"));
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.EVOKER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) {
        return SoundEvents.EVOKER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.EVOKER_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.82F;
    }

    public static boolean checkCultistSpawnRules(EntityType<FungalCultistEntity> type,
                                                 ServerLevelAccessor level,
                                                 MobSpawnType reason,
                                                 BlockPos pos,
                                                 RandomSource random) {
        return checkMonsterSpawnRules(type, level, reason, pos, random);
    }

    // ==================== 投放后远离 AI ====================

    private static final class FleeAfterOfferingGoal extends Goal {
        private final FungalCultistEntity mob;

        FleeAfterOfferingGoal(FungalCultistEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return mob.fleeAfterOfferingTicks > 0 && mob.lastFedFungusPos != null;
        }

        @Override
        public boolean canContinueToUse() {
            return mob.fleeAfterOfferingTicks > 0 && mob.lastFedFungusPos != null;
        }

        @Override
        public void tick() {
            if (mob.lastFedFungusPos == null) return;
            if (mob.getNavigation().isDone()) {
                Vec3 away = DefaultRandomPos.getPosAway(mob, 14, 4, mob.lastFedFungusPos);
                if (away != null) {
                    mob.getNavigation().moveTo(away.x, away.y, away.z, 1.3D);
                }
            }
        }
    }

    // ==================== 主动向周围真菌投放生物 AI ====================

    private static final class CultistFeedFungiGoal extends Goal {
        private final FungalCultistEntity mob;
        @Nullable
        private LivingEntity targetFungus;
        private int cooldown = 100;
        private int castTicks = 0;

        CultistFeedFungiGoal(FungalCultistEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.getOfferingsRemaining() <= 0) return false;
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            if (!(mob.level() instanceof ServerLevel sl)) return false;

            AABB box = mob.getBoundingBox().inflate(24.0D);
            List<LivingEntity> fungi = sl.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && SporeHierarchy.isSporeMob(e)
                            && mob.distanceToSqr(e) >= 64.0D); // 至少 8 格以外，避免贴脸送死
            if (fungi.isEmpty()) {
                cooldown = 80;
                return false;
            }
            // 优先挑选低级感染体喂养
            LivingEntity best = fungi.get(0);
            int bestTier = SporeHierarchy.getMobTier(best);
            for (LivingEntity f : fungi) {
                int tier = SporeHierarchy.getMobTier(f);
                if (tier < bestTier) {
                    best = f;
                    bestTier = tier;
                }
            }
            this.targetFungus = best;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (targetFungus == null || !targetFungus.isAlive()) return false;
            double d2 = mob.distanceToSqr(targetFungus);
            return castTicks < 28 && d2 >= 49.0D && d2 <= 28.0D * 28.0D;
        }

        @Override
        public void start() {
            castTicks = 0;
        }

        @Override
        public void stop() {
            targetFungus = null;
            castTicks = 0;
            mob.setOfferingTicks(0);
            cooldown = 600; // 30s 冷却
        }

        @Override
        public void tick() {
            if (targetFungus == null || !(mob.level() instanceof ServerLevel sl)) return;
            mob.getLookControl().setLookAt(targetFungus, 30.0F, 30.0F);
            double d2 = mob.distanceToSqr(targetFungus);

            // 保持在 10~16 格安全距离释放祭品
            if (d2 > 256.0D) {
                mob.getNavigation().moveTo(targetFungus, 1.0D);
                return;
            }
            mob.getNavigation().stop();
            castTicks++;
            mob.setOfferingTicks(10);

            if (castTicks == 1) {
                sl.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.EVOKER_PREPARE_SUMMON, mob.getSoundSource(), 0.9F, 0.9F);
            }

            if (castTicks >= 25) {
                spawnOfferingsNear(sl, targetFungus);
                mob.consumeOffering(targetFungus.position());
                castTicks = 28;
            }
        }

        private void spawnOfferingsNear(ServerLevel level, LivingEntity fungus) {
            int count = 1 + mob.random.nextInt(2); // 1~2 只弱化宿主
            for (int i = 0; i < count; i++) {
                EntityType<? extends Mob> baitType = switch (mob.random.nextInt(3)) {
                    case 0 -> EntityType.PIG;
                    case 1 -> EntityType.SHEEP;
                    default -> EntityType.ZOMBIE;
                };
                Mob bait = baitType.create(level);
                if (bait == null) continue;

                double angle = mob.random.nextDouble() * Math.PI * 2.0D;
                double dist = 2.5D + mob.random.nextDouble() * 2.0D;
                double sx = fungus.getX() + Math.cos(angle) * dist;
                double sz = fungus.getZ() + Math.sin(angle) * dist;
                double sy = fungus.getY();

                bait.moveTo(sx, sy, sz, mob.random.nextFloat() * 360.0F, 0.0F);
                bait.finalizeSpawn(level, level.getCurrentDifficultyAt(bait.blockPosition()),
                        MobSpawnType.MOB_SUMMONED, null, null);
                // 压低血量并施加重度缓慢，便于真菌快速击杀
                bait.setHealth(Math.min(bait.getMaxHealth(), 6.0F));
                bait.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 2));
                bait.addTag("fib_cultist_offering");
                level.addFreshEntity(bait);

                level.sendParticles(ParticleTypes.CRIMSON_SPORE, sx, sy + 0.8D, sz,
                        14, 0.4D, 0.4D, 0.4D, 0.03D);
            }
            level.playSound(null, fungus.getX(), fungus.getY(), fungus.getZ(),
                    SoundEvents.SPLASH_POTION_BREAK, mob.getSoundSource(), 0.9F, 0.7F);
        }
    }

    // ==================== 破坏玩家/村民设施 AI ====================

    private static final class CultistSabotageGoal extends Goal {
        private final FungalCultistEntity mob;
        @Nullable
        private BlockPos targetBlock;
        @Nullable
        private AbstractTurretEntity targetTurret;
        private int scanCooldown = 40;
        private int breakProgressTicks = 0;
        private static final int BREAK_DURATION = 60; // 3s 可打断

        CultistSabotageGoal(FungalCultistEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            if (!sl.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return false;
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            if (scanCooldown > 0) {
                scanCooldown--;
                return false;
            }
            scanCooldown = 50;

            // 1. 优先检查附近 14 格内是否有炮塔设施
            AABB turretBox = mob.getBoundingBox().inflate(14.0D);
            List<AbstractTurretEntity> turrets = sl.getEntitiesOfClass(
                    AbstractTurretEntity.class, turretBox, Entity::isAlive);
            if (!turrets.isEmpty()) {
                this.targetTurret = turrets.get(0);
                this.targetBlock = null;
                return true;
            }

            // 2. 扫描 16 格内可破坏的玩家/村民设施方块
            this.targetTurret = null;
            this.targetBlock = findSabotageBlock(sl, mob.blockPosition());
            return this.targetBlock != null;
        }

        @Override
        public boolean canContinueToUse() {
            if (!(mob.level() instanceof ServerLevel sl)) return false;
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            if (targetTurret != null) {
                return targetTurret.isAlive() && mob.distanceToSqr(targetTurret) <= 18.0D * 18.0D;
            }
            if (targetBlock != null) {
                BlockState state = sl.getBlockState(targetBlock);
                return !state.isAir() && state.is(SABOTAGE_TARGETS)
                        && mob.blockPosition().distSqr(targetBlock) <= 18.0D * 18.0D;
            }
            return false;
        }

        @Override
        public void start() {
            breakProgressTicks = 0;
        }

        @Override
        public void stop() {
            if (targetBlock != null && mob.level() instanceof ServerLevel sl) {
                sl.destroyBlockProgress(mob.getId(), targetBlock, -1);
            }
            targetBlock = null;
            targetTurret = null;
            breakProgressTicks = 0;
            mob.setSabotageTicks(0);
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (!(mob.level() instanceof ServerLevel sl)) return;

            if (targetTurret != null) {
                mob.getLookControl().setLookAt(targetTurret, 30.0F, 30.0F);
                double d2 = mob.distanceToSqr(targetTurret);
                if (d2 > 6.25D) {
                    mob.getNavigation().moveTo(targetTurret, 1.05D);
                    return;
                }
                mob.getNavigation().stop();
                breakProgressTicks++;
                mob.setSabotageTicks(8);
                if (breakProgressTicks % 16 == 0) {
                    targetTurret.hurt(mob.damageSources().mobAttack(mob), 6.0F);
                    sl.playSound(null, targetTurret.getX(), targetTurret.getY(), targetTurret.getZ(),
                            SoundEvents.ANVIL_LAND, mob.getSoundSource(), 0.45F, 1.4F);
                }
                return;
            }

            if (targetBlock == null) return;
            Vec3 center = Vec3.atCenterOf(targetBlock);
            mob.getLookControl().setLookAt(center.x, center.y, center.z, 30.0F, 30.0F);
            double d2 = mob.position().distanceToSqr(center);
            if (d2 > 6.25D) {
                if (mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(center.x, center.y, center.z, 1.0D);
                }
                return;
            }

            mob.getNavigation().stop();
            breakProgressTicks++;
            mob.setSabotageTicks(8);

            int stage = Math.min(9, (breakProgressTicks * 10) / BREAK_DURATION);
            sl.destroyBlockProgress(mob.getId(), targetBlock, stage);

            if (breakProgressTicks % 12 == 0) {
                sl.playSound(null, targetBlock, SoundEvents.WOOD_HIT, mob.getSoundSource(), 0.8F, 0.85F);
            }

            if (breakProgressTicks >= BREAK_DURATION) {
                BlockState state = sl.getBlockState(targetBlock);
                sl.destroyBlockProgress(mob.getId(), targetBlock, -1);
                if (state.is(Blocks.FARMLAND)) {
                    sl.setBlock(targetBlock, Blocks.DIRT.defaultBlockState(), 3);
                } else {
                    sl.destroyBlock(targetBlock, true, mob);
                }
                targetBlock = null;
                breakProgressTicks = 0;
            }
        }

        @Nullable
        private BlockPos findSabotageBlock(ServerLevel level, BlockPos origin) {
            BlockPos best = null;
            double bestDistSqr = Double.MAX_VALUE;
            int radius = 14;
            for (int dx = -radius; dx <= radius; dx += 2) {
                for (int dz = -radius; dz <= radius; dz += 2) {
                    for (int dy = -3; dy <= 4; dy++) {
                        BlockPos pos = origin.offset(dx, dy, dz);
                        double d2 = origin.distSqr(pos);
                        if (d2 >= bestDistSqr || !level.isLoaded(pos)) continue;
                        BlockState state = level.getBlockState(pos);
                        if (state.is(SABOTAGE_TARGETS)) {
                            best = pos;
                            bestDistSqr = d2;
                        }
                    }
                }
            }
            return best;
        }
    }
}
