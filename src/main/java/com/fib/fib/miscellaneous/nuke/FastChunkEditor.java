package com.fib.fib.miscellaneous.nuke;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;

import java.util.List;

/**
 * 面向单区块的 {@link LevelChunkSection} 直写批量编辑器。
 *
 * <p>相比逐格调用 {@code level.setBlock(pos, state, 2)}：</p>
 * <ul>
 *   <li>直接写入区块段调色板，省去逐格查表、邻居更新与碎包累积；</li>
 *   <li>原方块带 {@code BlockEntity} 时安全移除，避免残留或掉落物爆炸；</li>
 *   <li>同区块内所有改写结束后，统一更新光照段状态并向追踪玩家发送单次整块同步包。</li>
 * </ul>
 */
final class FastChunkEditor {

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final ServerLevel level;
    private final LevelChunk chunk;
    private final LevelChunkSection[] sections;
    private final boolean[] dirtySections;
    private final Heightmap hmMotionBlocking;
    private final Heightmap hmMotionBlockingNoLeaves;
    private final Heightmap hmOceanFloor;
    private final Heightmap hmWorldSurface;
    private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

    private boolean modified = false;
    private int changedBlocks = 0;

    FastChunkEditor(ServerLevel level, LevelChunk chunk) {
        this.level = level;
        this.chunk = chunk;
        this.sections = chunk.getSections();
        this.dirtySections = new boolean[sections.length];
        this.hmMotionBlocking = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING);
        this.hmMotionBlockingNoLeaves = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES);
        this.hmOceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR);
        this.hmWorldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE);
    }

    /**
     * 直接修改当前区块内指定坐标的方块。
     *
     * @return 是否实际发生变更
     */
    boolean setBlock(int worldX, int worldY, int worldZ, BlockState newState) {
        int secIdx = chunk.getSectionIndex(worldY);
        if (secIdx < 0 || secIdx >= sections.length) {
            return false;
        }
        LevelChunkSection section = sections[secIdx];
        if (section == null) {
            return false;
        }
        int lx = worldX & 15;
        int ly = worldY & 15;
        int lz = worldZ & 15;
        BlockState oldState = section.getBlockState(lx, ly, lz);
        if (oldState == newState) {
            return false;
        }
        if (oldState.hasBlockEntity()) {
            scratchPos.set(worldX, worldY, worldZ);
            chunk.removeBlockEntity(scratchPos);
        }
        section.setBlockState(lx, ly, lz, newState, false);
        hmMotionBlocking.update(lx, worldY, lz, newState);
        hmMotionBlockingNoLeaves.update(lx, worldY, lz, newState);
        hmOceanFloor.update(lx, worldY, lz, newState);
        hmWorldSurface.update(lx, worldY, lz, newState);

        dirtySections[secIdx] = true;
        modified = true;
        changedBlocks++;
        return true;
    }

    /**
     * 整段快速清空为空气（用于完全落在火球内部且不含不可破坏/黑曜石方块的 16×16×16 区块段）。
     */
    void clearSectionToAir(int secIdx) {
        if (secIdx < 0 || secIdx >= sections.length) {
            return;
        }
        LevelChunkSection section = sections[secIdx];
        if (section == null || section.hasOnlyAir()) {
            return;
        }
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int baseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;

        for (int ly = 0; ly < 16; ly++) {
            int wy = baseY + ly;
            for (int lz = 0; lz < 16; lz++) {
                int wz = baseZ + lz;
                for (int lx = 0; lx < 16; lx++) {
                    BlockState oldState = section.getBlockState(lx, ly, lz);
                    if (oldState.isAir()) {
                        continue;
                    }
                    if (oldState.hasBlockEntity()) {
                        scratchPos.set(baseX + lx, wy, wz);
                        chunk.removeBlockEntity(scratchPos);
                    }
                    section.setBlockState(lx, ly, lz, AIR, false);
                    hmMotionBlocking.update(lx, wy, lz, AIR);
                    hmMotionBlockingNoLeaves.update(lx, wy, lz, AIR);
                    hmOceanFloor.update(lx, wy, lz, AIR);
                    hmWorldSurface.update(lx, wy, lz, AIR);
                    changedBlocks++;
                }
            }
        }
        dirtySections[secIdx] = true;
        modified = true;
    }

    int getChangedBlocks() {
        return changedBlocks;
    }

    /**
     * 区块内全部改写结束后一次性刷盘标记、更新光照段状态并向追踪玩家发整块同步包。
     */
    void flush() {
        if (!modified) {
            return;
        }
        chunk.setUnsaved(true);

        LevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;
        for (int secIdx = 0; secIdx < dirtySections.length; secIdx++) {
            if (!dirtySections[secIdx]) {
                continue;
            }
            LevelChunkSection section = sections[secIdx];
            int secY = chunk.getSectionYFromSectionIndex(secIdx);
            lightEngine.updateSectionStatus(SectionPos.of(chunkX, secY, chunkZ),
                    section == null || section.hasOnlyAir());
        }

        // 向追踪该区块的客户端发送单次整块数据包（合并数千次碎包）
        List<ServerPlayer> players = level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false);
        if (!players.isEmpty()) {
            ClientboundLevelChunkWithLightPacket packet =
                    new ClientboundLevelChunkWithLightPacket(chunk, lightEngine, null, null);
            for (ServerPlayer player : players) {
                player.connection.send(packet);
            }
        }
    }
}
