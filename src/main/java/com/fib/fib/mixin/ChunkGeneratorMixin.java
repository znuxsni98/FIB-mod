package com.fib.fib.mixin;

import com.fib.fib.Config;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;

/**
 * 主世界出生点安全区结构生成拦截。
 *
 * <p>在 {@link ChunkGenerator#tryGenerateStructure} 入口处检查：
 * 仅对 {@link Level#OVERWORLD}、距离区块 {@code (0, 0)} 切比雪夫半径小于
 * {@link Config#SPAWN_SAFE_RADIUS_CHUNKS} 的目标命名空间结构（默认 {@code spore}、
 * {@code biomancy}、{@code dungeons_arise}）直接返回 {@code false}，
 * 跳过结构放置与拼图计算，避免出生点地下/地表出现感染矿井或巢穴。</p>
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {

    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void fib$blockUnsafeSpawnStructures(
            StructureSet.StructureSelectionEntry entry,
            StructureManager structureManager,
            RegistryAccess registryAccess,
            RandomState randomState,
            StructureTemplateManager templateManager,
            long seed,
            ChunkAccess chunk,
            ChunkPos chunkPos,
            SectionPos sectionPos,
            CallbackInfoReturnable<Boolean> cir) {
        int radiusChunks = Config.SPAWN_SAFE_RADIUS_CHUNKS.get();
        if (radiusChunks <= 0) {
            return;
        }
        if (Math.max(Math.abs(chunkPos.x), Math.abs(chunkPos.z)) >= radiusChunks) {
            return;
        }
        if (!fib$isOverworld(structureManager)) {
            return;
        }

        Optional<ResourceKey<Structure>> keyOpt = entry.structure().unwrapKey();
        if (keyOpt.isEmpty()) {
            return;
        }
        String namespace = keyOpt.get().location().getNamespace();
        List<? extends String> blocked = Config.SPAWN_BLOCKED_STRUCTURE_NAMESPACES.get();
        if (blocked.contains(namespace)) {
            cir.setReturnValue(false);
        }
    }

    private static boolean fib$isOverworld(StructureManager structureManager) {
        LevelAccessor level = ((StructureManagerAccessor) structureManager).fib$getLevel();
        if (level instanceof ServerLevel serverLevel) {
            return serverLevel.dimension() == Level.OVERWORLD;
        }
        if (level instanceof WorldGenRegion region) {
            return region.getLevel().dimension() == Level.OVERWORLD;
        }
        return false;
    }
}
