package com.fib.fib.network.packet;

import com.fib.fib.init.item.custom.GrapplingHookGunItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：同步钩爪枪的模式字段（模式 / 挖掘模式 / 抓取模式）。
 *
 * <p>物品 NBT 不会随「服务端直接改 tag」自动同步到客户端。
 * 切换模式后若不回传，客户端 {@code KeyBindings} 与 HUD 读到的仍是旧模式，
 * 导致攀岩组合键（Z + 左右键）因 {@code getMode()} 仍为 PULL 而完全不发包。</p>
 *
 * <h2>⚠ 必须隔离客户端类引用</h2>
 * <p>本包在 {@code ModMessages.register()} 中<b>双端注册</b>。
 * 如果在包类顶部直接 {@code import net.minecraft.client.Minecraft}，
 * 专用服务端在类加载/验证阶段就会抛
 * {@code NoClassDefFoundError: net/minecraft/client/Minecraft} —— 直接崩服。</p>
 *
 * <p>因此所有客户端调用都塞进 {@link ClientHandler} 静态内部类，
 * 通过 {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)} 延迟到客户端才加载。
 * 与本包中 {@code NukeFlashPacket} 的写法保持一致。</p>
 */
public class SyncGunModePacket {

    private final int mode;
    private final int miningMode;
    private final int grappleMode;

    public SyncGunModePacket(ItemStack stack) {
        this.mode = GrapplingHookGunItem.getMode(stack).ordinal();
        this.miningMode = GrapplingHookGunItem.getMiningMode(stack).ordinal();
        this.grappleMode = GrapplingHookGunItem.getGrappleMode(stack).ordinal();
    }

    public SyncGunModePacket(FriendlyByteBuf buf) {
        this.mode = buf.readInt();
        this.miningMode = buf.readInt();
        this.grappleMode = buf.readInt();
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeInt(mode);
        buf.writeInt(miningMode);
        buf.writeInt(grappleMode);
    }

    public boolean handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            // 只有客户端才执行；服务端收到时什么也不会发生。
            // 关键在于 ClientHandler 这个类在专用服务端上**永远不会被加载**。
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> ClientHandler.apply(mode, miningMode, grappleMode));
        });
        context.setPacketHandled(true);
        return true;
    }

    /**
     * 客户端处理器。
     *
     * <p><b>不要把这个类的内容合并回外层</b>：它引用了 {@code net.minecraft.client.*}，
     * 一旦被服务端加载就会崩服。</p>
     */
    private static final class ClientHandler {

        static void apply(int mode, int miningMode, int grappleMode) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player == null) {
                return;
            }
            ItemStack stack = player.getMainHandItem();
            if (!(stack.getItem() instanceof GrapplingHookGunItem)) {
                stack = player.getOffhandItem();
            }
            if (!(stack.getItem() instanceof GrapplingHookGunItem)) {
                return;
            }
            // 只覆盖模式字段，不动能量 / 耐久 / 升级槽等
            var tag = stack.getOrCreateTag();
            tag.putInt(GrapplingHookGunItem.TAG_MODE, mode);
            tag.putInt(GrapplingHookGunItem.TAG_MINING_MODE, miningMode);
            tag.putInt(GrapplingHookGunItem.TAG_GRAPPLE_MODE, grappleMode);
        }

        private ClientHandler() {
        }
    }
}
