package com.fib.fib.network.packet;

import com.fib.fib.init.blockentity.CryoBombBlockEntity;
import com.fib.fib.init.entity.custom.CryoBombEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 冰冻炸弹控制终端 C2S 操作包（支持实体模式与 4 位密码起爆/解除）。
 */
public class CryoBombActionPacket {

    public static final int ACTION_ADJUST_TIME = 0;      // value = 增减秒数
    public static final int ACTION_SET_TIME = 1;         // value = 设定秒数
    public static final int ACTION_ARM = 2;              // 无密码启动（兼容旧方块）
    public static final int ACTION_DISARM = 3;           // 无密码解除（兼容旧方块）
    public static final int ACTION_DETONATE_NOW = 4;     // 立即引爆
    public static final int ACTION_TOGGLE_REDSTONE = 5;  // 切换红石触发
    public static final int ACTION_ARM_WITH_PIN = 6;     // value = 秒数, pin = 4 位密码 (0..9999)
    public static final int ACTION_DISARM_WITH_PIN = 7;  // pin = 4 位密码 (0..9999)

    private final int entityId;
    private final BlockPos pos;
    private final int action;
    private final int value;
    private final int pin;

    public CryoBombActionPacket(int entityId, int action, int value, int pin) {
        this.entityId = entityId;
        this.pos = BlockPos.ZERO;
        this.action = action;
        this.value = value;
        this.pin = pin;
    }

    public CryoBombActionPacket(BlockPos pos, int action, int value) {
        this.entityId = -1;
        this.pos = pos;
        this.action = action;
        this.value = value;
        this.pin = -1;
    }

    public CryoBombActionPacket(FriendlyByteBuf buf) {
        this.entityId = buf.readVarInt();
        this.pos = buf.readBlockPos();
        this.action = buf.readVarInt();
        this.value = buf.readVarInt();
        this.pin = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeBlockPos(this.pos);
        buf.writeVarInt(this.action);
        buf.writeVarInt(this.value);
        buf.writeVarInt(this.pin);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            ServerLevel level = player.serverLevel();

            if (entityId >= 0) {
                Entity e = level.getEntity(entityId);
                if (!(e instanceof CryoBombEntity bomb) || !bomb.isAlive()) return;
                if (player.distanceToSqr(bomb) > 64.0D) return;

                switch (action) {
                    case ACTION_SET_TIME -> bomb.setCountdownSeconds(value);
                    case ACTION_ARM_WITH_PIN -> bomb.armWithPin(value, pin, player);
                    case ACTION_DISARM_WITH_PIN -> bomb.tryDisarmWithPin(pin, player);
                    case ACTION_DETONATE_NOW -> bomb.detonateNow();
                    case ACTION_TOGGLE_REDSTONE -> bomb.toggleRedstoneEnabled();
                    default -> {
                    }
                }
                return;
            }

            // 向下兼容旧版方块实体
            if (!level.isLoaded(pos)) return;
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0D) {
                return;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof CryoBombBlockEntity bomb)) return;

            switch (action) {
                case ACTION_ADJUST_TIME -> bomb.adjustCountdownSeconds(value);
                case ACTION_SET_TIME -> bomb.setCountdownSeconds(value);
                case ACTION_ARM, ACTION_ARM_WITH_PIN -> bomb.arm(player);
                case ACTION_DISARM, ACTION_DISARM_WITH_PIN -> bomb.disarm();
                case ACTION_DETONATE_NOW -> bomb.detonateNow();
                case ACTION_TOGGLE_REDSTONE -> bomb.toggleRedstoneEnabled();
                default -> {
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
