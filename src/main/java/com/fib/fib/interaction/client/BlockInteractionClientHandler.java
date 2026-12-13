package com.fib.fib.interaction.client;

import com.fib.fib.FIBMod;
import com.fib.fib.interaction.BlockInteractionRegistry;
import com.fib.fib.interaction.BlockInteractionRule;
import com.fib.fib.interaction.network.BlockInteractionActionC2SPacket;
import com.fib.fib.network.ModMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端交互控制器：负责按住右键发起、松手/移开准星/切物品中断、粒子爆发与驱动 {@link PlayerAnimatorBridge}。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class BlockInteractionClientHandler {

    private static final double MAX_CLIENT_DIST_SQR = 36.0D; // 6.0 blocks
    private static final DustParticleOptions BLOOD_PARTICLE = new DustParticleOptions(new Vector3f(0.68F, 0.06F, 0.08F), 0.9F);
    private static final DustParticleOptions SPORE_PARTICLE = new DustParticleOptions(new Vector3f(0.55F, 0.72F, 0.22F), 0.85F);

    public static final class ClientActiveState {
        public final int playerEntityId;
        public final BlockPos pos;
        @Nullable
        public final BlockInteractionRule rule;
        public final int durationTicks;
        public int elapsedTicks = 0;
        public int heldSlot = -1;

        ClientActiveState(int playerEntityId, BlockPos pos, @Nullable BlockInteractionRule rule,
                          int durationTicks, int heldSlot) {
            this.playerEntityId = playerEntityId;
            this.pos = pos.immutable();
            this.rule = rule;
            this.durationTicks = Math.max(1, durationTicks);
            this.heldSlot = heldSlot;
        }
    }

    private static final Map<Integer, ClientActiveState> ACTIVE_BY_ENTITY = new ConcurrentHashMap<>();
    private static long lastStartAttemptMs = 0L;

    @Nullable
    public static ClientActiveState getLocalActive() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        return ACTIVE_BY_ENTITY.get(player.getId());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || event.getEntity() != player || mc.screen != null) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockState state = event.getLevel().getBlockState(pos);
        ItemStack held = player.getMainHandItem();

        BlockInteractionRule rule = BlockInteractionRegistry.INSTANCE.findMatchingRule(
                event.getLevel(), pos, state, player, held
        );
        if (rule == null) return;

        // 拦截原版右键，交由按住读条流程处理
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);

        // 若已经在交互同一个方块，不重复发 START
        ClientActiveState existing = ACTIVE_BY_ENTITY.get(player.getId());
        if (existing != null && existing.pos.equals(pos)) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastStartAttemptMs < 150L) {
            return;
        }
        lastStartAttemptMs = now;

        ModMessages.sendToServer(new BlockInteractionActionC2SPacket(
                BlockInteractionActionC2SPacket.Action.START, pos, rule.id
        ));
    }

    /**
     * 接收服务端状态广播：启动或停止指定玩家（本人或队友）的交互状态与 playerAnimator 动画。
     */
    public static void handleStatePacket(int playerEntityId, boolean active, @Nullable BlockPos pos,
                                         @Nullable ResourceLocation ruleId, int durationTicks,
                                         @Nullable ResourceLocation animationId) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        Entity entity = level.getEntity(playerEntityId);
        if (!active) {
            ACTIVE_BY_ENTITY.remove(playerEntityId);
            if (entity instanceof AbstractClientPlayer clientPlayer) {
                PlayerAnimatorBridge.stop(clientPlayer);
            }
            return;
        }

        if (pos == null) return;
        BlockInteractionRule rule = ruleId != null ? BlockInteractionRegistry.INSTANCE.getRule(true, ruleId) : null;
        int heldSlot = (mc.player != null && mc.player.getId() == playerEntityId)
                ? mc.player.getInventory().selected
                : -1;

        ACTIVE_BY_ENTITY.put(playerEntityId, new ClientActiveState(
                playerEntityId, pos, rule, durationTicks, heldSlot
        ));

        if (entity instanceof AbstractClientPlayer clientPlayer) {
            ResourceLocation anim = animationId != null ? animationId : (rule != null ? rule.animation : null);
            PlayerAnimatorBridge.play(clientPlayer, anim);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer localPlayer = mc.player;
        if (level == null || localPlayer == null) {
            ACTIVE_BY_ENTITY.clear();
            return;
        }

        // 1. 校验本地玩家是否继续满足按住条件
        ClientActiveState local = ACTIVE_BY_ENTITY.get(localPlayer.getId());
        if (local != null) {
            if (shouldCancelLocal(mc, localPlayer, local)) {
                ACTIVE_BY_ENTITY.remove(localPlayer.getId());
                PlayerAnimatorBridge.stop(localPlayer);
                ModMessages.sendToServer(new BlockInteractionActionC2SPacket(
                        BlockInteractionActionC2SPacket.Action.CANCEL, local.pos, null
                ));
            }
        }

        // 2. 推进进度并生成粒子（本人 + 周围可见队友）
        Iterator<Map.Entry<Integer, ClientActiveState>> it = ACTIVE_BY_ENTITY.entrySet().iterator();
        while (it.hasNext()) {
            ClientActiveState state = it.next().getValue();
            Entity entity = level.getEntity(state.playerEntityId);
            if (entity == null || !entity.isAlive()) {
                it.remove();
                continue;
            }
            state.elapsedTicks = Math.min(state.durationTicks, state.elapsedTicks + 1);
            if (state.elapsedTicks % 3 == 0) {
                spawnProgressParticles(level, state);
            }
        }
    }

    private static boolean shouldCancelLocal(Minecraft mc, LocalPlayer player, ClientActiveState state) {
        if (mc.screen != null || !player.isAlive()) return true;
        if (!mc.options.keyUse.isDown()) return true;
        if (player.getInventory().selected != state.heldSlot) return true;
        if (state.rule != null && state.rule.requireSneak && !player.isShiftKeyDown()) return true;
        if (player.distanceToSqr(Vec3.atCenterOf(state.pos)) > MAX_CLIENT_DIST_SQR) return true;

        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK) {
            return true;
        }
        return !bhr.getBlockPos().equals(state.pos);
    }

    private static void spawnProgressParticles(ClientLevel level, ClientActiveState state) {
        BlockState blockState = level.getBlockState(state.pos);
        if (blockState.isAir()) return;

        BlockInteractionRule.ParticleStyle style = state.rule != null
                ? state.rule.particle
                : BlockInteractionRule.ParticleStyle.BLOCK;

        ParticleOptions option = switch (style) {
            case SPARK -> ParticleTypes.ELECTRIC_SPARK;
            case BLOOD -> BLOOD_PARTICLE;
            case SPORE -> SPORE_PARTICLE;
            case FROST -> ParticleTypes.SNOWFLAKE;
            case SMOKE -> ParticleTypes.SMOKE;
            case BLOCK -> new BlockParticleOption(ParticleTypes.BLOCK, blockState);
        };

        double cx = state.pos.getX() + 0.5D;
        double cy = state.pos.getY() + 0.55D;
        double cz = state.pos.getZ() + 0.5D;
        for (int i = 0; i < 3; i++) {
            double ox = (level.random.nextDouble() - 0.5D) * 0.7D;
            double oy = (level.random.nextDouble() - 0.5D) * 0.5D;
            double oz = (level.random.nextDouble() - 0.5D) * 0.7D;
            double vx = (level.random.nextDouble() - 0.5D) * 0.08D;
            double vy = 0.04D + level.random.nextDouble() * 0.06D;
            double vz = (level.random.nextDouble() - 0.5D) * 0.08D;
            level.addParticle(option, cx + ox, cy + oy, cz + oz, vx, vy, vz);
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE_BY_ENTITY.clear();
    }
}
