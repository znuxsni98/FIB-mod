package com.fib.fib.miscellaneous.turret;

import com.fib.fib.init.entity.custom.HellfireTurretEntity;
import com.fib.fib.init.entity.custom.ModularTurretEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 炮塔本体物品：右击方块放置炮塔实体。
 *
 * <p>放置时做两件事：</p>
 * <ol>
 *   <li><b>贴地吸附</b>：X/Z 对齐到方块中心（{@code +0.5}），Y 落在方块顶面</li>
 *   <li><b>朝向玩家</b>：yaw 取「玩家 → 炮塔」的反向，让枪口（模型 −Z）指着玩家来路</li>
 * </ol>
 */
public class ModularTurretItem extends Item {

    /** 该物品放置哪种炮塔。 */
    private final boolean hellfire;

    public ModularTurretItem(Item.Properties props) {
        this(props, false);
    }

    /**
     * @param hellfire true = 放置盖特地狱火防空机炮；false = 放置模块化炮塔
     */
    public ModularTurretItem(Item.Properties props, boolean hellfire) {
        super(props);
        this.hellfire = hellfire;
    }
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        Direction face = context.getClickedFace();

        // 放置在点击面的相邻格
        BlockPos spawnPos = clicked.relative(face);
        if (!level.getBlockState(spawnPos).isAir()) {
            spawnPos = clicked.above();
        }

        if (!level.mayInteract(context.getPlayer(), spawnPos)) {
            return InteractionResult.FAIL;
        }

        // 贴地吸附的前提：脚下必须是实心方块，否则炮塔会悬空
        BlockPos below = spawnPos.below();
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
            if (context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("fib_mod.turret.need_ground"),
                        true);
            }
            return InteractionResult.FAIL;
        }

        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        ServerLevel serverLevel = (ServerLevel) level;
        Vec3 playerPos = context.getPlayer() == null
                ? Vec3.atCenterOf(spawnPos)
                : context.getPlayer().position();

        // 枪口朝玩家：yaw 用 atan2(-dx, dz)，与 Entity.calculateViewVector 的约定一致
        double dx = playerPos.x - (spawnPos.getX() + 0.5D);
        double dz = playerPos.z - (spawnPos.getZ() + 0.5D);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));

        // 两种炮塔现在都继承自 AbstractTurretEntity（不再互相继承），
        // 所以用基类接收，后续调用无需分支。
        com.fib.fib.init.entity.custom.AbstractTurretEntity turret = this.hellfire
                ? new HellfireTurretEntity(serverLevel, spawnPos, yaw)
                : new ModularTurretEntity(serverLevel, spawnPos, yaw);
        // 记录放置者：智能芯片用它做「正在攻击我的玩家优先」判定
        turret.setOwner(context.getPlayer());
        // 新放下的炮塔给一点初始电，否则玩家会以为它是坏的（之后靠外部供电）
        // 用 addEnergy 直写：receiveEnergy 会被 maxReceive=2000 截断
        // （INITIAL_ENERGY 是 20000，走 receiveEnergy 只能进 2000）
        turret.getEnergyStorage().addEnergy(
                com.fib.fib.init.entity.custom.AbstractTurretEntity.INITIAL_ENERGY);
        serverLevel.addFreshEntity(turret);

        serverLevel.playSound(null, spawnPos, SoundEvents.ANVIL_PLACE,
                SoundSource.BLOCKS, 0.8F, 1.2F);

        if (context.getPlayer() != null && !context.getPlayer().isCreative()) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }
}
