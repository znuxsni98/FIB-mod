package com.fib.fib.network;

import com.fib.fib.FIBMod;
import com.fib.fib.network.packet.HookClimbPacket;
import com.fib.fib.network.packet.HookMiningTogglePacket;
import com.fib.fib.network.packet.HookModeSwitchPacket;
import com.fib.fib.network.packet.HookOpenGuiPacket;
import com.fib.fib.network.packet.HookQuickShootPacket;
import com.fib.fib.network.packet.SyncPlayerMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 模组网络通信管理类，负责注册和分发客户端与服务端之间的网络数据包。
 */
public class ModMessages {
    private static final String PROTOCOL_VERSION = "1";
    private static SimpleChannel INSTANCE;
    private static int packetId = 0;

    private static int nextId() {
        return packetId++;
    }

    public static void register() {
        INSTANCE = NetworkRegistry.ChannelBuilder
                .named(new ResourceLocation(FIBMod.MOD_ID, "messages"))
                .networkProtocolVersion(() -> PROTOCOL_VERSION)
                .clientAcceptedVersions(PROTOCOL_VERSION::equals)
                .serverAcceptedVersions(PROTOCOL_VERSION::equals)
                .simpleChannel();

        INSTANCE.messageBuilder(HookModeSwitchPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(HookModeSwitchPacket::new)
                .encoder(HookModeSwitchPacket::toBytes)
                .consumerMainThread(HookModeSwitchPacket::handle)
                .add();

        INSTANCE.messageBuilder(HookMiningTogglePacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(HookMiningTogglePacket::new)
                .encoder(HookMiningTogglePacket::toBytes)
                .consumerMainThread(HookMiningTogglePacket::handle)
                .add();

        INSTANCE.messageBuilder(HookClimbPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(HookClimbPacket::new)
                .encoder(HookClimbPacket::toBytes)
                .consumerMainThread(HookClimbPacket::handle)
                .add();

        INSTANCE.messageBuilder(SyncPlayerMotionPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(SyncPlayerMotionPacket::new)
                .encoder(SyncPlayerMotionPacket::toBytes)
                .consumerMainThread(SyncPlayerMotionPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.HookVaultPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.HookVaultPacket::new)
                .encoder(com.fib.fib.network.packet.HookVaultPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.HookVaultPacket::handle)
                .add();

        INSTANCE.messageBuilder(HookOpenGuiPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(HookOpenGuiPacket::new)
                .encoder(HookOpenGuiPacket::toBytes)
                .consumerMainThread(HookOpenGuiPacket::handle)
                .add();

        INSTANCE.messageBuilder(HookQuickShootPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(HookQuickShootPacket::new)
                .encoder(HookQuickShootPacket::toBytes)
                .consumerMainThread(HookQuickShootPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.SyncGunModePacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.SyncGunModePacket::new)
                .encoder(com.fib.fib.network.packet.SyncGunModePacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.SyncGunModePacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.OffhandGunUsePacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.OffhandGunUsePacket::new)
                .encoder(com.fib.fib.network.packet.OffhandGunUsePacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.OffhandGunUsePacket::handle)
                .add();

        // ---------- 核爆相关 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.NukeFlashPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.NukeFlashPacket::new)
                .encoder(com.fib.fib.network.packet.NukeFlashPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.NukeFlashPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.CallerLockSyncPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.CallerLockSyncPacket::new)
                .encoder(com.fib.fib.network.packet.CallerLockSyncPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.CallerLockSyncPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.CallerInputPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.CallerInputPacket::new)
                .encoder(com.fib.fib.network.packet.CallerInputPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.CallerInputPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.CallerTargetPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.CallerTargetPacket::new)
                .encoder(com.fib.fib.network.packet.CallerTargetPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.CallerTargetPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.FalloutSyncPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.FalloutSyncPacket::new)
                .encoder(com.fib.fib.network.packet.FalloutSyncPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.FalloutSyncPacket::handle)
                .add();

        // ---------- 炮塔设置 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.TurretToggleSettingPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.TurretToggleSettingPacket::new)
                .encoder(com.fib.fib.network.packet.TurretToggleSettingPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.TurretToggleSettingPacket::handle)
                .add();

        // ==================================================================
        // v3：炮塔详情 / 规则树 / 战术电台（8 个包）
        // ==================================================================

        // ---------- S2C：炮塔详情同步 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.SyncTurretDetailPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.SyncTurretDetailPacket::new)
                .encoder(com.fib.fib.network.packet.SyncTurretDetailPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.SyncTurretDetailPacket::handle)
                .add();

        // ---------- S2C：雷达数据（电台用）----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.RadioRadarDataPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.RadioRadarDataPacket::new)
                .encoder(com.fib.fib.network.packet.RadioRadarDataPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.RadioRadarDataPacket::handle)
                .add();

        // ---------- S2C：实体详情 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.SyncEntityDetailPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.SyncEntityDetailPacket::new)
                .encoder(com.fib.fib.network.packet.SyncEntityDetailPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.SyncEntityDetailPacket::handle)
                .add();

        // ---------- C2S：规则树编辑 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.UpdateTurretRuleTreePacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.UpdateTurretRuleTreePacket::new)
                .encoder(com.fib.fib.network.packet.UpdateTurretRuleTreePacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.UpdateTurretRuleTreePacket::handle)
                .add();

        // ---------- C2S：炮塔身份（改名/网络号）----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.UpdateTurretIdentityPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.UpdateTurretIdentityPacket::new)
                .encoder(com.fib.fib.network.packet.UpdateTurretIdentityPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.UpdateTurretIdentityPacket::handle)
                .add();

        // ---------- C2S：请求实体详情 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.RequestEntityDetailPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.RequestEntityDetailPacket::new)
                .encoder(com.fib.fib.network.packet.RequestEntityDetailPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.RequestEntityDetailPacket::handle)
                .add();

        // ---------- C2S：电台指令 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.RadioCommandPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.RadioCommandPacket::new)
                .encoder(com.fib.fib.network.packet.RadioCommandPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.RadioCommandPacket::handle)
                .add();

        // ---------- C2S：从电台远程打开某座炮塔的设置 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket::new)
                .encoder(com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket::handle)
                .add();

        // ---------- v5.2 S2C：炮塔手动命中与爆头反馈 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.TurretHitFeedbackPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.TurretHitFeedbackPacket::new)
                .encoder(com.fib.fib.network.packet.TurretHitFeedbackPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.TurretHitFeedbackPacket::handle)
                .add();

        // ---------- v5.5 S2C：炮塔被摧毁/移除时强制退出手动操作 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.TurretManualExitS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.TurretManualExitS2CPacket::new)
                .encoder(com.fib.fib.network.packet.TurretManualExitS2CPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.TurretManualExitS2CPacket::handle)
                .add();

        // ---------- v5 S2C：电台指令接受数量回执 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.RadioCommandResultPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.RadioCommandResultPacket::new)
                .encoder(com.fib.fib.network.packet.RadioCommandResultPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.RadioCommandResultPacket::handle)
                .add();

        // ---------- v4 C2S：第一人称手动接管炮塔控制 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.TurretManualControlPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.TurretManualControlPacket::new)
                .encoder(com.fib.fib.network.packet.TurretManualControlPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.TurretManualControlPacket::handle)
                .add();

        // ---------- v5.3 C2S/S2C：电台网络成员地图并集同步 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.RadioMapSyncC2SPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.RadioMapSyncC2SPacket::new)
                .encoder(com.fib.fib.network.packet.RadioMapSyncC2SPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.RadioMapSyncC2SPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.RadioMapSyncS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.RadioMapSyncS2CPacket::new)
                .encoder(com.fib.fib.network.packet.RadioMapSyncS2CPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.RadioMapSyncS2CPacket::handle)
                .add();

        // ---------- 真菌化系统 ----------
        INSTANCE.messageBuilder(com.fib.fib.fungified.network.SyncFungifiedDataPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.fungified.network.SyncFungifiedDataPacket::decode)
                .encoder(com.fib.fib.fungified.network.SyncFungifiedDataPacket::encode)
                .consumerMainThread(com.fib.fib.fungified.network.SyncFungifiedDataPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.fungified.network.FungifiedHealthSkillPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.fungified.network.FungifiedHealthSkillPacket::decode)
                .encoder(com.fib.fib.fungified.network.FungifiedHealthSkillPacket::encode)
                .consumerMainThread(com.fib.fib.fungified.network.FungifiedHealthSkillPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.fungified.network.FungifiedDevourPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.fungified.network.FungifiedDevourPacket::decode)
                .encoder(com.fib.fib.fungified.network.FungifiedDevourPacket::encode)
                .consumerMainThread(com.fib.fib.fungified.network.FungifiedDevourPacket::handle)
                .add();

        // ---------- 数据驱动方块交互系统 ----------
        INSTANCE.messageBuilder(com.fib.fib.interaction.network.SyncBlockInteractionsS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.interaction.network.SyncBlockInteractionsS2CPacket::decode)
                .encoder(com.fib.fib.interaction.network.SyncBlockInteractionsS2CPacket::encode)
                .consumerMainThread(com.fib.fib.interaction.network.SyncBlockInteractionsS2CPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.interaction.network.BlockInteractionActionC2SPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.interaction.network.BlockInteractionActionC2SPacket::decode)
                .encoder(com.fib.fib.interaction.network.BlockInteractionActionC2SPacket::encode)
                .consumerMainThread(com.fib.fib.interaction.network.BlockInteractionActionC2SPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.interaction.network.BlockInteractionStateS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.interaction.network.BlockInteractionStateS2CPacket::decode)
                .encoder(com.fib.fib.interaction.network.BlockInteractionStateS2CPacket::encode)
                .consumerMainThread(com.fib.fib.interaction.network.BlockInteractionStateS2CPacket::handle)
                .add();

        // ---------- 冰冻炸弹控制终端 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.CryoBombActionPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.CryoBombActionPacket::new)
                .encoder(com.fib.fib.network.packet.CryoBombActionPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.CryoBombActionPacket::handle)
                .add();

        // ---------- 心灵控制仪 ----------
        INSTANCE.messageBuilder(com.fib.fib.network.packet.SyncMindControlStatePacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.network.packet.SyncMindControlStatePacket::new)
                .encoder(com.fib.fib.network.packet.SyncMindControlStatePacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.SyncMindControlStatePacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.network.packet.MindControlActionPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.network.packet.MindControlActionPacket::new)
                .encoder(com.fib.fib.network.packet.MindControlActionPacket::toBytes)
                .consumerMainThread(com.fib.fib.network.packet.MindControlActionPacket::handle)
                .add();

        // ---------- 基因工程系统（Phase 1） ----------
        INSTANCE.messageBuilder(com.fib.fib.genetics.network.SyncGeneDataPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .decoder(com.fib.fib.genetics.network.SyncGeneDataPacket::new)
                .encoder(com.fib.fib.genetics.network.SyncGeneDataPacket::toBytes)
                .consumerMainThread(com.fib.fib.genetics.network.SyncGeneDataPacket::handle)
                .add();

        INSTANCE.messageBuilder(com.fib.fib.genetics.network.GeneMachineActionPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .decoder(com.fib.fib.genetics.network.GeneMachineActionPacket::new)
                .encoder(com.fib.fib.genetics.network.GeneMachineActionPacket::toBytes)
                .consumerMainThread(com.fib.fib.genetics.network.GeneMachineActionPacket::handle)
                .add();
    }

    public static <MSG> void sendToServer(MSG message) {
        INSTANCE.sendToServer(message);
    }

    public static <MSG> void sendToPlayer(MSG message, ServerPlayer player) {
        INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static <MSG> void sendToAllPlayers(MSG message) {
        INSTANCE.send(PacketDistributor.ALL.noArg(), message);
    }

    public static <MSG> void sendToTrackingAndSelf(MSG message, ServerPlayer player) {
        INSTANCE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), message);
    }

    public static <MSG> void sendToTracking(MSG message, Entity entity) {
        INSTANCE.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity), message);
    }
}
