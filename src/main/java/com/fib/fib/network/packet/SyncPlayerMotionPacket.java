package com.fib.fib.network.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：同步玩家运动矢量。
 *
 * <h2>⚠ 必须隔离客户端类引用</h2>
 * <p>本包双端注册。顶部直接 {@code import net.minecraft.client.Minecraft}
 * 会让专用服务端在类加载阶段抛 {@code NoClassDefFoundError} 崩服。</p>
 * <p>客户端调用统一放进 {@link ClientHandler}，
 * 用 {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)} 延迟加载。</p>
 */
public class SyncPlayerMotionPacket {
    private final double x;
    private final double y;
    private final double z;

    public SyncPlayerMotionPacket(Vec3 motion) {
        this.x = motion.x;
        this.y = motion.y;
        this.z = motion.z;
    }

    public SyncPlayerMotionPacket(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public SyncPlayerMotionPacket(FriendlyByteBuf buf) {
        this.x = buf.readDouble();
        this.y = buf.readDouble();
        this.z = buf.readDouble();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> ClientHandler.apply(x, y, z));
        });
        context.setPacketHandled(true);
        return true;
    }

    /**
     * 客户端处理器：只在这里引用 {@code net.minecraft.client.*}。
     */
    private static final class ClientHandler {

        static void apply(double x, double y, double z) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null) {
                player.setDeltaMovement(new Vec3(x, y, z));
            }
        }

        private ClientHandler() {
        }
    }
}
