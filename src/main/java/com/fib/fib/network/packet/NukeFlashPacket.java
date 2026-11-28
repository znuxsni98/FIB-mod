package com.fib.fib.network.packet;

import com.fib.fib.client.render.custom.nuke.NukeClientEffects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 核爆闪光包（服务端 → 客户端）。
 *
 * <p>客户端收到后播放：屏幕抖动、全屏白屏衰减、耳鸣，以及蘑菇云与冲击波。</p>
 *
 * <p>{@code visible} 表示「玩家视线是否通畅地看得到爆心」：
 * 只有 true 时才白屏；但蘑菇云/冲击波凡在 {@code dist} 范围内都会生成，
 * 否则站在山后观看的玩家会什么都看不到。</p>
 */
public class NukeFlashPacket {

    private final double x;
    private final double y;
    private final double z;
    private final float intensity;
    private final boolean visible;
    /** 玩家到爆心的距离（格），用于客户端决定是否生成远处可见的蘑菇云。 */
    private final double dist;

    public NukeFlashPacket(Vec3 center, float intensity, boolean visible, double dist) {
        this(center.x, center.y, center.z, intensity, visible, dist);
    }

    public NukeFlashPacket(double x, double y, double z, float intensity,
                           boolean visible, double dist) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.intensity = intensity;
        this.visible = visible;
        this.dist = dist;
    }

    public NukeFlashPacket(FriendlyByteBuf buf) {
        this.x = buf.readDouble();
        this.y = buf.readDouble();
        this.z = buf.readDouble();
        this.intensity = buf.readFloat();
        this.visible = buf.readBoolean();
        this.dist = buf.readDouble();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(intensity);
        buf.writeBoolean(visible);
        buf.writeDouble(dist);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            // 只在客户端执行：把闪光请求交给客户端视觉控制器
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> NukeClientEffects.onFlash(
                            new Vec3(x, y, z), intensity, visible, dist));
        });
        return true;
    }
}