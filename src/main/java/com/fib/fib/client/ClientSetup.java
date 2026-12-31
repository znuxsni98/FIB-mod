package com.fib.fib.client;

import com.fib.fib.FIBMod;
import com.fib.fib.client.render.block.RuMengDollBlockEntityRenderer;
import com.fib.fib.client.render.curio.FleshSerumBeltCurioRenderer;
import com.fib.fib.client.render.custom.nuke.NukeCallerOverlay;
import com.fib.fib.client.render.entity.CryoCleanerRenderer;
import com.fib.fib.client.render.entity.DimensionalCrackRenderer;
import com.fib.fib.client.render.entity.FungalCultistRenderer;
import com.fib.fib.client.render.entity.HajjiAuthorRenderer;
import com.fib.fib.client.render.entity.IceBallRenderer;
import com.fib.fib.client.render.item.grapplinghook.GrapplingHookEnergyBarDecorator;
import com.fib.fib.client.render.item.grapplinghook.GrapplingHookOverlay;
import com.fib.fib.gui.container.screen.CrateScreen;
import com.fib.fib.gui.container.screen.IceMakerScreen;
import com.fib.fib.gui.container.screen.TrashCanScreen;
import com.fib.fib.gui.container.screen.corpse.Corpse1Screen;
import com.fib.fib.gui.container.screen.corpse.Corpse2Screen;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.menu.ModMenuTypes;
import com.fib.fib.init.entity.ModEntities;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 客户端专属注册中心 (Client Setup)。
 * 仅在物理客户端 (Dist.CLIENT) 加载，集中负责 MenuScreens、EntityRenderers 与 BlockEntityRenderers 的注册绑定。
 */
@Mod.EventBusSubscriber(
        modid = FIBMod.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT
)
public class ClientSetup {

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            registerScreens();
            net.minecraft.client.renderer.item.ItemProperties.register(
                    com.fib.fib.init.item.ModItems.GENE_SAMPLE.get(),
                    new net.minecraft.resources.ResourceLocation(FIBMod.MOD_ID, "dna_variant"),
                    (stack, level, entity, seed) -> com.fib.fib.genetics.gene.GeneVisualHash.getBackboneVariant(stack)
            );
            net.minecraft.client.renderer.item.ItemProperties.register(
                    com.fib.fib.init.item.ModItems.ARCHETYPE_DARWIN_SAMPLE.get(),
                    new net.minecraft.resources.ResourceLocation(FIBMod.MOD_ID, "dna_variant"),
                    (stack, level, entity, seed) -> com.fib.fib.genetics.gene.GeneVisualHash.getBackboneVariant(stack)
            );
            com.fib.fib.interaction.client.PlayerAnimatorBridge.init();
            top.theillusivec4.curios.api.client.CuriosRendererRegistry.register(
                    com.fib.fib.init.item.ModItems.FLESH_SERUM_BELT.get(),
                    FleshSerumBeltCurioRenderer::new
            );
            top.theillusivec4.curios.api.client.CuriosRendererRegistry.register(
                    com.fib.fib.init.item.ModItems.BLASPHEMOUS_EYE.get(),
                    com.fib.fib.client.render.curio.BlasphemousEyeHaloRenderer::new
            );
        });
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                ModBlockEntities.RU_MENG_DOLL_BE.get(),
                RuMengDollBlockEntityRenderer::new
        );

        event.registerBlockEntityRenderer(
                ModBlockEntities.CHARRED_WOOD_PILE_BE.get(),
                ctx -> new com.fib.fib.client.render.block.CharredWoodPileRenderer()
        );

        event.registerBlockEntityRenderer(
                ModBlockEntities.BIO_REACTOR_BE.get(),
                com.fib.fib.client.render.block.BioReactorBlockEntityRenderer::new
        );

        event.registerBlockEntityRenderer(
                ModBlockEntities.GENE_CENTRIFUGE_BE.get(),
                ctx -> new com.fib.fib.client.render.block.genetics.GeneMachineGeoRenderer<>("gene_centrifuge")
        );

        event.registerBlockEntityRenderer(
                ModBlockEntities.GENE_SEQUENCER_BE.get(),
                ctx -> new com.fib.fib.client.render.block.genetics.GeneMachineGeoRenderer<>("gene_sequencer")
        );

        event.registerBlockEntityRenderer(
                ModBlockEntities.GENE_SPLICER_BE.get(),
                ctx -> new com.fib.fib.client.render.block.genetics.GeneMachineGeoRenderer<>("gene_splicer")
        );

        event.registerBlockEntityRenderer(
                ModBlockEntities.BIO_CLONING_VAT_BE.get(),
                ctx -> new com.fib.fib.client.render.block.genetics.GeneMachineGeoRenderer<>("bio_cloning_vat")
        );

        event.registerEntityRenderer(
                ModEntities.ICE_BALL.get(),
                IceBallRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.COAL_BALL.get(),
                net.minecraft.client.renderer.entity.ThrownItemRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.CRYO_GRENADE.get(),
                net.minecraft.client.renderer.entity.ThrownItemRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.CRYO_SHRAPNEL.get(),
                com.fib.fib.client.render.entity.CryoShrapnelRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.MINE_SHRAPNEL.get(),
                com.fib.fib.client.render.entity.MineShrapnelRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.ANTI_TANK_MINE.get(),
                com.fib.fib.client.render.entity.LandmineRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.LANDMINE.get(),
                com.fib.fib.client.render.entity.LandmineRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.BOUNCING_MINE.get(),
                com.fib.fib.client.render.entity.LandmineRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.CRYO_MINE.get(),
                com.fib.fib.client.render.entity.LandmineRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.TRIPWIRE_ANCHOR.get(),
                com.fib.fib.client.render.entity.TripwireAnchorRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.CRYO_BOMB.get(),
                com.fib.fib.client.render.entity.CryoBombRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.BIO_REACTOR_SEAT.get(),
                net.minecraft.client.renderer.entity.NoopRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.CRYO_CLEANER.get(),
                CryoCleanerRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.FUNGAL_CULTIST.get(),
                FungalCultistRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.HAJJI_AUTHOR.get(),
                HajjiAuthorRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.DIMENSIONAL_CRACK.get(),
                DimensionalCrackRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.GRAPPLING_HOOK.get(),
                com.fib.fib.client.render.entity.GrapplingHookRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.NUKE.get(),
                com.fib.fib.client.render.entity.NukeRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.MODULAR_TURRET.get(),
                com.fib.fib.client.render.entity.TurretRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.HELLFIRE_TURRET.get(),
                com.fib.fib.client.render.entity.HellfireRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.EXPLOSIVE_BANDAGE.get(),
                com.fib.fib.client.render.entity.ExplosiveBandageRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.SNAP_HONEYCOMB.get(),
                net.minecraft.client.renderer.entity.ThrownItemRenderer::new
        );

        event.registerEntityRenderer(
                ModEntities.TURRET_TRACER.get(),
                com.fib.fib.client.render.entity.TurretTracerRenderer::new
        );
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(net.minecraftforge.client.event.RegisterKeyMappingsEvent event) {
        com.fib.fib.client.render.custom.turret.TurretKeyMappings.onRegisterKeyMappings(event);
    }

    @SubscribeEvent
    public static void onRegisterOverlays(net.minecraftforge.client.event.RegisterGuiOverlaysEvent event) {
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "grappling_hook_hud", GrapplingHookOverlay.HUD);
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "nuke_caller_hud", NukeCallerOverlay.HUD);
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "turret_hud", com.fib.fib.client.render.custom.turret.TurretHudOverlay.HUD);
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "block_interaction_hud", com.fib.fib.interaction.client.BlockInteractionOverlay.HUD);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(net.minecraftforge.client.event.RegisterItemDecorationsEvent event) {
        event.register(com.fib.fib.init.item.ModItems.GRAPPLING_HOOK_GUN.get(),
                new GrapplingHookEnergyBarDecorator());
    }

    @SubscribeEvent
    public static void onRegisterItemColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register(
                com.fib.fib.genetics.gene.GeneVisualHash::getTintColor,
                com.fib.fib.init.item.ModItems.GENE_SAMPLE.get(),
                com.fib.fib.init.item.ModItems.ARCHETYPE_DARWIN_SAMPLE.get()
        );
    }

    private static void registerScreens() {
        MenuScreens.register(ModMenuTypes.ICE_MAKER_MENU.get(), IceMakerScreen::new);
        MenuScreens.register(ModMenuTypes.CRATE_MENU.get(), CrateScreen::new);
        MenuScreens.register(ModMenuTypes.TRASH_CAN_MENU.get(), TrashCanScreen::new);
        MenuScreens.register(ModMenuTypes.CORPSE1_MENU.get(), Corpse1Screen::new);
        MenuScreens.register(ModMenuTypes.CORPSE2_MENU.get(), Corpse2Screen::new);
        MenuScreens.register(ModMenuTypes.GRAPPLING_HOOK_MENU.get(),
                com.fib.fib.gui.container.screen.GrapplingHookScreen::new);
        MenuScreens.register(ModMenuTypes.TURRET_MENU.get(),
                com.fib.fib.gui.container.screen.TurretScreen::new);
        MenuScreens.register(ModMenuTypes.RADIO_MENU.get(),
                com.fib.fib.gui.container.screen.RadioScreen::new);
        MenuScreens.register(ModMenuTypes.GENE_CENTRIFUGE_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.GeneCentrifugeScreen::new);
        MenuScreens.register(ModMenuTypes.GENE_SEQUENCER_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.GeneSequencerScreen::new);
        MenuScreens.register(ModMenuTypes.GENE_SPLICER_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.GeneSplicerScreen::new);
        MenuScreens.register(ModMenuTypes.THERMAL_INCUBATOR_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.ThermalIncubatorScreen::new);
        MenuScreens.register(ModMenuTypes.GENE_SYNTHESIZER_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.GeneSynthesizerScreen::new);
        MenuScreens.register(ModMenuTypes.BIO_CLONING_VAT_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.BioCloningVatScreen::new);
        MenuScreens.register(ModMenuTypes.SCIENTIST_LAB_MENU.get(),
                com.fib.fib.gui.container.screen.genetics.ScientistLabScreen::new);
        MenuScreens.register(ModMenuTypes.CRYO_BOMB_MENU.get(),
                com.fib.fib.gui.container.screen.CryoBombScreen::new);
    }
}
