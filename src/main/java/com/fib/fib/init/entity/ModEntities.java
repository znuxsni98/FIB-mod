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

    public static final RegistryObject<EntityType<ModularTurretEntity>> MODULAR_TURRET =
            ENTITIES.register("modular_turret", () ->
                    EntityType.Builder.<ModularTurretEntity>of(ModularTurretEntity::new, MobCategory.MISC)
                            .sized(1.0F, 1.25F)
                            .clientTrackingRange(48)
                            .updateInterval(1)
                            .fireImmune()
                            .build("modular_turret")
            );

    public static final RegistryObject<EntityType<HellfireTurretEntity>> HELLFIRE_TURRET =
            ENTITIES.register("hellfire_turret", () ->
                    EntityType.Builder.<HellfireTurretEntity>of(HellfireTurretEntity::new, MobCategory.MISC)
                            .sized(1.6F, 2.2F)
                            .clientTrackingRange(64)
                            .updateInterval(1)
                            .fireImmune()
                            .build("hellfire_turret")
            );

    public static final RegistryObject<EntityType<TurretTracerEntity>> TURRET_TRACER =
            ENTITIES.register("turret_tracer", () ->
                    EntityType.Builder.<TurretTracerEntity>of(TurretTracerEntity::new, MobCategory.MISC)
                            .sized(0.2F, 0.2F)
                            .clientTrackingRange(128)
                            .updateInterval(1)
                            .build("turret_tracer")
            );

    /** 清理者（反真菌阵营）：穿黄色防护服的村民系外勤单位。 */
    public static final RegistryObject<EntityType<CryoCleanerEntity>> CRYO_CLEANER =
            ENTITIES.register("cryo_cleaner", () ->
                    EntityType.Builder.of(CryoCleanerEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(48)
                            .build("cryo_cleaner")
            );

    /** 真菌邪教徒：向真菌投放生物并破坏设施，死亡变异为真菌进化体。 */
    public static final RegistryObject<EntityType<FungalCultistEntity>> FUNGAL_CULTIST =
            ENTITIES.register("fungal_cultist", () ->
                    EntityType.Builder.of(FungalCultistEntity::new, MobCategory.MONSTER)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(48)
                            .build("fungal_cultist")
            );

    /** 冰冻手雷投射物。 */
    public static final RegistryObject<EntityType<CryoGrenadeEntity>> CRYO_GRENADE =
            ENTITIES.register("cryo_grenade", () ->
                    EntityType.Builder.<CryoGrenadeEntity>of(CryoGrenadeEntity::new, MobCategory.MISC)
                            .sized(0.3F, 0.3F)
                            .clientTrackingRange(64)
                            .updateInterval(2)
                            .build("cryo_grenade")
            );

    /** 生化反应炉玩家舱内隐形座椅实体。 */
    public static final RegistryObject<EntityType<BioReactorSeatEntity>> BIO_REACTOR_SEAT =
            ENTITIES.register("bio_reactor_seat", () ->
                    EntityType.Builder.<BioReactorSeatEntity>of(BioReactorSeatEntity::new, MobCategory.MISC)
                            .sized(0.01F, 0.01F)
                            .clientTrackingRange(16)
                            .updateInterval(4)
                            .fireImmune()
                            .build("bio_reactor_seat")
            );

    /** 冰冻炸弹高速冰钢破片（单枚 15 颗心伤害）。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.CryoShrapnelEntity>> CRYO_SHRAPNEL =
            ENTITIES.register("cryo_shrapnel", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.CryoShrapnelEntity>of(
                                    com.fib.fib.init.entity.custom.CryoShrapnelEntity::new,
                                    MobCategory.MISC)
                            .sized(0.3F, 0.3F)
                            .clientTrackingRange(64)
                            .updateInterval(2)
                            .build("cryo_shrapnel")
            );

    /** 地雷炽热金属破片（20-30 伤害，受部位盔甲与弹射物保护大幅减伤）。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.MineShrapnelEntity>> MINE_SHRAPNEL =
            ENTITIES.register("mine_shrapnel", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.MineShrapnelEntity>of(
                                    com.fib.fib.init.entity.custom.MineShrapnelEntity::new,
                                    MobCategory.MISC)
                            .sized(0.25F, 0.25F)
                            .clientTrackingRange(64)
                            .updateInterval(2)
                            .build("mine_shrapnel")
            );

    /** 反坦克地雷实体。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.AntiTankMineEntity>> ANTI_TANK_MINE =
            ENTITIES.register("anti_tank_mine", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.AntiTankMineEntity>of(
                                    com.fib.fib.init.entity.custom.AntiTankMineEntity::new,
                                    MobCategory.MISC)
                            .sized(0.72F, 0.22F)
                            .clientTrackingRange(48)
                            .updateInterval(4)
                            .build("anti_tank_mine")
            );

    /** 标准地雷实体。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.LandmineEntity>> LANDMINE =
            ENTITIES.register("landmine", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.LandmineEntity>of(
                                    com.fib.fib.init.entity.custom.LandmineEntity::new,
                                    MobCategory.MISC)
                            .sized(0.45F, 0.16F)
                            .clientTrackingRange(48)
                            .updateInterval(4)
                            .build("landmine")
            );

    /** 跳雷实体。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.BouncingMineEntity>> BOUNCING_MINE =
            ENTITIES.register("bouncing_mine", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.BouncingMineEntity>of(
                                    com.fib.fib.init.entity.custom.BouncingMineEntity::new,
                                    MobCategory.MISC)
                            .sized(0.38F, 0.26F)
                            .clientTrackingRange(48)
                            .updateInterval(2)
                            .build("bouncing_mine")
            );

    /** 冰冻地雷实体。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.CryoMineEntity>> CRYO_MINE =
            ENTITIES.register("cryo_mine", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.CryoMineEntity>of(
                                    com.fib.fib.init.entity.custom.CryoMineEntity::new,
                                    MobCategory.MISC)
                            .sized(0.48F, 0.18F)
                            .clientTrackingRange(48)
                            .updateInterval(4)
                            .build("cryo_mine")
            );

    /** 冰冻炸弹实体（原尺寸 1:1 渲染，支持密码定时与密码解除）。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.CryoBombEntity>> CRYO_BOMB =
            ENTITIES.register("cryo_bomb", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.CryoBombEntity>of(
                                    com.fib.fib.init.entity.custom.CryoBombEntity::new,
                                    MobCategory.MISC)
                            .sized(0.85F, 0.85F)
                            .clientTrackingRange(64)
                            .updateInterval(2)
                            .fireImmune()
                            .build("cryo_bomb")
            );

    /** 绊线锚点实体。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.TripwireAnchorEntity>> TRIPWIRE_ANCHOR =
            ENTITIES.register("tripwire_anchor", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.TripwireAnchorEntity>of(
                                    com.fib.fib.init.entity.custom.TripwireAnchorEntity::new,
                                    MobCategory.MISC)
                            .sized(0.2F, 0.2F)
                            .clientTrackingRange(64)
                            .updateInterval(4)
                            .build("tripwire_anchor")
            );

    /** 贴附在方块上的炸绷实体（无限叠加层数）。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.ExplosiveBandageEntity>> EXPLOSIVE_BANDAGE =
            ENTITIES.register("explosive_bandage", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.ExplosiveBandageEntity>of(
                                    com.fib.fib.init.entity.custom.ExplosiveBandageEntity::new,
                                    MobCategory.MISC)
                            .sized(0.42F, 0.42F)
                            .clientTrackingRange(64)
                            .updateInterval(4)
                            .build("explosive_bandage")
            );

    /** 炸脾摔炮投射物。 */
    public static final RegistryObject<EntityType<com.fib.fib.init.entity.custom.SnapHoneycombEntity>> SNAP_HONEYCOMB =
            ENTITIES.register("snap_honeycomb", () ->
                    EntityType.Builder.<com.fib.fib.init.entity.custom.SnapHoneycombEntity>of(
                                    com.fib.fib.init.entity.custom.SnapHoneycombEntity::new,
                                    MobCategory.MISC)
                            .sized(0.25F, 0.25F)
                            .clientTrackingRange(64)
                            .updateInterval(4)
                            .build("snap_honeycomb")
            );

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }
}
