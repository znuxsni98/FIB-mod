package com.fib.fib.genetics.network;

import com.fib.fib.genetics.capability.GeneDataProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * 客户端基因数据同步落盘器（由 {@link SyncGeneDataPacket} 通过 DistExecutor 隔离调用）。
 */
public final class ClientGeneSyncHandler {

    private ClientGeneSyncHandler() {}

    public static void handle(int entityId, CompoundTag dataTag) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = mc.level.getEntity(entityId);
        if (entity instanceof LivingEntity living) {
            GeneDataProvider.get(living).ifPresent(data -> data.deserializeNBT(dataTag));
        }
    }
}
