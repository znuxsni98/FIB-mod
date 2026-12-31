package com.fib.fib.init.item;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.potion.ModPotions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class ModCreativeModeTabs {
    public static final DeferredRegister<CreativeModeTab>CREATIVE_MODE_TABS =
           DeferredRegister.create(Registries.CREATIVE_MODE_TAB, FIBMod.MOD_ID);

    public static final RegistryObject<CreativeModeTab> FIBMod_TAB =
            CREATIVE_MODE_TABS.register("fib_tab",() -> CreativeModeTab.builder()
                    .icon(() -> new ItemStack(ModItems.FIB_LOGO_MOD.get()))
                    .title(Component.translatable("itemGroup.fib_tab"))
                    .displayItems((pParameters, pOutput) -> {

                        pOutput.accept(ModItems.CANNED_MUSHROOMS.get());
                        pOutput.accept(ModItems.SPRING_AND_AUTUMN_INTESTINES.get());
                        pOutput.accept(ModItems.WILD_DOG_MILK.get());
                        pOutput.accept(ModItems.MOJIBAKE_SKEWER.get());
                        pOutput.accept(ModItems.UNSTABLE_GINGER.get());
                        pOutput.accept(ModItems.EXPLOSIVE_BANDAGE.get());
                        pOutput.accept(ModItems.SNAP_HONEYCOMB.get());
                        pOutput.accept(ModItems.SOLAR_PANEL_CONTROLLER.get());
                        pOutput.accept(ModItems.ICE_BALL.get());
                        pOutput.accept(ModItems.COAL_BALL.get());
                        pOutput.accept(ModItems.CRYO_GRENADE.get());
                        pOutput.accept(ModItems.PSYCHIC_DOMINATOR.get());
                        pOutput.accept(ModItems.ANTI_TANK_MINE.get());
                        pOutput.accept(ModItems.LANDMINE.get());
                        pOutput.accept(ModItems.BOUNCING_MINE.get());
                        pOutput.accept(ModItems.CRYO_MINE.get());
                        pOutput.accept(ModItems.TRIPWIRE.get());
                        pOutput.accept(ModItems.CRYO_CLEANER_SPAWN_EGG.get());
                        pOutput.accept(ModItems.FUNGAL_CULTIST_SPAWN_EGG.get());
                        pOutput.accept(ModItems.GRAPPLING_HOOK_GUN.get());
                        pOutput.accept(ModItems.BASIC_HOOK.get());
                        pOutput.accept(ModItems.DUAL_HOOK.get());
                        pOutput.accept(ModItems.WOOL_DUAL_HOOK.get());
                        pOutput.accept(ModItems.PRISMARINE_HOOK.get());
                        pOutput.accept(ModItems.WOOL_HOOK.get());
                        pOutput.accept(ModItems.NETHERITE_HOOK.get());
                        pOutput.accept(ModItems.PRESSURIZED_MODULE.get());
                        pOutput.accept(ModItems.SMART_UPGRADE_MODULE.get());
                        pOutput.accept(ModItems.DUAL_HOOK_MODULE.get());
                        pOutput.accept(ModItems.ITEM_PROTECTION_MODULE.get());
                        pOutput.accept(ModItems.MINING_MODULE.get());
                        pOutput.accept(ModItems.GRAPPLE_MODULE.get());
                        pOutput.accept(ModItems.NUKE_CALLER.get());
                        pOutput.accept(ModItems.CRYO_SPRAYER.get());
                        {
                            ItemStack fullSprayer = new ItemStack(ModItems.CRYO_SPRAYER.get());
                            com.fib.fib.init.item.custom.CryoSprayerItem.setCryoFuel(
                                    fullSprayer, com.fib.fib.init.item.custom.CryoSprayerItem.MAX_CRYO_FUEL);
                            pOutput.accept(fullSprayer);
                        }
                        pOutput.accept(ModItems.THERMAL_SUIT.get());
                        {
                            ItemStack chargedSuit = new ItemStack(ModItems.THERMAL_SUIT.get());
                            com.fib.fib.init.item.custom.curio.ThermalSuitItem.setEnergy(
                                    chargedSuit, com.fib.fib.init.item.custom.curio.ThermalSuitItem.MAX_ENERGY);
                            pOutput.accept(chargedSuit);
                        }
                        pOutput.accept(ModItems.BLASPHEMOUS_EYE.get());
                        pOutput.accept(ModItems.FLESH_SERUM_BELT.get());
                        pOutput.accept(ModItems.FUNGAL_SYNAPSE_CORE.get());
                        pOutput.accept(ModItems.MYCELIAL_SHOULDER_TENDRIL.get());
                        pOutput.accept(ModItems.SPORE_BURST_GLAND.get());
                        pOutput.accept(ModItems.CHITIN_SCYTHE_CLAW.get());

                        pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems.MODULAR_TURRET.get());
                        pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems.HELLFIRE_TURRET.get());
                        pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems.HELLFIRE_ROCKET.get());
                        pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems.FLARE_ROCKET.get());
                        pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems.CRYO_ROCKET.get());
                        for (com.fib.fib.miscellaneous.turret.TurretWeaponId wid
                                : com.fib.fib.miscellaneous.turret.TurretWeaponId.values()) {
                            pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems
                                    .weaponItem(wid).get());
                        }
                        for (com.fib.fib.miscellaneous.turret.TurretModule mod
                                : com.fib.fib.miscellaneous.turret.TurretModule.values()) {
                            pOutput.accept(com.fib.fib.miscellaneous.turret.TurretItems
                                    .moduleItem(mod).get());
                        }
                        pOutput.accept(ModBlocks.ICE_MAKER.get());
                        pOutput.accept(ModBlocks.RADIO_STATION.get());
                        pOutput.accept(ModBlocks.TURRET_POWER_SUPPLY.get());
                        pOutput.accept(ModBlocks.BOWL_BLOCK.get());
                        pOutput.accept(ModBlocks.ENGINEER_WORKBENCH.get());
                        pOutput.accept(ModBlocks.SCIENTISTS_EXPERIMENTAL_PLATFORM.get());
                        pOutput.accept(ModBlocks.CRATE.get());
                        pOutput.accept(ModBlocks.OIL_DRUM.get());
                        pOutput.accept(ModBlocks.TRASH_CAN.get());
                        pOutput.accept(ModBlocks.CORPSE_1.get());
                        pOutput.accept(ModBlocks.CORPSE_2.get());
                        pOutput.accept(ModBlocks.CORPSE_3.get());
                        pOutput.accept(ModBlocks.CORPSE_4.get());
                        pOutput.accept(ModBlocks.CORPSE_5.get());
                        pOutput.accept(ModBlocks.CORPSE_6.get());
                        pOutput.accept(ModBlocks.VAULT_WALL.get());
                        pOutput.accept(ModBlocks.VAULT_GATE.get());
                        pOutput.accept(ModBlocks.CHAIN_LINK_FENCE.get());
                        pOutput.accept(ModBlocks.RU_MENG_DOLL.get());
                        pOutput.accept(ModBlocks.ROTATING_WARNING_LIGHT.get());
                        pOutput.accept(ModBlocks.SOLAR_PANEL.get());
                        pOutput.accept(ModBlocks.RTG.get());
                        pOutput.accept(ModBlocks.BIO_REACTOR.get());
                        pOutput.accept(ModItems.EMPTY_SAMPLE_CONTAINER.get());
                        pOutput.accept(ModItems.GENE_SAMPLE.get());
                        pOutput.accept(ModItems.GENE_FRAGMENT.get());
                        pOutput.accept(ModItems.GENE_SYRINGE.get());
                        pOutput.accept(ModItems.MUTAGEN_SLUDGE.get());
                        pOutput.accept(ModItems.GENE_BLUEPRINT.get());
                        pOutput.accept(ModBlocks.GENE_CENTRIFUGE.get());
                        pOutput.accept(ModBlocks.GENE_SEQUENCER.get());
                        pOutput.accept(ModBlocks.GENE_SPLICER.get());
                        pOutput.accept(ModItems.ANTI_PLASMID.get());
                        pOutput.accept(ModItems.MUTAGEN_POTION.get());
                        pOutput.accept(ModItems.ORK_GENE_SLURRY.get());
                        pOutput.accept(ModItems.ORK_WAAAGH_MUTAGEN.get());
                        pOutput.accept(ModItems.STABILIZER_ELIXIR.get());
                        pOutput.accept(ModBlocks.THERMAL_INCUBATOR.get());
                        pOutput.accept(ModBlocks.GENE_SYNTHESIZER.get());
                        pOutput.accept(ModBlocks.BIO_CLONING_VAT.get());
                        pOutput.accept(ModItems.CRYO_BOMB.get());

                        pOutput.accept(PotionUtils.setPotion(new ItemStack(Items.POTION), ModPotions.FREEZING.get()));
                        pOutput.accept(PotionUtils.setPotion(new ItemStack(Items.POTION), ModPotions.LONG_FREEZING.get()));
                        pOutput.accept(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), ModPotions.FREEZING.get()));
                        pOutput.accept(PotionUtils.setPotion(new ItemStack(Items.LINGERING_POTION), ModPotions.FREEZING.get()));

                        pOutput.accept(ModBlocks.CARBONIZED_LOG.get());
                        pOutput.accept(ModBlocks.CARBONIZED_PLANKS.get());
                        pOutput.accept(ModBlocks.CARBONIZED_STAIRS.get());
                        pOutput.accept(ModBlocks.CARBONIZED_SLAB.get());
                        pOutput.accept(ModBlocks.CHARRED_WOOD_PILE.get());
                        pOutput.accept(ModBlocks.LARGE_CHARRED_WOOD_PILE.get());
                        pOutput.accept(ModBlocks.CONTAMINATED_SOIL.get());
                        pOutput.accept(ModBlocks.RADIOACTIVE_DUST.get());

                        pOutput.accept(ModBlocks.TRAFFIC_CONE.get());
                        pOutput.accept(ModBlocks.CONCRETE_BARRIER.get());
                        pOutput.accept(ModBlocks.STREET_HYDRANT.get());
                        pOutput.accept(ModBlocks.RUSTED_DUMPSTER.get());
                        pOutput.accept(ModBlocks.BROKEN_STREET_LAMP_POST.get());
                        pOutput.accept(ModBlocks.MANHOLE_COVER.get());
                        pOutput.accept(ModBlocks.WEATHERED_CONCRETE_PANEL.get());
                        pOutput.accept(ModBlocks.CRACKED_TILE_FLOOR.get());
                        pOutput.accept(ModBlocks.SHUTTERED_WINDOW.get());
                        pOutput.accept(ModBlocks.OFFICE_CUBICLE_WALL.get());
                        pOutput.accept(ModBlocks.HOSPITAL_CURTAIN.get());
                        pOutput.accept(ModBlocks.METAL_LOCKER.get());
                        pOutput.accept(ModBlocks.POLAR_VENT_RADIATOR.get());
                        pOutput.accept(ModBlocks.INSULATED_BULKHEAD_DOOR.get());
                        pOutput.accept(ModBlocks.NEON_SIGN_BOARD.get());
                        pOutput.accept(ModBlocks.RUINED_OBSIDIAN_PILLAR.get());
                        pOutput.accept(ModBlocks.ANCIENT_BRONZE_BRAZIER.get());
                        pOutput.accept(ModBlocks.CHARRED_RELIC_ALTAR.get());
                        pOutput.accept(ModBlocks.RIBBED_CONCRETE_WALL.get());
                        pOutput.accept(ModBlocks.HAZARD_STRIPE_CONCRETE.get());
                        pOutput.accept(ModBlocks.REINFORCED_STEEL_PLATING.get());
                        pOutput.accept(ModBlocks.CORRUGATED_METAL_SHEET.get());
                        pOutput.accept(ModBlocks.HEAVY_REINFORCED_GLASS.get());
                        pOutput.accept(ModBlocks.BLAST_AIRLOCK_DOOR.get());
                        pOutput.accept(ModBlocks.INDUSTRIAL_CATWALK_GRATE.get());
                        pOutput.accept(ModBlocks.CATWALK_RAILING.get());
                        pOutput.accept(ModBlocks.STEEL_INDUSTRIAL_LADDER.get());
                        pOutput.accept(ModBlocks.CLEANROOM_WALL_PANEL.get());
                        pOutput.accept(ModBlocks.CLEANROOM_FLOOR_TILE.get());
                        pOutput.accept(ModBlocks.EMERGENCY_BULKHEAD_LAMP.get());
                        pOutput.accept(ModBlocks.INDUSTRIAL_VENT_DUCT.get());
                        pOutput.accept(ModBlocks.SANDBAG_BARRICADE.get());
                        pOutput.accept(ModBlocks.STEEL_FIRING_EMBRASURE.get());
                        pOutput.accept(ModBlocks.DECONTAMINATION_SHOWER.get());
                        pOutput.accept(ModBlocks.CORPSE_7.get());
                        pOutput.accept(ModBlocks.CORPSE_8.get());
                        pOutput.accept(ModBlocks.CORPSE_9.get());
                        pOutput.accept(ModBlocks.CORPSE_10.get());
                        pOutput.accept(ModBlocks.CORPSE_11.get());
                        pOutput.accept(ModBlocks.CORPSE_12.get());
                    }).build());

    public static void register(IEventBus eventBus) {
        CREATIVE_MODE_TABS.register(eventBus);
    }
}
