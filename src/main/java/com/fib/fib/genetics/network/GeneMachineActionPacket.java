package com.fib.fib.genetics.network;

import com.fib.fib.gui.container.menu.genetics.GeneSequencerMenu;
import com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu;
import com.fib.fib.init.blockentity.genetics.GeneSequencerBlockEntity;
import com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：基因实验台机器按钮操作包（基因剪辑台剔除/拆解、基因测序仪蓝图刻录等）。
 */
public class GeneMachineActionPacket {

    public static final int ACTION_SPLICER_PURGE = 0;
    public static final int ACTION_SPLICER_DISSECT = 1;
    public static final int ACTION_SEQUENCER_COPY = 2;

    private final BlockPos pos;
    private final int action;

    public GeneMachineActionPacket(BlockPos pos, int action) {
        this.pos = pos;
        this.action = action;
    }

    public GeneMachineActionPacket(FriendlyByteBuf buf) {
        this.pos = buf.readBlockPos();
        this.action = buf.readVarInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(action);
    }

    public void handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) {
                return;
            }
            if (!player.level().isLoaded(pos)
                    || player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
                return;
            }
            BlockEntity be = player.level().getBlockEntity(pos);
            if (be instanceof GeneSplicerBlockEntity splicer) {
                if (!(player.containerMenu instanceof GeneSplicerMenu menu)
                        || menu.blockEntity == null
                        || !pos.equals(menu.blockEntity.getBlockPos())) {
                    return;
                }
                if (action == ACTION_SPLICER_PURGE) {
                    splicer.setMode(GeneSplicerBlockEntity.MODE_PURGE);
                } else if (action == ACTION_SPLICER_DISSECT) {
                    splicer.setMode(GeneSplicerBlockEntity.MODE_DISSECT);
                }
            } else if (be instanceof GeneSequencerBlockEntity sequencer && action == ACTION_SEQUENCER_COPY) {
                if (!(player.containerMenu instanceof GeneSequencerMenu menu)
                        || menu.blockEntity == null
                        || !pos.equals(menu.blockEntity.getBlockPos())) {
                    return;
                }
                sequencer.triggerBlueprintCopy();
            }
        });
        ctx.setPacketHandled(true);
    }
}
