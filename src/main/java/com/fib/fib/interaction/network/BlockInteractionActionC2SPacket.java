package com.fib.fib.interaction.network;

import com.fib.fib.interaction.BlockInteractionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * C2S：客户端请求开始按住交互或主动中断当前交互。
 */
public class BlockInteractionActionC2SPacket {

    public enum Action {
        START,
        CANCEL
    }

    private final Action action;
    @Nullable
    private final BlockPos pos;
    @Nullable
    private final ResourceLocation ruleId;

    public BlockInteractionActionC2SPacket(Action action, @Nullable BlockPos pos, @Nullable ResourceLocation ruleId) {
        this.action = action;
        this.pos = pos;
        this.ruleId = ruleId;
    }

    public static void encode(BlockInteractionActionC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.action);
        buf.writeBoolean(msg.pos != null);
        if (msg.pos != null) buf.writeBlockPos(msg.pos);
        buf.writeBoolean(msg.ruleId != null);
        if (msg.ruleId != null) buf.writeResourceLocation(msg.ruleId);
    }

    public static BlockInteractionActionC2SPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        BlockPos pos = buf.readBoolean() ? buf.readBlockPos() : null;
        ResourceLocation ruleId = buf.readBoolean() ? buf.readResourceLocation() : null;
        return new BlockInteractionActionC2SPacket(action, pos, ruleId);
    }

    public static void handle(BlockInteractionActionC2SPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) return;
            if (msg.action == Action.START && msg.pos != null) {
                BlockInteractionManager.handleStartRequest(player, msg.pos, msg.ruleId);
            } else {
                BlockInteractionManager.cancelInteraction(player, false);
            }
        });
        ctx.setPacketHandled(true);
    }
}
