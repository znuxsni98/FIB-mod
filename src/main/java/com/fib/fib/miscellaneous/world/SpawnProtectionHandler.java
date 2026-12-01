package com.fib.fib.miscellaneous.world;

import com.fib.fib.Config;
import com.fib.fib.FIBMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 主世界出生点安全区原生感染生物防刷。
 *
 * <p>拦截主世界距离出生点 {@link Config#SPAWN_SAFE_MOB_RADIUS_BLOCKS} 格以内的
 * {@code spore:*} 自然刷怪（{@link MobSpawnType#NATURAL} 与
 * {@link MobSpawnType#CHUNK_GENERATION}），避免地下洞穴刷出感染体死亡后生成菌丘扩散；
 * 不影响玩家指令召唤、刷怪蛋或人工刷怪笼。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SpawnProtectionHandler {

    private SpawnProtectionHandler() {
    }

    @SubscribeEvent
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (!Config.SPAWN_BLOCK_SPORE_MOB_SPAWN.get()) {
            return;
        }
        int radius = Config.SPAWN_SAFE_MOB_RADIUS_BLOCKS.get();
        if (radius <= 0) {
            return;
        }

        MobSpawnType spawnType = event.getSpawnType();
        if (spawnType != MobSpawnType.NATURAL && spawnType != MobSpawnType.CHUNK_GENERATION) {
            return;
        }

        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }

        ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(event.getEntity().getType());
        if (entityId == null || !"spore".equals(entityId.getNamespace())) {
            return;
        }

        BlockPos spawnPos = level.getSharedSpawnPos();
        double dx = event.getX() - (spawnPos.getX() + 0.5D);
        double dz = event.getZ() - (spawnPos.getZ() + 0.5D);
        if (dx * dx + dz * dz <= (double) radius * radius) {
            event.setSpawnCancelled(true);
        }
    }
}
