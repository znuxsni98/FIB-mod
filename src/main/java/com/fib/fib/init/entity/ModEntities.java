package com.fib.fib.init.entity;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.boss.*;
import com.fib.fib.init.entity.custom.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, FIBMod.MOD_ID);

    public static final RegistryObject<EntityType<HajjiAuthorEntity>> HAJJI_AUTHOR =
            ENTITIES.register("hajji_author", () ->
                    EntityType.Builder.of(HajjiAuthorEntity::new, MobCategory.MONSTER)
                            .sized(1.2F, 2.0F)    //尺寸
                            .clientTrackingRange(64)       //更新距离-单位格
                            .fireImmune()                           //免疫火焰
                            .build("hajji_author")
            );

    public static final RegistryObject<EntityType<IceBall>> ICE_BALL =
            ENTITIES.register("ice_ball", () ->
                    EntityType.Builder.<IceBall>of(IceBall::new, MobCategory.MISC)
                            .sized(0.25F, 0.25F)
                            .clientTrackingRange(4)
                            .updateInterval(10)
                            .build("ice_ball")
            );

    /**
     * 煤球弹投射物。
     *
     * <p>比雪球<b>小一号</b>（作者要求），所以碰撞箱取 0.2 而不是雪球的 0.25。
     * 追踪距离给 64，因为它是手掷物、飞得比雪球远。</p>
     */
    public static final RegistryObject<EntityType<CoalBallEntity>> COAL_BALL =
            ENTITIES.register("coal_ball", () ->
                    EntityType.Builder.<CoalBallEntity>of(CoalBallEntity::new, MobCategory.MISC)
                            // 【碰撞箱】作者指定 <b>1.2 格</b>。
                            //
                            // 演变过程：0.2（太细，高速飞行常从敌人身侧穿过）
                            //   → 0.6（改善，但远距离仍不够）
                            //   → <b>1.2</b>（当前，接近一整个方块，命中判定足够宽松）。
                            //
                            // 注意：碰撞箱变大会让它在视觉上"提前"炸开 ——
                            // 因为碰撞从边缘就开始算。1.2 格的实际效果相当于
                            // 目标身上任何一点进入煤球中心 0.6 格范围即触发。
                            .sized(1.2F, 1.2F)
                            .clientTrackingRange(64)
                            .updateInterval(2)
                            .build("coal_ball")
            );

    public static final RegistryObject<EntityType<DimensionalCrackEntity>> DIMENSIONAL_CRACK =
            ENTITIES.register("dimensional_crack", () ->
                    EntityType.Builder.of(DimensionalCrackEntity::new, MobCategory.MISC) // 杂项分类
                            .sized(2.0F, 3.0F)      // 宽 2、高 3；厚度 0.5 由 DimensionalCrackEntity#makeBoundingBox 定
                            .clientTrackingRange(32)
                            .build("dimensional_crack")
            );

    public static final RegistryObject<EntityType<GrapplingHookEntity>> GRAPPLING_HOOK =
            ENTITIES.register("grappling_hook", () ->
                    EntityType.Builder.<GrapplingHookEntity>of(GrapplingHookEntity::new, MobCategory.MISC)
                            .sized(0.35F, 0.35F)
                            .clientTrackingRange(64)
                            .updateInterval(1)
                            .build("grappling_hook")
            );

    /** 核武器实体：碰撞箱 1.5 × 3 格（模型立起来约 3 格高），追踪距离给足。 */
    public static final RegistryObject<EntityType<NukeEntity>> NUKE =
            ENTITIES.register("nuke", () ->
                    EntityType.Builder.<NukeEntity>of(NukeEntity::new, MobCategory.MISC)
                            .sized(1.5F, 3.0F)
                            .clientTrackingRange(32)
                            .updateInterval(1)
                            .fireImmune()
                            .build("nuke")
            );

    /**
     * 模块化炮塔。
     *
     * <p>碰撞箱 <b>1.0 × 1.25</b>。</p>
     *
     * <p><b>注意</b>：模型实测包围盒 X 约 1.80 格、Z 约 2.30 格（枪管伸出）、Y 高 1.56 格，
     * 都<b>大于</b>碰撞箱。也就是说枪管与小臂会露在碰撞箱外——
     * 这是刻意的取舍：碰撞箱只罩住「三脚架 + 云台主体」，
     * 否则炮塔占位太大、放不进角落，而且会挡住玩家走位。
     * 副作用是实体之间的碰撞（例如别的怪挤过来）不会碰到枪管，
     * 但炮塔本身不可推动（{@code isPushable()=false}），实际影响很小。</p>
     *
     * <p>{@code MobCategory.MISC} + {@code fireImmune}；追踪距离 48 格、每 tick 更新
     * （瞄准角是高频同步量，pull 粒度粗了会看到转向一顿一顿）。
     * <b>不申请区块强加载</b>，见 {@code ModularTurretEntity} 类注释。</p>
     */
    public static final RegistryObject<EntityType<ModularTurretEntity>> MODULAR_TURRET =
            ENTITIES.register("modular_turret", () ->
                    EntityType.Builder.<ModularTurretEntity>of(ModularTurretEntity::new, MobCategory.MISC)
                            .sized(1.0F, 1.25F)
                            .clientTrackingRange(48)
                            .updateInterval(1)
                            .fireImmune()
                            .build("modular_turret")
            );


    /**
     * 盖特地狱火防空机炮。
     *
     * <p>比模块化炮塔更大更重：碰撞箱 1.6 × 2.2，追踪距离 64 格
     * （探测半径是模块化炮塔的 3 倍，需要更远的同步距离）。</p>
     */
    public static final RegistryObject<EntityType<HellfireTurretEntity>> HELLFIRE_TURRET =
            ENTITIES.register("hellfire_turret", () ->
                    EntityType.Builder.<HellfireTurretEntity>of(HellfireTurretEntity::new, MobCategory.MISC)
                            .sized(1.6F, 2.2F)
                            .clientTrackingRange(64)
                            .updateInterval(1)
                            .fireImmune()
                            .build("hellfire_turret")
            );

    /**
     * 炮塔曳光弹（机炮子弹 + 火箭弹）。
     *
     * <p>极小的碰撞箱、每 tick 更新、高速飞行。</p>
     *
     * <p><b>追踪距离为什么是 128</b>：攻击距离虽然不设上限，但实际交战距离
     * 由探测半径决定（地狱火 144 格）。若 clientTrackingRange 只有 64，
     * 那么 100 格外的交火会出现「敌人掉血了，但玩家看不到任何曳光」——
     * 远距离射击完全失去视觉反馈。抬到 128 格覆盖绝大部分实战场景。</p>
     */
    public static final RegistryObject<EntityType<TurretTracerEntity>> TURRET_TRACER =
            ENTITIES.register("turret_tracer", () ->
                    EntityType.Builder.<TurretTracerEntity>of(TurretTracerEntity::new, MobCategory.MISC)
                            .sized(0.2F, 0.2F)
                            .clientTrackingRange(128)
                            .updateInterval(1)
                            .build("turret_tracer")
            );


    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }
}
