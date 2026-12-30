package com.fib.fib.gui.container.menu;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.CryoBombBlockEntity;
import com.fib.fib.init.entity.custom.CryoBombEntity;
import com.fib.fib.init.menu.ModMenuTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 冰冻炸弹战术控制终端容器菜单（纯控制界面，无物品槽，通过 ContainerData 实时同步倒计时与密码错误状态）。
 * <p>主模式绑定 {@link CryoBombEntity}（entityId >= 0），同时向下兼容旧存档中已放置的 {@link CryoBombBlockEntity}。</p>
 */
public class CryoBombMenu extends AbstractContainerMenu {

    public final int entityId;
    public final BlockPos blockPos;
    @Nullable
    private final CryoBombEntity bombEntity;
    private final ContainerLevelAccess access;
    private final ContainerData data;

    /** 客户端反序列化构造器（由 NetworkHooks.openScreen 触发）。 */
    public CryoBombMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, buf.readVarInt(), buf, inv.player.level());
    }

    private CryoBombMenu(int id, Inventory inv, int entityId, FriendlyByteBuf buf, net.minecraft.world.level.Level level) {
        super(ModMenuTypes.CRYO_BOMB_MENU.get(), id);
        this.entityId = entityId;
        Entity e = entityId >= 0 ? level.getEntity(entityId) : null;
        this.bombEntity = e instanceof CryoBombEntity cb ? cb : null;
        this.blockPos = entityId < 0 ? buf.readBlockPos() : BlockPos.ZERO;
        this.access = ContainerLevelAccess.NULL;
        this.data = new SimpleContainerData(CryoBombEntity.DATA_COUNT);
        this.addDataSlots(this.data);
    }

    /** 服务端实体模式构造器。 */
    public CryoBombMenu(int id, Inventory inv, CryoBombEntity entity, ContainerData data) {
        super(ModMenuTypes.CRYO_BOMB_MENU.get(), id);
        this.entityId = entity.getId();
        this.bombEntity = entity;
        this.blockPos = entity.blockPosition();
        this.access = ContainerLevelAccess.NULL;
        this.data = data;
        this.addDataSlots(data);
    }

    /** 兼容旧版方块实体构造器。 */
    public CryoBombMenu(int id, Inventory inv, BlockEntity be, ContainerData data) {
        super(ModMenuTypes.CRYO_BOMB_MENU.get(), id);
        this.entityId = -1;
        this.bombEntity = null;
        this.blockPos = be != null ? be.getBlockPos() : BlockPos.ZERO;
        this.access = be != null && be.getLevel() != null
                ? ContainerLevelAccess.create(be.getLevel(), this.blockPos)
                : ContainerLevelAccess.NULL;
        this.data = data;
        this.addDataSlots(data);
    }

    public int getCountdownSeconds() {
        return data.get(CryoBombEntity.DATA_COUNTDOWN_SECONDS);
    }

    public boolean isArmed() {
        return data.get(CryoBombEntity.DATA_ARMED) != 0;
    }

    public int getRemainingTicks() {
        return data.get(CryoBombEntity.DATA_REMAINING_TICKS);
    }

    public boolean isRedstoneEnabled() {
        return data.get(CryoBombEntity.DATA_REDSTONE_ENABLED) != 0;
    }

    public int getPinErrorSeq() {
        return data.getCount() > CryoBombEntity.DATA_PIN_ERROR_SEQ
                ? data.get(CryoBombEntity.DATA_PIN_ERROR_SEQ)
                : 0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (entityId >= 0) {
            return bombEntity != null && bombEntity.isAlive() && player.distanceToSqr(bombEntity) <= 64.0D;
        }
        return stillValid(access, player, ModBlocks.CRYO_BOMB.get());
    }
}
