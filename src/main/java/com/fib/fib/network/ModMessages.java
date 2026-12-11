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
    }

    public static <MSG> void sendToServer(MSG message) {
        INSTANCE.sendToServer(message);
    }

    public static <MSG> void sendToPlayer(MSG message, ServerPlayer player) {
        INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}
