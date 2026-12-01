package com.fib.fib.miscellaneous.world;

import com.fib.fib.Config;
import com.fib.fib.FIBMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;

/**
 * 开局初始结构（{@code fibstructure:beginning_room}）原生放置器。
 *
 * <p>在 {@link ServerStartedEvent}（服务端就绪、首位玩家进入前）直接通过
 * {@link StructureTemplate#placeInWorld} 静默落盘，替代原 KubeJS 脚本的
 * {@code /forceload + 120 tick 延迟 + /place template} 方案：</p>
 * <ul>
 *   <li>使用 {@link Block#UPDATE_CLIENTS} 与 {@code setKnownShape(true)} 避免 1.5 万余个方块的邻接级联更新；</li>
 *   <li>设置 {@code setIgnoreEntities(false)} 确保模板内的强力胶与载具实体完整生成；</li>
 *   <li>通过 {@link BeginningRoomSavedData} 记录 {@code beginning_room_placed}，确保全存档仅生成一次；</li>
 *   <li>将主世界默认出生点对齐至房间内部安全落点。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BeginningRoomPlacer {

    private static final ResourceLocation STRUCTURE_ID =
            new ResourceLocation("fibstructure", "beginning_room");

    /** 相对主世界 sharedSpawnPos 的放置偏移（结构尺寸 42×25×44）。 */
    private static final int OFFSET_X = -26;
    private static final int OFFSET_Y = -3;
    private static final int OFFSET_Z = -40;

    private BeginningRoomPlacer() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!Config.ENABLE_BEGINNING_ROOM.get()) {
            return;
        }
        ServerLevel overworld = event.getServer().overworld();
        if (overworld.getChunkSource().getGenerator() instanceof FlatLevelSource
                && !Config.ENABLE_BEGINNING_ROOM_IN_FLAT.get()) {
            return;
        }
        BeginningRoomSavedData data = BeginningRoomSavedData.get(overworld);
        if (data.isPlaced()) {
            return;
        }

        Optional<StructureTemplate> templateOpt = overworld.getStructureManager().get(STRUCTURE_ID);
        if (templateOpt.isEmpty()) {
            FIBMod.LOGGER.warn("[FIBMod] 未找到开局结构模板 {}，跳过初始房间放置", STRUCTURE_ID);
            return;
        }

        StructureTemplate template = templateOpt.get();
        Vec3i size = template.getSize();
        BlockPos spawnPos = overworld.getSharedSpawnPos();

        int px = spawnPos.getX() + OFFSET_X;
        int pz = spawnPos.getZ() + OFFSET_Z;
        int minY = overworld.getMinBuildHeight() + 1;
        int maxY = Math.max(minY, overworld.getMaxBuildHeight() - Math.max(1, size.getY()) - 1);
        int py = Mth.clamp(spawnPos.getY() + OFFSET_Y, minY, maxY);
        BlockPos placePos = new BlockPos(px, py, pz);

        // 仅同步预加载模板覆盖的区块，无需 /forceload 指令
        int minChunkX = px >> 4;
        int minChunkZ = pz >> 4;
        int maxChunkX = (px + Math.max(0, size.getX() - 1)) >> 4;
        int maxChunkZ = (pz + Math.max(0, size.getZ() - 1)) >> 4;
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                overworld.getChunk(cx, cz);
            }
        }

        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setIgnoreEntities(false)
                .setKnownShape(true);

        boolean placed = template.placeInWorld(
                overworld, placePos, placePos, settings, overworld.getRandom(), Block.UPDATE_CLIENTS);

        if (placed) {
            // 将默认出生点精确对齐到房间内部安全落点（相对放置原点 +26, +3, +40）
            BlockPos safeSpawn = new BlockPos(
                    placePos.getX() - OFFSET_X,
                    placePos.getY() - OFFSET_Y,
                    placePos.getZ() - OFFSET_Z);
            overworld.setDefaultSpawnPos(safeSpawn, overworld.getSharedSpawnAngle());
            data.markPlaced();
            FIBMod.LOGGER.info("[FIBMod] 已在玩家进服前放置开局结构 {} @ {}，出生点对齐至 {}",
                    STRUCTURE_ID, placePos, safeSpawn);
        } else {
            FIBMod.LOGGER.warn("[FIBMod] 开局结构 {} 放置返回 false @ {}", STRUCTURE_ID, placePos);
        }
    }
}
