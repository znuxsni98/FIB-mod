package com.fib.fib.interaction.network;

import com.fib.fib.interaction.client.BlockInteractionClientHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * S2C：向交互玩家及周围可见队友广播交互开始/结束，驱动本地准星进度环、粒子以及 playerAnimator 动作。
 */
public class BlockInteractionStateS2CPacket {

    private final int playerEntityId;
    private final boolean active;
    @Nullable
    private final BlockPos pos;
    @Nullable
    private final ResourceLocation ruleId;
    private final int durationTicks;
    @Nullable
    private final ResourceLocation animationId;

    public BlockInteractionStateS2CPacket(
            int playerEntityId,
            boolean active,
            @Nullable BlockPos pos,
            @Nullable ResourceLocation ruleId,
            int durationTicks,
            @Nullable ResourceLocation animationId
    ) {
        this.playerEntityId = playerEntityId;
        this.active = active;
        this.pos = pos;
        this.ruleId = ruleId;
        this.durationTicks = durationTicks;
        this.animationId = animationId;
    }

    public static BlockInteractionStateS2CPacket start(int playerEntityId, BlockPos pos,
                                                       ResourceLocation ruleId, int durationTicks,
                                                       @Nullable ResourceLocation animationId) {
        return new BlockInteractionStateS2CPacket(playerEntityId, true, pos, ruleId, durationTicks, animationId);
    }

    public static BlockInteractionStateS2CPacket stop(int playerEntityId) {
        return new BlockInteractionStateS2CPacket(playerEntityId, false, null, null, 0, null);
    }

    public static void encode(BlockInteractionStateS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.playerEntityId);
        buf.writeBoolean(msg.active);
        if (msg.active) {
            buf.writeBlockPos(msg.pos != null ? msg.pos : BlockPos.ZERO);
            buf.writeBoolean(msg.ruleId != null);
            if (msg.ruleId != null) buf.writeResourceLocation(msg.ruleId);
            buf.writeVarInt(msg.durationTicks);
            buf.writeBoolean(msg.animationId != null);
            if (msg.animationId != null) buf.writeResourceLocation(msg.animationId);
        }
    }

    public static BlockInteractionStateS2CPacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        boolean active = buf.readBoolean();
        if (!active) {
            return stop(entityId);
        }
        BlockPos pos = buf.readBlockPos();
        ResourceLocation ruleId = buf.readBoolean() ? buf.readResourceLocation() : null;
        int durationTicks = buf.readVarInt();
        ResourceLocation animationId = buf.readBoolean() ? buf.readResourceLocation() : null;
        return new BlockInteractionStateS2CPacket(entityId, true, pos, ruleId, durationTicks, animationId);
    }

    public static void handle(BlockInteractionStateS2CPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                BlockInteractionClientHandler.handleStatePacket(
                        msg.playerEntityId, msg.active, msg.pos, msg.ruleId, msg.durationTicks, msg.animationId
                )
        ));
        ctx.setPacketHandled(true);
    }
}
