package com.fib.fib.network.packet;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretNetworkSavedData;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * C2S：第一人称手动接管炮塔控制包（v5：支持特种火箭弹、制导/顶攻与目标坐标锁定）。
 */
public class TurretManualControlPacket {

    public enum Action {
        AIM_DELTA,
        FIRE,
        SWITCH_WEAPON,
        RELOAD,
        LOCK_TARGET,
        MARK_TARGET,
        ENTER_MANUAL,
        EXIT_MANUAL,
        FIRE_ROCKET,
        SET_ROCKET_KIND,
        SET_TOP_ATTACK,
        SET_GUN_AMMO_MODE,
        OPEN_GUI
    }

    private final int turretEntityId;
    private final Action action;
    private final float f1;
    private final float f2;
    private final int i1;
    private final int i2;
    private final boolean flag;
    @Nullable private final Vec3 targetPos;

    public TurretManualControlPacket(int turretEntityId, Action action, float f1, float f2, int i1) {
        this(turretEntityId, action, f1, f2, i1, 0, false, null);
    }

    public TurretManualControlPacket(int turretEntityId, Action action, float f1, float f2,
                                     int i1, int i2, boolean flag, @Nullable Vec3 targetPos) {
        this.turretEntityId = turretEntityId;
        this.action = action;
        this.f1 = f1;
        this.f2 = f2;
        this.i1 = i1;
        this.i2 = i2;
        this.flag = flag;
        this.targetPos = targetPos;
    }

    public TurretManualControlPacket(FriendlyByteBuf buf) {
        this.turretEntityId = buf.readVarInt();
        this.action = buf.readEnum(Action.class);
        this.f1 = buf.readFloat();
        this.f2 = buf.readFloat();
        this.i1 = buf.readVarInt();
        this.i2 = buf.readVarInt();
        this.flag = buf.readBoolean();
        if (buf.readBoolean()) {
            this.targetPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        } else {
            this.targetPos = null;
        }
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeVarInt(this.turretEntityId);
        buf.writeEnum(this.action);
        buf.writeFloat(this.f1);
        buf.writeFloat(this.f2);
        buf.writeVarInt(this.i1);
        buf.writeVarInt(this.i2);
        buf.writeBoolean(this.flag);
        buf.writeBoolean(this.targetPos != null);
        if (this.targetPos != null) {
            buf.writeDouble(this.targetPos.x);
            buf.writeDouble(this.targetPos.y);
            buf.writeDouble(this.targetPos.z);
        }
    }

    public boolean handle(Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            Entity ent = sl.getEntity(this.turretEntityId);
            if (!(ent instanceof AbstractTurretEntity turret)) return;
            if (!turret.canAccess(player)) return;

            if (this.action != Action.ENTER_MANUAL && this.action != Action.EXIT_MANUAL) {
                var activeOp = turret.getManualOperatorUuid();
                if (activeOp == null || !activeOp.equals(player.getUUID())) {
                    return;
                }
            }

            switch (this.action) {
                case AIM_DELTA -> {
                    if (Float.isFinite(this.f1) && Float.isFinite(this.f2)) {
                        if (this.flag) {
                            turret.setManualAimAbsolute(this.f1, this.f2);
                        } else {
                            turret.applyManualAimDelta(this.f1, this.f2);
                        }
                    }
                }
                case FIRE -> {
                    if (this.flag && Float.isFinite(this.f1) && Float.isFinite(this.f2)) {
                        turret.setManualAimAbsolute(this.f1, this.f2);
                    }
                    turret.fireManualWeapon(player);
                }
                case SWITCH_WEAPON -> turret.switchManualWeapon(this.i1);
                case RELOAD -> turret.triggerManualReload();
                case LOCK_TARGET -> turret.setManualLockedTargetId(this.i1);
                case SET_ROCKET_KIND -> turret.setManualRocketKind(TurretRocketKind.byOrdinal(this.i1));
                case SET_TOP_ATTACK -> turret.setManualRocketTopAttack(this.flag);
                case SET_GUN_AMMO_MODE -> turret.setManualUseCoalBall(this.flag);
                case FIRE_ROCKET -> {
                    Vec3 safeTarget = null;
                    if (this.targetPos != null
                            && Double.isFinite(this.targetPos.x)
                            && Double.isFinite(this.targetPos.y)
                            && Double.isFinite(this.targetPos.z)
                            && this.targetPos.distanceToSqr(turret.position()) <= 256.0D * 256.0D) {
                        safeTarget = this.targetPos;
                    }
                    turret.fireManualRocket(
                            player,
                            this.flag,
                            TurretRocketKind.byOrdinal(this.i2),
                            Float.isFinite(this.f1) && this.f1 > 0.5F,
                            this.i1,
                            safeTarget);
                }
                case MARK_TARGET -> {
                    Entity tgt = sl.getEntity(this.i1);
                    if (tgt instanceof LivingEntity le && le.isAlive()) {
                        String netId = turret.getNetworkId();
                        if (netId != null && !netId.isBlank()) {
                            var data = TurretNetworkSavedData.get(sl);
                            var net = data.getNetwork(netId);
                            if (net != null && net.isMember(player.getUUID())) {
                                var mt = new TurretNetworkSavedData.MarkedTarget();
                                mt.targetUuid = le.getUUID();
                                mt.entityId = le.getId();
                                mt.name = le.getName().getString();
                                mt.x = le.getX();
                                mt.y = le.getY();
                                mt.z = le.getZ();
                                mt.markedBy = player.getUUID();
                                mt.expireTick = sl.getGameTime() + 600L;
                                net.markedTarget = mt;
                            }
                        }
                    }
                }
                case ENTER_MANUAL -> turret.setManualOperator(player);
                case EXIT_MANUAL -> turret.setManualOperator(null);
                case OPEN_GUI -> turret.openGuiFromManual(player);
            }
        });
        ctx.setPacketHandled(true);
        return true;
    }
}
