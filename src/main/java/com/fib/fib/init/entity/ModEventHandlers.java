package com.fib.fib.init.entity;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.boss.HajjiAuthorEntity;
import com.fib.fib.init.entity.custom.CryoCleanerEntity;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ModEventHandlers {
    @SubscribeEvent
    public static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(ModEntities.HAJJI_AUTHOR.get(), HajjiAuthorEntity.createAttributes().build());
        event.put(ModEntities.CRYO_CLEANER.get(), CryoCleanerEntity.createAttributes().build());
        event.put(ModEntities.FUNGAL_CULTIST.get(), FungalCultistEntity.createAttributes().build());
    }

    @SubscribeEvent
    public static void onSpawnPlacementRegister(SpawnPlacementRegisterEvent event) {
        event.register(
                ModEntities.CRYO_CLEANER.get(),
                SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                CryoCleanerEntity::checkCleanerSpawnRules,
                SpawnPlacementRegisterEvent.Operation.REPLACE
        );
        event.register(
                ModEntities.FUNGAL_CULTIST.get(),
                SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                FungalCultistEntity::checkCultistSpawnRules,
                SpawnPlacementRegisterEvent.Operation.REPLACE
        );
    }
}
