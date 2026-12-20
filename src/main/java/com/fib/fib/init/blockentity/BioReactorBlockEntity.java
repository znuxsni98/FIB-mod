package com.fib.fib.init.blockentity;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.ModBlockEntities;
import com.fib.fib.init.block.custom.BioReactorBlock;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.init.entity.custom.BioReactorSeatEntity;
import com.fib.fib.init.entity.custom.CryoCleanerEntity;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
import com.fib.fib.miscellaneous.turret.TurretAdvancements;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.CreateLang;
import net.createmod.catnip.lang.LangBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 生化反应炉方块实体（无损永续发电 + Forge Energy 输出 + Create 护目镜支持）。
 * <ul>
 *   <li>每台严格仅容纳 1 名体型满足 {@code width <= 1.0 && height <= 2.5} 的活体生物、女仆或玩家；</li>
 *   <li>玩家与车万女仆（{@code touhou_little_maid}）高额发电，村民/灾厄村民较高发电，Spore 真菌按阶层加成；</li>
 *   <li>任意生物或玩家成功并入时授予成就 {@code fib_mod:bio_reactor_grid}（「并入电网」）。</li>
 * </ul>
 */
public class BioReactorBlockEntity extends BlockEntity implements IHaveGoggleInformation {

    public static final ResourceLocation ADVANCEMENT_BIO_REACTOR_GRID =
            new ResourceLocation(FIBMod.MOD_ID, "bio_reactor_grid");

    public static final float MAX_ENTITY_WIDTH = 1.0F;
    public static final float MAX_ENTITY_HEIGHT = 2.5F;
    public static final int MAX_STORAGE = 60_000;
    public static final int PLAYER_GENERATION = 1600;
    public static final int MAID_BASE_GENERATION = 1500;
    private static final int MAX_GENERATION_CAP = 1800;

    private final ReactorEnergyStorage energyStorage = new ReactorEnergyStorage(MAX_STORAGE);
    private final LazyOptional<IEnergyStorage> energyCap = LazyOptional.of(() -> energyStorage);

    /** 存入的实体完整 NBT（非玩家） */
    @Nullable
    private CompoundTag storedEntityTag = null;
    private String storedEntityId = "";
    private String storedEntityName = "";
    private int currentGeneration = 0;

    /** 在线玩家坐入时的状态（不持久化，玩家下线或按 Shift 即退出） */
    @Nullable
    private UUID seatEntityUuid = null;
    private String seatedPlayerName = "";

    /** 客户端 BER 缓存实体（仅用于展示渲染） */
    @Nullable
    private Entity clientRenderEntity = null;
    private String clientRenderCacheKey = "";

    private int syncCooldown = 0;
    private int lastSyncedEnergy = -1;
    private int lastSyncedGen = -1;

    public BioReactorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BIO_REACTOR_BE.get(), pos, state);
    }

    private static final class ReactorEnergyStorage extends EnergyStorage {
        ReactorEnergyStorage(int capacity) {
            super(capacity, 0, capacity, 0);
        }

        void setEnergyStored(int energy) {
            this.energy = Math.max(0, Math.min(energy, capacity));
        }

        @Override
        public boolean canReceive() {
            return false;
        }
    }

    public boolean hasStoredEntity() {
        return storedEntityTag != null && !storedEntityId.isEmpty();
    }

    public boolean hasSeatedPlayer() {
        return !seatedPlayerName.isEmpty() && seatEntityUuid != null;
    }

    public boolean isOccupied() {
        return hasStoredEntity() || hasSeatedPlayer();
    }

    public int getCurrentGeneration() {
        return currentGeneration;
    }

    public int getEnergyStored() {
        return energyStorage.getEnergyStored();
    }

    public String getOccupantDisplayName() {
        if (!seatedPlayerName.isEmpty()) return seatedPlayerName;
        return storedEntityName;
    }

    // ==================== 每 Tick 发电与推送 ====================

    public void serverTick() {
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;

        // 1. 校验玩家座椅是否仍有人坐入
        if (seatEntityUuid != null) {
            Entity seat = sl.getEntity(seatEntityUuid);
            if (!(seat instanceof BioReactorSeatEntity) || !seat.isAlive() || !seat.isVehicle()) {
                seatEntityUuid = null;
                seatedPlayerName = "";
                if (!hasStoredEntity()) {
                    currentGeneration = 0;
                }
                updateLitState(sl, isOccupied());
                syncToClient();
            } else {
                Entity passenger = seat.getFirstPassenger();
                if (passenger instanceof Player p) {
                    seatedPlayerName = p.getName().getString();
                    currentGeneration = PLAYER_GENERATION;
                }
            }
        }

        // 2. 发电
        if (currentGeneration > 0) {
            int next = Math.min(MAX_STORAGE, energyStorage.getEnergyStored() + currentGeneration);
            energyStorage.setEnergyStored(next);
        }

        // 3. 向底部与水平四面推送 FE
        if (energyStorage.getEnergyStored() > 0) {
            pushEnergy(sl);
        }

        // 4. 节流同步客户端（供护目镜显示）
        syncCooldown++;
        if (syncCooldown >= 20) {
            syncCooldown = 0;
            if (lastSyncedEnergy != energyStorage.getEnergyStored() || lastSyncedGen != currentGeneration) {
                lastSyncedEnergy = energyStorage.getEnergyStored();
                lastSyncedGen = currentGeneration;
                syncToClient();
            }
        }
    }

    private void pushEnergy(ServerLevel sl) {
        Direction[] dirs = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (Direction dir : dirs) {
            if (energyStorage.getEnergyStored() <= 0) break;
            BlockEntity neighbor = sl.getBlockEntity(worldPosition.relative(dir));
            if (neighbor == null) continue;
            neighbor.getCapability(ForgeCapabilities.ENERGY, dir.getOpposite()).ifPresent(target -> {
                if (!target.canReceive()) return;
                int available = energyStorage.getEnergyStored();
                int accepted = target.receiveEnergy(available, false);
                if (accepted > 0) {
                    energyStorage.extractEnergy(accepted, false);
                }
            });
        }
    }

    // ==================== 玩家交互逻辑 ====================

    public InteractionResult handleInteract(ServerPlayer player, InteractionHand hand) {
        if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;

        // 情况 A：舱内已有玩家正在发电
        if (hasSeatedPlayer()) {
            player.displayClientMessage(Component.translatable(
                    "message.fib_mod.bio_reactor.occupied_player", seatedPlayerName, currentGeneration), true);
            return InteractionResult.SUCCESS;
        }

        // 情况 B：舱内已有生物
        if (hasStoredEntity()) {
            if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
                releaseStoredEntity(sl);
                player.displayClientMessage(Component.translatable("message.fib_mod.bio_reactor.released"), true);
                return InteractionResult.SUCCESS;
            }
            player.displayClientMessage(Component.translatable(
                    "message.fib_mod.bio_reactor.status", storedEntityName, currentGeneration), true);
            return InteractionResult.SUCCESS;
        }

        // 情况 C：反应炉为空 —— 1) 优先捕获玩家栓绳牵引的生物
        LivingEntity leashed = findLeashedCandidate(sl, player);
        if (leashed != null) {
            return tryInsertEntity(sl, player, leashed);
        }

        // 2) 潜行空手右键：捕获反应炉 3 格内最近的合法生物
        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
            LivingEntity nearby = findNearbyCandidate(sl, player);
            if (nearby != null) {
                return tryInsertEntity(sl, player, nearby);
            }
            player.displayClientMessage(Component.translatable("message.fib_mod.bio_reactor.no_mob_nearby"), true);
            return InteractionResult.SUCCESS;
        }

        // 3) 非潜行空手右键：玩家本人进入反应炉并入电网
        if (!player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
            return tryMountPlayer(sl, player);
        }

        return InteractionResult.PASS;
    }

    private InteractionResult tryInsertEntity(ServerLevel sl, ServerPlayer player, LivingEntity target) {
        if (!isAllowedEntityType(target)) {
            player.displayClientMessage(Component.translatable("message.fib_mod.bio_reactor.invalid_entity"), true);
            return InteractionResult.SUCCESS;
        }
        if (target.getBbWidth() > MAX_ENTITY_WIDTH || target.getBbHeight() > MAX_ENTITY_HEIGHT) {
            player.displayClientMessage(Component.translatable(
                    "message.fib_mod.bio_reactor.too_large",
                    String.format("%.2f", target.getBbWidth()),
                    String.format("%.2f", target.getBbHeight())), true);
            return InteractionResult.SUCCESS;
        }

        if (target instanceof Mob mob && mob.isLeashed()) {
            mob.dropLeash(true, !player.isCreative());
        }
        target.stopRiding();
        target.ejectPassengers();

        ResourceLocation typeKey = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
        if (typeKey == null) return InteractionResult.PASS;

        CompoundTag saved = new CompoundTag();
        target.saveWithoutId(saved);
        // 清理位置/维度相关动态字段，避免释放时瞬移
        saved.remove("Pos");
        saved.remove("Motion");
        saved.remove("UUID");

        this.storedEntityTag = saved;
        this.storedEntityId = typeKey.toString();
        this.storedEntityName = target.getDisplayName().getString();
        this.currentGeneration = computeGeneration(target);

        target.discard();
        updateLitState(sl, true);
        setChanged();
        syncToClient();

        sl.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9F, 1.15F);
        TurretAdvancements.grant(player, ADVANCEMENT_BIO_REACTOR_GRID);
        player.displayClientMessage(Component.translatable(
                "message.fib_mod.bio_reactor.inserted", storedEntityName, currentGeneration), true);
        return InteractionResult.SUCCESS;
    }

    private InteractionResult tryMountPlayer(ServerLevel sl, ServerPlayer player) {
        if (player.getBbWidth() > MAX_ENTITY_WIDTH || player.getBbHeight() > MAX_ENTITY_HEIGHT) {
            player.displayClientMessage(Component.translatable(
                    "message.fib_mod.bio_reactor.too_large",
                    String.format("%.2f", player.getBbWidth()),
                    String.format("%.2f", player.getBbHeight())), true);
            return InteractionResult.SUCCESS;
        }

        BioReactorSeatEntity seat = new BioReactorSeatEntity(sl, worldPosition);
        sl.addFreshEntity(seat);
        player.startRiding(seat, true);

        this.seatEntityUuid = seat.getUUID();
        this.seatedPlayerName = player.getName().getString();
        this.currentGeneration = PLAYER_GENERATION;

        updateLitState(sl, true);
        setChanged();
        syncToClient();

        sl.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9F, 1.2F);
        TurretAdvancements.grant(player, ADVANCEMENT_BIO_REACTOR_GRID);
        player.displayClientMessage(Component.translatable(
                "message.fib_mod.bio_reactor.player_connected", PLAYER_GENERATION), true);
        return InteractionResult.SUCCESS;
    }

    public void releaseOccupantOnBreak() {
        if (!(level instanceof ServerLevel sl)) return;
        if (seatEntityUuid != null) {
            Entity seat = sl.getEntity(seatEntityUuid);
            if (seat != null) {
                seat.ejectPassengers();
                seat.discard();
            }
            seatEntityUuid = null;
            seatedPlayerName = "";
        }
        if (hasStoredEntity()) {
            releaseStoredEntity(sl);
        }
    }

    private void releaseStoredEntity(ServerLevel sl) {
        if (storedEntityTag == null || storedEntityId.isEmpty()) return;

        Optional<EntityType<?>> typeOpt = EntityType.byString(storedEntityId);
        if (typeOpt.isPresent()) {
            Entity entity = typeOpt.get().create(sl);
            if (entity != null) {
                entity.load(storedEntityTag.copy());
                Direction facing = getBlockState().hasProperty(BioReactorBlock.FACING)
                        ? getBlockState().getValue(BioReactorBlock.FACING)
                        : Direction.NORTH;
                BlockPos outPos = worldPosition.relative(facing);
                entity.moveTo(outPos.getX() + 0.5D, outPos.getY() + 0.1D, outPos.getZ() + 0.5D,
                        facing.toYRot(), 0.0F);
                sl.addFreshEntity(entity);
            }
        }

        this.storedEntityTag = null;
        this.storedEntityId = "";
        this.storedEntityName = "";
        this.currentGeneration = 0;
        updateLitState(sl, false);
        setChanged();
        syncToClient();
        sl.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.85F, 1.0F);
    }

    private void updateLitState(ServerLevel sl, boolean lit) {
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos p = worldPosition.above(dy);
            BlockState s = sl.getBlockState(p);
            if (s.getBlock() instanceof BioReactorBlock && s.getValue(BioReactorBlock.LIT) != lit) {
                sl.setBlock(p, s.setValue(BioReactorBlock.LIT, lit), 3);
            }
        }
    }

    // ==================== 目标查找与发电量公式 ====================

    @Nullable
    private LivingEntity findLeashedCandidate(ServerLevel sl, Player player) {
        AABB box = new AABB(worldPosition).inflate(8.0D);
        List<Mob> mobs = sl.getEntitiesOfClass(Mob.class, box,
                m -> m.isAlive() && m.isLeashed() && m.getLeashHolder() == player);
        return mobs.stream()
                .min(Comparator.comparingDouble(m -> m.distanceToSqr(worldPosition.getX() + 0.5D,
                        worldPosition.getY() + 1.0D, worldPosition.getZ() + 0.5D)))
                .orElse(null);
    }

    @Nullable
    private LivingEntity findNearbyCandidate(ServerLevel sl, Player player) {
        AABB box = new AABB(worldPosition).inflate(3.0D);
        List<LivingEntity> list = sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != player && !(e instanceof Player) && isAllowedEntityType(e));
        return list.stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(worldPosition.getX() + 0.5D,
                        worldPosition.getY() + 1.0D, worldPosition.getZ() + 0.5D)))
                .orElse(null);
    }

    public static boolean isAllowedEntityType(LivingEntity entity) {
        if (entity instanceof AbstractTurretEntity) return false;
        if (entity.getType().is(Tags.EntityTypes.BOSSES)) return false;
        return true;
    }

    /** 判断是否为车万女仆（Touhou Little Maid）模组的女仆实体（零硬依赖）。 */
    public static boolean isTouhouLittleMaid(LivingEntity entity) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        return id != null && "touhou_little_maid".equals(id.getNamespace()) && id.getPath().contains("maid");
    }

    public static int computeGeneration(LivingEntity entity) {
        if (entity instanceof Player) {
            return PLAYER_GENERATION;
        }
        int base;
        if (isTouhouLittleMaid(entity)) {
            base = MAID_BASE_GENERATION;
        } else if (SporeHierarchy.isSporeMob(entity)) {
            int tier = SporeHierarchy.getMobTier(entity);
            base = switch (tier) {
                case SporeHierarchy.TIER_INFECTED -> 550;
                case SporeHierarchy.TIER_EVOLVED -> 900;
                default -> 1300;
            };
        } else if (entity instanceof AbstractIllager || entity instanceof FungalCultistEntity) {
            base = 820;
        } else if (entity instanceof AbstractVillager || entity instanceof CryoCleanerEntity) {
            base = 760;
        } else if (entity instanceof Enemy) {
            base = 320;
        } else {
            base = 180;
        }
        int hpBonus = Math.min(180, (int) (entity.getMaxHealth() * 3.0F));
        return Math.min(MAX_GENERATION_CAP, base + hpBonus);
    }

    // ==================== 客户端 BER 缓存实体 ====================

    @Nullable
    public Entity getOrCreateClientRenderEntity() {
        if (level == null || !level.isClientSide || storedEntityTag == null || storedEntityId.isEmpty()) {
            clientRenderEntity = null;
            clientRenderCacheKey = "";
            return null;
        }
        String key = storedEntityId + "|" + storedEntityName;
        if (clientRenderEntity != null && key.equals(clientRenderCacheKey)) {
            return clientRenderEntity;
        }
        Optional<EntityType<?>> typeOpt = EntityType.byString(storedEntityId);
        if (typeOpt.isEmpty()) {
            clientRenderEntity = null;
            return null;
        }
        Entity created = typeOpt.get().create(level);
        if (created != null) {
            try {
                created.load(storedEntityTag.copy());
            } catch (Throwable ignored) {
            }
            created.setYRot(0.0F);
            created.setXRot(0.0F);
            created.setYHeadRot(0.0F);
            clientRenderEntity = created;
            clientRenderCacheKey = key;
        }
        return clientRenderEntity;
    }

    // ==================== NBT / Capability / 同步 ====================

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putInt("CurrentGen", currentGeneration);
        if (storedEntityTag != null && !storedEntityId.isEmpty()) {
            tag.put("StoredEntity", storedEntityTag);
            tag.putString("StoredEntityId", storedEntityId);
            tag.putString("StoredEntityName", storedEntityName);
        }
        if (!seatedPlayerName.isEmpty()) {
            tag.putString("SeatedPlayerName", seatedPlayerName);
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        energyStorage.setEnergyStored(tag.getInt("Energy"));
        currentGeneration = tag.getInt("CurrentGen");
        if (tag.contains("StoredEntity", 10) && tag.contains("StoredEntityId")) {
            storedEntityTag = tag.getCompound("StoredEntity");
            storedEntityId = tag.getString("StoredEntityId");
            storedEntityName = tag.getString("StoredEntityName");
        } else {
            storedEntityTag = null;
            storedEntityId = "";
            storedEntityName = "";
            clientRenderEntity = null;
        }
        seatedPlayerName = tag.getString("SeatedPlayerName");
    }

    @Override
    public @NotNull CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        saveAdditional(tag);
        return tag;
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY && side != Direction.UP) {
            return energyCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyCap.invalidate();
    }

    // ==================== Create 工程师护目镜信息 ====================

    private static LangBuilder lang() {
        return new LangBuilder(FIBMod.MOD_ID);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        lang().translate("gui.goggles.bio_reactor.stats").forGoggles(tooltip);

        String occupant = getOccupantDisplayName();
        lang().translate("gui.goggles.bio_reactor.occupant").style(ChatFormatting.GRAY)
                .space()
                .add(occupant.isEmpty()
                        ? lang().translate("gui.goggles.bio_reactor.empty").style(ChatFormatting.DARK_GRAY)
                        : lang().text(occupant).style(ChatFormatting.GREEN))
                .forGoggles(tooltip, 1);

        lang().translate("gui.goggles.generation").style(ChatFormatting.GRAY)
                .space()
                .add(CreateLang.number(currentGeneration).style(ChatFormatting.AQUA))
                .space()
                .add(lang().translate("generic.unit.fe_per_tick").style(ChatFormatting.GOLD))
                .forGoggles(tooltip, 1);

        lang().translate("gui.goggles.energy").style(ChatFormatting.GRAY)
                .space()
                .add(CreateLang.number(energyStorage.getEnergyStored()).style(ChatFormatting.AQUA))
                .text(ChatFormatting.DARK_GRAY, " / ")
                .add(CreateLang.number(MAX_STORAGE).style(ChatFormatting.DARK_GRAY))
                .space()
                .add(lang().translate("generic.unit.fe").style(ChatFormatting.GOLD))
                .forGoggles(tooltip, 1);

        return true;
    }
}
