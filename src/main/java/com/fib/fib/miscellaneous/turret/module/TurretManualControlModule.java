package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.gui.container.menu.TurretContainerAdapter;
import com.fib.fib.gui.container.menu.TurretMenu;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.init.entity.custom.CoalBallEntity;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.miscellaneous.turret.TurretBallistics;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import com.fib.fib.miscellaneous.turret.TurretRocketManager;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import com.fib.fib.network.ModMessages;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮塔第一人称手动接管控制模块（状态管理、切弹/装填计时、手动开火与特种火箭发射）。
 */
public final class TurretManualControlModule {

    private static final Set<UUID> ACTIVE_MANUAL_OPERATORS = ConcurrentHashMap.newKeySet();

    @Nullable private UUID manualOperatorUuid = null;
    private int manualActiveWeapon = 0; // 0 = 机炮, 1 = 火箭弹
    private int manualLockedTargetId = -1;
    private TurretRocketKind manualRocketKind = TurretRocketKind.HELLFIRE;
    private boolean manualRocketTopAttack = false;
    private boolean manualUseCoalBall = false;
    private int manualRocketAmmo = 5;
    private int manualRocketReloadTicks = 0;
    private int manualWeaponSwitchTicks = 0;
    private int manualRocketFireCooldown = 0;

    public static boolean isPlayerOperatingTurret(@Nullable UUID uuid) {
        return uuid != null && ACTIVE_MANUAL_OPERATORS.contains(uuid);
    }

    public static void clearManualOperatorRecord(@Nullable UUID uuid) {
        if (uuid != null) {
            ACTIVE_MANUAL_OPERATORS.remove(uuid);
        }
    }

    public static void clearAllOperators() {
        ACTIVE_MANUAL_OPERATORS.clear();
    }

    public boolean isManualControlled() {
        return this.manualOperatorUuid != null;
    }

    @Nullable
    public UUID getManualOperatorUuid() {
        return this.manualOperatorUuid;
    }

    public void setManualOperator(@Nullable ServerPlayer player) {
        if (this.manualOperatorUuid != null) {
            ACTIVE_MANUAL_OPERATORS.remove(this.manualOperatorUuid);
        }
        this.manualOperatorUuid = player == null ? null : player.getUUID();
        if (this.manualOperatorUuid != null) {
            ACTIVE_MANUAL_OPERATORS.add(this.manualOperatorUuid);
        } else {
            this.manualLockedTargetId = -1;
        }
    }

    public boolean isManualUseCoalBall() {
        return this.manualUseCoalBall;
    }

    public void setManualUseCoalBall(boolean useCoalBall) {
        this.manualUseCoalBall = useCoalBall;
    }

    public TurretRocketKind getManualRocketKind() {
        return this.manualRocketKind;
    }

    public void setManualRocketKind(@Nullable TurretRocketKind kind) {
        if (kind != null) {
            this.manualRocketKind = kind;
        }
    }

    public boolean isManualRocketTopAttack() {
        return this.manualRocketTopAttack;
    }

    public void setManualRocketTopAttack(boolean topAttack) {
        this.manualRocketTopAttack = topAttack;
    }

    public int getManualActiveWeapon() {
        return this.manualActiveWeapon;
    }

    public int getManualLockedTargetId() {
        return this.manualLockedTargetId;
    }

    public void setManualLockedTargetId(int entityId) {
        this.manualLockedTargetId = entityId;
    }

    public int getManualRocketAmmo() {
        return this.manualRocketAmmo;
    }

    public int getManualRocketReloadTicks() {
        return this.manualRocketReloadTicks;
    }

    public int getManualWeaponSwitchTicks() {
        return this.manualWeaponSwitchTicks;
    }

    public void switchManualWeapon(int weaponIndex) {
        int clamped = weaponIndex == 1 ? 1 : 0;
        if (clamped != this.manualActiveWeapon) {
            this.manualActiveWeapon = clamped;
            this.manualWeaponSwitchTicks = 20; // 1 秒切弹延迟
        }
    }

    public void triggerManualReload() {
        if (this.manualRocketAmmo < 5 && this.manualRocketReloadTicks <= 0) {
            this.manualRocketReloadTicks = 10; // 单发装填 0.5s
        }
    }

    public void tickManualTimers() {
        if (this.manualWeaponSwitchTicks > 0) this.manualWeaponSwitchTicks--;
        if (this.manualRocketFireCooldown > 0) this.manualRocketFireCooldown--;
        if (this.manualRocketReloadTicks > 0) {
            this.manualRocketReloadTicks--;
            if (this.manualRocketReloadTicks == 0 && this.manualRocketAmmo < 5) {
                this.manualRocketAmmo++;
                if (this.manualRocketAmmo < 5) {
                    this.manualRocketReloadTicks = 10;
                }
            }
        }
    }

    public void applyManualAimDelta(AbstractTurretEntity turret, float deltaYaw, float deltaPitch) {
        float maxStep = 12.0F;
        float dy = Mth.clamp(deltaYaw, -maxStep, maxStep);
        float dp = Mth.clamp(deltaPitch, -maxStep, maxStep);
        float nextYaw = Mth.wrapDegrees(turret.getAimYaw() + dy);
        float nextPitch = turret.clampAimPitchPublic(turret.getWeaponId(), turret.getAimPitch() + dp);
        turret.setAimYaw(nextYaw);
        turret.setAimPitch(nextPitch);
    }

    public Vec3 manualCameraPosition(AbstractTurretEntity turret) {
        return turret.position().add(0.0D, turret.getEyeHeight() + 0.35D, 0.0D);
    }

    public void openGuiFromManual(AbstractTurretEntity turret, ServerPlayer serverPlayer) {
        if (!turret.canAccess(serverPlayer)) return;
        boolean localAllowed = serverPlayer.distanceToSqr(turret) <= 64.0D;
        boolean modSlots = localAllowed && turret.isModuleSlotEnabled();
        boolean remoteOnly = !localAllowed;
        NetworkHooks.openScreen(serverPlayer,
                new SimpleMenuProvider(
                        (id, inv, p) -> new TurretMenu(
                                id, inv, new TurretContainerAdapter(turret),
                                modSlots, remoteOnly, null),
                        Component.literal(turret.turretDisplayNamePublic())),
                buf -> {
                    buf.writeVarInt(turret.getId());
                    buf.writeBoolean(modSlots);
                    buf.writeBoolean(remoteOnly);
                    buf.writeBoolean(false);
                });
        ModMessages.sendToPlayer(turret.buildSyncDetailPacket(serverPlayer), serverPlayer);
    }

    public void fireManualWeapon(AbstractTurretEntity turret, ServerPlayer operator) {
        if (!(turret.level() instanceof ServerLevel sl)) return;
        if (!turret.isAlive() || turret.isRemoved() || turret.getHealth() <= 0.0F) return;
        if (this.manualWeaponSwitchTicks > 0 || turret.isOverheatedLocked()) return;

        Vec3 from = turret.muzzlePositionPublic();
        Vec3 camPos = manualCameraPosition(turret);
        Vec3 dir = computeAimDirection(turret);

        if (this.manualActiveWeapon == 1) {
            fireManualRocket(turret, operator, false, this.manualRocketKind, this.manualRocketTopAttack, this.manualLockedTargetId, null);
            return;
        }
        if (!turret.hasWeaponInSlot() || turret.getFireCooldownPublic() > 0) return;

        TurretWeaponId wid = turret.getWeaponId();
        if (this.manualUseCoalBall) {
            boolean hasCoal = TurretItems.hasCoalBall(turret.getInventory(), AbstractTurretEntity.SLOT_AMMO_START);
            boolean hasCreativeBox = turret.hasAllTypeCreativeBoxPublic();
            if (!hasCoal && !hasCreativeBox) {
                sl.playSound(null, turret.blockPosition(), SoundEvents.DISPENSER_FAIL,
                        SoundSource.NEUTRAL, 0.7F, 1.2F);
                return;
            }
            if (hasCoal && !turret.consumeAmmoPublic(sl, true)) {
                sl.playSound(null, turret.blockPosition(), SoundEvents.DISPENSER_FAIL,
                        SoundSource.NEUTRAL, 0.7F, 1.2F);
                return;
            }
            turret.setFireCooldownPublic(4);
            turret.markManualFireTickPublic(sl.getGameTime());
            turret.setStatePublic(TurretState.ENGAGE);
            turret.spawnManualCoalBallPublic(sl, from, dir);
            return;
        }

        if (!turret.consumeAmmoPublic(sl, false)) {
            sl.playSound(null, turret.blockPosition(), SoundEvents.DISPENSER_FAIL,
                    SoundSource.NEUTRAL, 0.7F, 1.2F);
            return;
        }
        int cd = switch (wid) {
            case GATLING, FLAME -> 2;
            case RIFLE -> 4;
            case HEAVY, ROCKET -> 8;
        };
        turret.setFireCooldownPublic(cd);
        turret.markManualFireTickPublic(sl.getGameTime());
        turret.setStatePublic(TurretState.ENGAGE);
        if (wid == TurretWeaponId.FLAME) {
            TurretBallistics.fireFlamethrower(sl, turret, camPos, dir, turret.getAmmoType(), operator);
        } else {
            TurretBallistics.fireManualRay(sl, turret, wid, turret.getAmmoType(), camPos, from, dir, 128.0D, operator);
            sl.playSound(null, turret.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST,
                    SoundSource.NEUTRAL, 0.9F, wid == TurretWeaponId.HEAVY ? 0.65F : 1.35F);
            Vec3 muzzle = from.add(dir.scale(1.1D));
            sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 3, 0.05, 0.05, 0.05, 0.02);
        }
    }

    public void spawnManualCoalBall(AbstractTurretEntity turret, ServerLevel sl, Vec3 defaultFrom, Vec3 dir) {
        Vec3 norm = dir.normalize();
        Vec3 camOrigin = manualCameraPosition(turret);
        Vec3 rayEnd = camOrigin.add(norm.scale(96.0D));
        var blockHit = sl.clip(new ClipContext(
                camOrigin, rayEnd,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                turret));
        Vec3 aimPoint = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;
        Vec3 fireVec = aimPoint.subtract(defaultFrom);
        Vec3 fireDir = fireVec.lengthSqr() > 1.0E-4D ? fireVec.normalize() : norm;

        CoalBallEntity coal = new CoalBallEntity(sl, turret);
        coal.setItem(new ItemStack(ModItems.COAL_BALL.get()));
        coal.setPos(defaultFrom.x, defaultFrom.y, defaultFrom.z);
        coal.setDeltaMovement(fireDir.scale(CoalBallEntity.TURRET_SPEED));
        coal.setOwner(turret);
        sl.addFreshEntity(coal);
        sl.playSound(null, turret.blockPosition(), SoundEvents.FIRECHARGE_USE,
                SoundSource.NEUTRAL, 0.95F, 0.72F + turret.getRandom().nextFloat() * 0.16F);
        Vec3 muzzle = defaultFrom.add(norm.scale(0.8D));
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 3, 0.08, 0.08, 0.08, 0.02);
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 4, 0.06, 0.06, 0.06, 0.03);
    }

    public void fireManualRocket(AbstractTurretEntity turret,
                                 @Nullable ServerPlayer operator,
                                 boolean guided,
                                 @Nullable TurretRocketKind kind,
                                 boolean topAttack,
                                 int lockTargetId,
                                 @Nullable Vec3 targetBlockPos) {
        if (!(turret.level() instanceof ServerLevel sl)) return;
        if (this.manualWeaponSwitchTicks > 0 || turret.isOverheatedLocked()) return;
        if (this.manualRocketFireCooldown > 0) return;

        TurretRocketKind resolvedKind = kind == null ? this.manualRocketKind : kind;
        boolean consumedFromBag = turret.consumeRocketFromInventoryPublic(sl, resolvedKind, true);
        if (!consumedFromBag && resolvedKind != TurretRocketKind.STANDARD_HE) {
            consumedFromBag = turret.consumeRocketFromInventoryPublic(sl, TurretRocketKind.STANDARD_HE, false);
        }
        if (!consumedFromBag) {
            sl.playSound(null, turret.blockPosition(), SoundEvents.DISPENSER_FAIL,
                    SoundSource.NEUTRAL, 0.8F, 1.1F);
            return;
        }
        turret.pushAmmoToClientPublic();
        this.manualRocketFireCooldown = 10;

        Vec3 from = turret.getEyePosition();
        Vec3 dir = computeAimDirection(turret);
        LivingEntity targetEntity = null;
        if (lockTargetId != -1) {
            Entity e = sl.getEntity(lockTargetId);
            if (e instanceof LivingEntity le && le.isAlive()) {
                targetEntity = le;
            }
        }
        TurretRocketManager.spawnRocket(
                sl, turret, resolvedKind,
                from, dir, guided, topAttack, targetEntity, targetBlockPos);
    }

    private static Vec3 computeAimDirection(AbstractTurretEntity turret) {
        float yawRad = (float) Math.toRadians(turret.getAimYaw());
        float pitchRad = (float) Math.toRadians(turret.getAimPitch());
        double cosP = Math.cos(pitchRad);
        return new Vec3(
                -Math.sin(yawRad) * cosP,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosP);
    }
}
