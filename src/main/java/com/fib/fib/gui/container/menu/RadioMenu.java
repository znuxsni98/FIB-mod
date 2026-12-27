package com.fib.fib.gui.container.menu;

import com.fib.fib.init.menu.ModMenuTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 战术电台容器菜单（v3 新增）。
 *
 * <p>同时兼容「电台方块实体打开」与「手持物品打开」两种场景：
 * <ul>
 *   <li>当由电台方块右键打开时，传入 {@code radioPos}，{@link #stillValid} 会校验玩家距电台方块的交互距离；</li>
 *   <li>当 {@code radioPos == null} 时，视为手持设备打开，始终有效。</li>
 * </ul>
 * </p>
 */
public class RadioMenu extends AbstractContainerMenu {

    @Nullable private final BlockPos radioPos;
    private final String defaultNetworkId;

    /** 客户端构造（由 NetworkHooks.openScreen 写入 extraData）。 */
    public RadioMenu(int containerId, Inventory inv, FriendlyByteBuf data) {
        this(containerId, inv,
                data.readBoolean() ? data.readBlockPos() : null,
                data.readableBytes() > 0 ? data.readUtf(64) : "");
    }

    /** 服务端构造（交接 AI 在电台方块右键时调用 NetworkHooks.openScreen 传入 pos）。 */
    public RadioMenu(int containerId, Inventory inv, @Nullable BlockPos radioPos, String defaultNetworkId) {
        super(ModMenuTypes.RADIO_MENU.get(), containerId);
        this.radioPos = radioPos;
        this.defaultNetworkId = (defaultNetworkId == null || defaultNetworkId.isBlank())
                ? "" : defaultNetworkId;
    }

    @Nullable
    public BlockPos getRadioPos() {
        return this.radioPos;
    }

    public String getDefaultNetworkId() {
        return this.defaultNetworkId;
    }

    /** 供服务端打开界面时写入 extraData 的便捷方法。 */
    public static void writeExtraData(FriendlyByteBuf buf, @Nullable BlockPos pos, String networkId) {
        buf.writeBoolean(pos != null);
        if (pos != null) {
            buf.writeBlockPos(pos);
        }
        buf.writeUtf(networkId == null ? "" : networkId, 64);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    /**
     * 界面关闭时注销观众。
     *
     * <p>情节能优化：电台方块实体只在「有人在看」时才扫描
     * （见 {@code RadioBlockEntity#hasViewer}）。
     * 如果关闭界面时不注销，电台会永远以为有人在看，
     * 后台每 10 tick 空扫 256 格 —— 几十个电台就是灾难。</p>
     */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (this.radioPos != null
                && player.level().getBlockEntity(this.radioPos)
                        instanceof com.fib.fib.init.blockentity.RadioBlockEntity be) {
            be.removeViewer(player);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.radioPos == null) {
            return true;
        }
        // 【不能依赖 BlockEntity】
        //
        // 旧实现要求 `getBlockEntity(radioPos) != null` ——
        // 但 Radio_Station 是**普通方块、没有方块实体**，
        // 于是这里恒为 false → 界面打开后立刻被判定失焦 → **一闪而过**。
        //
        // 改成校验「方块还在 + 距离够近」。
        if (!player.level().isLoaded(this.radioPos)) {
            // 区块未加载时不做判断，避免误关界面
            return true;
        }
        if (player.level().getBlockState(this.radioPos).isAir()) {
            return false; // 电台被拆掉了
        }
        return player.distanceToSqr(
                this.radioPos.getX() + 0.5D,
                this.radioPos.getY() + 0.5D,
                this.radioPos.getZ() + 0.5D) <= 64.0D;
    }
}
