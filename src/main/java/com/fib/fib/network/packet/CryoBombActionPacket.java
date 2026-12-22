package com.fib.fib.network.packet;

import com.fib.fib.init.blockentity.CryoBombBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 冰冻炸弹控制终端 C2S 操作包。
 */
public class CryoBombActionPacket {

    public static final int ACTION_ADJUST_TIME = 0;      // value = 增减秒数（可正可负）
    public static final int ACTION_SET_TIME = 1;         // value = 直接设定秒数
    public static final int ACTION_ARM = 2;              // 启动倒计时引信
    public static final int ACTION_DISARM = 3;           // 中止倒计时
    public static final int ACTION_DETONATE_NOW = 4;     // 紧急立即引爆
    public static final int ACTION_TOGGLE_REDSTONE = 5;  // 切换红石触发开关

    private final BlockPos pos;
    private final int action;
    private final int value;

    public CryoBombActionPacket(BlockPos pos, int action, int value) {
        this.pos = pos;
        this.action = action;
        this.value = value;
    }

    public CryoBombActionPacket(FriendlyByteBuf buf) {
        this.pos = buf.readBlockPos();
        this.action = buf.readVarInt();
        this.value = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeBlockPos(this.pos);
        buf.writeVarInt(this.action);
        buf.writeVarInt(this.value);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            ServerLevel level = player.serverLevel();
            if (!level.isLoaded(pos)) return;
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0D) {
                return;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof CryoBombBlockEntity bomb)) return;

            switch (action) {
                case ACTION_ADJUST_TIME -> bomb.adjustCountdownSeconds(value);
                case ACTION_SET_TIME -> bomb.setCountdownSeconds(value);
                case ACTION_ARM -> bomb.arm(player);
                case ACTION_DISARM -> bomb.disarm();
                case ACTION_DETONATE_NOW -> bomb.detonateNow();
                case ACTION_TOGGLE_REDSTONE -> bomb.toggleRedstoneEnabled();
                default -> {
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
