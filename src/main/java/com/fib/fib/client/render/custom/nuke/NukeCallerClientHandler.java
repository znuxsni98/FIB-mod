package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.CallerInputPacket;
import com.fib.fib.network.packet.CallerTargetPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 呼叫器的客户端行为：高空自由视角锁定。
 *
 * <p>与「垂直俯视」不同，这里是类似自由视角模组的独立相机：</p>
 * <ul>
 *   <li>相机悬在玩家上方 {@link #height} 格，朝向完全由鼠标自由控制（可斜看、平视）</li>
 *   <li>WASD 平移的是<b>相机</b>，玩家本人站在原地不动</li>
 *   <li>滚轮调整相机高度，空格 / Shift 微调升降</li>
 *   <li>按住右键：在相机指向的方块上累计锁定进度，满 5 秒完成锁定</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class NukeCallerClientHandler {

    /** 相机最高高度。 */
    public static final double MAX_HEIGHT = 200.0D;
    /** 默认高度。 */
    public static final double DEFAULT_HEIGHT = 48.0D;
    /** 基础平移速度（格/tick）。 */
    private static final double PAN_SPEED = 0.35D;
    /** 按住冲刺键时的倍率（旁观模式手感）。 */
    private static final double PAN_SPRINT_MULTIPLIER = 3.0D;
    /** 相机离玩家的最大水平距离。 */
    private static final double MAX_PAN_DISTANCE = 256.0D;
    /** 自由视角固定垂直向下（MC 约定：+90 是低头看脚下）。 */
    public static final float FIXED_PITCH = 90.0F;

    // ------------------------------------------------------------------
    // 爆炸高度（由滚轮调节）
    // ------------------------------------------------------------------

    /** 爆炸高度上限：地表以上 320 格。 */
    public static final int MAX_BLAST_HEIGHT = 320;
    /** 滚轮每格的调节步长。 */
    private static final int BLAST_HEIGHT_STEP = 4;

    /** 当前设定的爆炸高度（相对地表）。 */
    public static int blastHeight = 0;
    /** 相机所在列的地表 Y（客户端按射线求得）。 */
    public static int groundY = 63;
    /** 是否已求得地表高度。 */
    public static boolean groundKnown = false;

    /** 自由视角是否开启。 */
    public static boolean freeCam = false;
    /** 相机高度（相对玩家 Y）。 */
    public static double height = DEFAULT_HEIGHT;

    /**
     * 相机的<b>绝对世界坐标</b>。
     *
     * <p>之前存的是「相对玩家的偏移」，每 tick 用 {@code player.getY() + height} 重算，
     * 于是玩家自己的重力、台阶、碰撞、甚至站在方块边缘的微小位移都会带着相机一起抖，
     * 手感就像「踩在屏障上」。</p>
     *
     * <p>改成绝对坐标后，相机完全脱离玩家实体——这才是旁观模式的手感。</p>
     */
    private static double camX;
    private static double camY;
    private static double camZ;

    /** 平滑插值用的上一帧相机位置（避免 tick 离散造成顿挫）。 */
    private static double prevCamX;
    private static double prevCamY;
    private static double prevCamZ;
    /** 相机自身的观察方向（由鼠标驱动）。 */
    private static float camYaw;
    private static float camPitch;

    /** 服务端同步的锁定进度（0~100）。 */
    public static int lockProgress = 0;
    /** 服务端是否认为正在锁定。 */
    public static boolean lockActive = false;
    /** 核弹剩余 tick；-1 表示当前没有倒计时。 */
    public static int countdownTicks = -1;
    /** 当前相机指向的方块。 */
    public static BlockPos aimPos = null;

    /** 上一 tick 是否按住右键，用于检测按下/松开沿。 */
    private static boolean lastRightDown = false;
    /** 是否正处于「长按锁定中」（按下时目标有效才开始）。 */
    private static boolean holding = false;
    /**
     * 自由视角下由 {@link #onMouseButton} 自己维护的右键按下状态。
     *
     * <p><b>不能读 {@code options.keyUse.isDown()}</b>：那个状态由
     * {@code MouseHandler} 更新，而我们在 {@code MouseButton.Pre} 里取消了事件，
     * {@code keyUse} 永远不会变成按下——这就是「俯视下锁不定」的根因。</p>
     */
    private static boolean rightMouseDown = false;

    /** 客户端自己累计的长按 tick 数。 */
    private static int heldTicks = 0;
    /** 锁定所需 tick（5 秒），与服务端 LOCK_TICKS 保持一致。 */
    private static final int LOCK_TICKS = 100;
    /** 进入自由视角前玩家的原始朝向，用于退出时恢复。 */
    private static float savedYaw;
    private static float savedPitch;
    /** 自由视角期间锁定的玩家朝向（每 tick 还原到这个值）。 */
    private static float lockedYaw;
    private static float lockedPitch;

    // ==================================================================
    // 按键
    // ==================================================================

    /** 供 KubeJS 路由层查询当前是否处于核弹高空自由视角 */
    public static boolean isTopdown() {
        return freeCam;
    }

    /** 供 KubeJS 路由层与其它上下文查询当前是否手持核弹呼叫器 */
    public static boolean isHoldingCaller(@Nullable Player player) {
        return player != null && holdingCaller(player);
    }

    /** 核弹呼叫器上下文：持握呼叫器或处于自由视角且未打开界面时生效 */
    public static final IKeyConflictContext NUKE_CALLER_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.screen == null && (freeCam || holdingCaller(mc.player));
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    /** 核弹自由视角专属上下文：仅在 freeCam 开启且未打开界面时生效，避免 Space/LShift 与跳跃/潜行报红 */
    public static final IKeyConflictContext NUKE_FREECAM_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.screen == null && freeCam;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    public static final KeyMapping KEY_FREECAM = new KeyMapping(
            "key.fib_mod.nuke_topdown",
            NUKE_CALLER_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.fib_mod"
    );

    /**
     * 相机上升。
     *
     * <p>以前直接读 {@code mc.options.keyJump} / {@code keyShift}，问题是：</p>
     * <ul>
     *   <li>玩家把「跳跃」改成别的键时，HUD 上写的仍是「空格」，文案与实际不符；</li>
     *   <li>这两个键不能独立于「跳跃/潜行」重绑，想用别的键升相机做不到；</li>
     *   <li>潜行键往往还绑着「Shift 疾行」，一边降高度一边加速，手感很怪。</li>
     * </ul>
     * <p>现在给自由视角单独一对可重绑的键，默认仍是空格 / Shift，
     * HUD 提示也从这两个 KeyMapping 里实时取名字，永远不会对不上。</p>
     */
    public static final KeyMapping KEY_CAM_UP = new KeyMapping(
            "key.fib_mod.nuke_cam_up",
            NUKE_FREECAM_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_SPACE,
            "key.categories.fib_mod"
    );

    /** 相机下降，见 {@link #KEY_CAM_UP}。 */
    public static final KeyMapping KEY_CAM_DOWN = new KeyMapping(
            "key.fib_mod.nuke_cam_down",
            NUKE_FREECAM_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_SHIFT,
            "key.categories.fib_mod"
    );

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModBusEvents {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(KEY_FREECAM);
            event.register(KEY_CAM_UP);
            event.register(KEY_CAM_DOWN);
        }
    }

    // ==================================================================
    // 按键名（给 HUD 用，保证文本与实际绑定一致）
    // ==================================================================

    /** 取某个按键当前绑定的显示名，例如「空格」「V」。 */
    public static String keyName(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().getString();
    }

    // ==================================================================
    // 每 tick
    // ==================================================================

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            resetState();
            return;
        }

        if (!holdingCaller(player)) {
            if (freeCam) {
                exitFreeCam();
            }
            lockProgress = 0;
            lockActive = false;
            aimPos = null;
            return;
        }

        // V 开关自由视角（原 Z 与钩爪枪的攀爬键冲突）
        while (KEY_FREECAM.consumeClick()) {
            com.fib.fib.miscellaneous.nuke.CallerLog.log(
                    "按键 V：freeCam {} -> {}", freeCam, !freeCam);
            if (freeCam) {
                exitFreeCam();
            } else {
                enterFreeCam(player);
            }
        }

        if (!freeCam) {
            // 普通视角也要算指向：否则 HUD 永远显示「没有方块」
            updateAimVanilla(mc, player);
            handleRightClick(mc, false);
            return;
        }

        absorbPlayerTurn(player);
        // 保存上一 tick 位置用于插值
        prevCamX = camX;
        prevCamY = camY;
        prevCamZ = camZ;
        updateCameraMovement(mc);
        updateAim(mc, player);
        handleRightClick(mc, true);
    }

    /**
     * 普通视角下的指向计算：直接用玩家视线做一次标准拾取。
     *
     * <p>之前 {@code aimPos} 只在自由视角里更新，普通视角下一直是 null，
     * 所以「对着脚下的实心方块」也显示「没有目标」。</p>
     */
    private static void updateAimVanilla(Minecraft mc, Player player) {
        ClientLevel level = mc.level;
        if (level == null) {
            aimPos = null;
            return;
        }
        // 玩家视线最长 512 格，和自由视角保持一致
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(512.0D));
        BlockHitResult hit = level.clip(new ClipContext(eye, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            aimPos = hit.getBlockPos();
        } else {
            aimPos = null;
        }
    }

    /**
     * 把鼠标对玩家的转向「吃掉」，转交给相机。
     *
     * <p>原版鼠标在 {@code MouseHandler.turnPlayer()} 里直接改玩家的 yaw/pitch。
     * 这里每 tick 对比玩家当前朝向与我们锁定的朝向，求出这一 tick 的增量，
     * 把它加到相机角度上，然后把玩家朝向还原。</p>
     *
     * <p>为什么放在 tick 而不是 mixin：不依赖任何映射名，
     * 也不会和其它改视角的模组抢注入点；哪怕中途有别的模组也改玩家朝向，
     * 结果也只是我们多吃了那点位移。</p>
     */
    private static void absorbPlayerTurn(Player player) {
        float dyaw = player.getYRot() - lockedYaw;
        float dpitch = player.getXRot() - lockedPitch;

        // 忽略过大的跳变（例如传送、/tp 修改视角），避免相机被瞬间拉飞
        if (Math.abs(dyaw) < 180.0F && Math.abs(dpitch) < 180.0F) {
            if (dyaw != 0.0F || dpitch != 0.0F) {
                rotateCamera(dyaw, dpitch);
            }
        }

        // 还原玩家朝向，并在服务端视角上也不让它转动
        player.setYRot(lockedYaw);
        player.setXRot(lockedPitch);
        player.yRotO = lockedYaw;
        player.xRotO = lockedPitch;
    }

    private static boolean holdingCaller(Player player) {
        return player.getMainHandItem().is(ModItems.NUKE_CALLER.get())
                || player.getOffhandItem().is(ModItems.NUKE_CALLER.get());
    }

    /**
     * WASD 平移相机（玩家原地不动），空格 / Shift 升降。
     *
     * <p>只改相机自己的 {@code offsetX}/{@code offsetZ}（局部变量），
     * 不碰玩家实体的坐标，所以不会出现「移动的还是玩家」。</p>
     */
    private static void updateCameraMovement(Minecraft mc) {
        double forward = 0.0D;
        double strafe = 0.0D;
        if (mc.options.keyUp.isDown()) forward += 1.0D;
        if (mc.options.keyDown.isDown()) forward -= 1.0D;
        if (mc.options.keyLeft.isDown()) strafe -= 1.0D;
        if (mc.options.keyRight.isDown()) strafe += 1.0D;

        if (forward != 0.0D || strafe != 0.0D) {
            double len = Math.sqrt(forward * forward + strafe * strafe);
            forward /= len;
            strafe /= len;

            // 按相机当前 yaw 计算世界方向（MC 约定：yaw=0 时看向 +Z）
            double rad = Math.toRadians(camYaw);
            double sin = Math.sin(rad);
            double cos = Math.cos(rad);

            double dx = -sin * forward - cos * strafe;
            double dz = cos * forward - sin * strafe;

            double speed = PAN_SPEED;
            if (mc.options.keySprint.isDown()) {
                speed *= PAN_SPRINT_MULTIPLIER;
            }
            camX += dx * speed;
            camZ += dz * speed;
        }

        // 垂直移动：用自由视角自己的键，不再借「跳跃/潜行」
        double vertical = 0.0D;
        if (KEY_CAM_UP.isDown()) vertical += 1.0D;
        if (KEY_CAM_DOWN.isDown()) vertical -= 1.0D;
        if (vertical != 0.0D) {
            double speed = PAN_SPEED;
            if (mc.options.keySprint.isDown()) {
                speed *= PAN_SPRINT_MULTIPLIER;
            }
            camY += vertical * speed;
        }

        clampPan(mc.player);
    }

    /** 把相机限制在玩家周围 {@link #MAX_PAN_DISTANCE} 内（防止飞出加载区）。 */
    private static void clampPan(Player player) {
        if (player == null) {
            return;
        }
        double offsetX = camX - player.getX();
        double offsetZ = camZ - player.getZ();
        double distSqr = offsetX * offsetX + offsetZ * offsetZ;
        if (distSqr > MAX_PAN_DISTANCE * MAX_PAN_DISTANCE) {
            double scale = MAX_PAN_DISTANCE / Math.sqrt(distSqr);
            // 回写到绝对坐标（改局部变量不会生效）
            camX = player.getX() + offsetX * scale;
            camZ = player.getZ() + offsetZ * scale;
        }
    }

    /**
     * 从相机位置垂直向下做射线，找出指向的方块。
     *
     * <p>几个关键点：</p>
     * <ul>
     *   <li>射线<b>长度 512 格</b>，足够覆盖 200 格的最高相机高度；</li>
     *   <li>用 {@link ClipContext.Block#COLLIDER} 而不是 OUTLINE——
     *       OUTLINE 会把没有碰撞箱的方块（草、花、火把、雪层）判成 MISS，
     *       这正是「鼠标对着地方还有方块却显示没目标」的原因；</li>
     *   <li>找到的方块如果是空气/液体，就再往下补一层，保证总有一个实体方块。</li>
     * </ul>
     */
    /**
     * 从相机位置垂直向下求「指向的地表」。
     *
     * <p>几个关键点：</p>
     * <ul>
     *   <li>射线<b>长度 512 格</b>，足够覆盖 200 格的最高相机高度；</li>
     *   <li>用 {@link ClipContext.Block#COLLIDER} 而不是 OUTLINE——
     *       OUTLINE 会把没有碰撞箱的方块（草、花、火把、雪层）判成 MISS；</li>
     *   <li><b>{@code groundY} 用原版高度图单独求</b>，不直接用射线命中的方块 Y。
     *       射线会打中树叶、屋顶、树干，那样「爆炸高度 +0 格」就会从树顶起爆。</li>
     * </ul>
     */
    private static void updateAim(Minecraft mc, Player player) {
        ClientLevel level = mc.level;
        if (level == null) {
            aimPos = null;
            return;
        }
        Vec3 eye = cameraPosition(player);
        // 自由视角固定垂直向下
        Vec3 end = eye.add(0.0D, -512.0D, 0.0D);

        BlockHitResult hit = level.clip(new ClipContext(eye, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));

        if (hit.getType() == HitResult.Type.BLOCK) {
            aimPos = hit.getBlockPos();
            updateGroundY(level, aimPos);
            return;
        }

        // 没打到碰撞箱（例如正对着水面/岩浆或打到世界底部）：退化为逐格向下找
        BlockPos.MutableBlockPos pos = BlockPos.containing(eye).mutable();
        int minY = level.getMinBuildHeight();
        while (pos.getY() >= minY) {
            BlockPos immutable = pos.immutable();
            if (!level.getBlockState(immutable).isAir()) {
                aimPos = immutable;
                updateGroundY(level, immutable);
                return;
            }
            pos.move(0, -1, 0);
        }
        aimPos = null;
    }

    /**
     * 求该列真正的地表 Y，供「爆炸高度 +N 格」与范围圈使用。
     *
     * <p>用原版 {@code MOTION_BLOCKING_NO_LEAVES} 高度图：它会跳过树叶、花草、雪层，
     * 只保留踩得住的地面，因此结果和原版对「地表」的理解一致。
     * 之前直接用射线命中的方块 Y，于是在树林里瞄准时地表会被算到树冠上。</p>
     */
    private static void updateGroundY(ClientLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            groundKnown = false;
            return;
        }
        int top = level.getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                pos.getX(), pos.getZ());
        groundY = Math.max(level.getMinBuildHeight(), top - 1);
        groundKnown = true;
    }

    /**
     * 右键长按：<b>进度完全由客户端 tick 累计</b>，不依赖原版「使用物品」。
     *
     * <p>原版 {@code useItemRemaining} 会因为手臂动画/同步延迟提前归零，
     * 导致进度刚走到 5% 就断。这里改为：</p>
     * <ol>
     *   <li>按住时每 tick 由客户端自己 {@code heldTicks++}，进度本地算出；</li>
     *   <li>按住期间持续上报指向（服务端据此校验目标有效性）；</li>
     *   <li>松开或松开瞬间未满 5 秒 → 发 RELEASE，服务端清零。</li>
     * </ol>
     *
     * @param blockVanilla 是否屏蔽原版右键效果（自由视角下屏蔽，普通视角不屏蔽）
     */
    private static void handleRightClick(Minecraft mc, boolean blockVanilla) {
        // 自由视角用自维护状态；普通视角用原版按键状态
        boolean rightDown = freeCam ? rightMouseDown : mc.options.keyUse.isDown();

        // 按下沿
        if (rightDown && !lastRightDown) {
            heldTicks = 0;
            // 按下就进入「按住」状态，不管当前有没有指向。
            // 之前写成 holding = aimPos != null，俯视下偶尔取不到指向时
            // 就完全不会开始，进度条自然一动不动。
            holding = true;
            ModMessages.sendToServer(new CallerInputPacket(CallerInputPacket.ACTION_PRESS));
        }

        // 按住期间：本地累计只用于「立即有反应」，不覆盖服务端的权威值
        if (rightDown && holding) {
            if (aimPos != null) {
                heldTicks++;
                ModMessages.sendToServer(new CallerTargetPacket(aimPos, blastHeight));
                if (heldTicks % 20 == 0) {
                    com.fib.fib.miscellaneous.nuke.CallerLog.log(
                            "上报目标 {} held={} blastH={} freeCam={}",
                            aimPos, heldTicks, blastHeight, freeCam);
                }
            }
            // 取两者较大值：画面只前进不回退，服务端包到了会把它拉回真实值
            int local = Math.min(100, heldTicks * 100 / LOCK_TICKS);
            lockProgress = Math.max(lockProgress, local);
            lockActive = true;
        }

        // 松开沿
        if (!rightDown && lastRightDown) {
            if (holding) {
                ModMessages.sendToServer(new CallerInputPacket(CallerInputPacket.ACTION_RELEASE));
            }
            holding = false;
            // 没走满 5 秒：进度归零（走满了服务端已回 100 并进入倒计时）
            if (heldTicks < LOCK_TICKS) {
                lockProgress = 0;
            }
            heldTicks = 0;
            lockActive = false;
        }

        lastRightDown = rightDown;
    }

    // ==================================================================
    // 相机几何
    // ==================================================================

    /** 相机世界坐标。 */
    public static Vec3 cameraPosition(Player player) {
        return new Vec3(camX, camY, camZ);
    }

    /**
     * 带插值的相机位置，供渲染阶段使用。
     *
     * <p>tick 频率是 20Hz，而渲染是 60+Hz。直接用 tick 位置会在屏幕上表现为顿挫，
     * 这里按 {@code partialTick} 在上一 tick 与当前 tick 之间线性插值。</p>
     */
    public static Vec3 cameraPositionInterpolated(Player player, float partialTick) {
        return new Vec3(
                Mth.lerp(partialTick, prevCamX, camX),
                Mth.lerp(partialTick, prevCamY, camY),
                Mth.lerp(partialTick, prevCamZ, camZ));
    }

    /** 相机朝向单位向量。 */
    public static Vec3 cameraLookVector() {
        float pitchRad = (float) Math.toRadians(camPitch);
        float yawRad = (float) Math.toRadians(camYaw);
        float cosPitch = (float) Math.cos(pitchRad);
        return new Vec3(-Math.sin(yawRad) * cosPitch,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosPitch);
    }

    /**
     * 鼠标位移只转相机、不转玩家。
     *
     * <p>只转 yaw：自由视角固定垂直向下看，鼠标不改变俯仰角。</p>
     *
     * @param yawDelta   水平位移（与 {@code LocalPlayer.turn} 的量纲一致）
     * @param pitchDelta 垂直位移（忽略）
     */
    public static void rotateCamera(float yawDelta, float pitchDelta) {
        camYaw += yawDelta;
    }

    public static float camYaw() {
        return camYaw;
    }

    public static float camPitch() {
        return camPitch;
    }

    // ==================================================================
    // 滚轮缩放
    // ==================================================================

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!freeCam) {
            return;
        }
        // 已打开任何 GUI（ESC 菜单、背包）时不要吞事件，否则界面里的滚轮会失灵
        if (Minecraft.getInstance().screen != null) {
            return;
        }
        // 滚轮改调「爆炸高度」：0（正好在地表）~ 320 格
        int delta = (int) Math.signum(event.getScrollDelta()) * BLAST_HEIGHT_STEP;
        blastHeight = Math.max(0, Math.min(MAX_BLAST_HEIGHT, blastHeight + delta));
        event.setCanceled(true);
    }

    /** 爆炸中心的实际世界 Y：地表高度 + 设定高度。 */
    public static double blastCenterY() {
        return groundY + 1.0D + blastHeight;
    }

    /**
     * 相机在世界里的实际 Y，供范围圈做透视投影。
     *
     * <p>直接用玩家坐标 + 相机高度，而不是从 {@code Camera} 反查——
     * 后者在 mixin 之外拿不到稳定值，而这里两者数值本就一致。</p>
     */
    public static double eyeYForProjection() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return groundY + height;
        }
        return mc.player.getY() + height;
    }

    /**
     * 自由视角下屏蔽左右键的「原版效果」。
     *
     * <p>自由视角时右键是用来锁定坐标的，不应该真的去使用主手物品
     * （否则会吃东西、放方块、拉弓）；左键也不应该挖方块。
     * 这里在按下沿直接取消事件，把这两个按键完全征用给呼叫器。</p>
     */
    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (!freeCam) {
            return;
        }
        // 打开 GUI 时必须放行，否则 ESC 菜单 / 背包里的点击全部失效
        if (Minecraft.getInstance().screen != null) {
            return;
        }
        int button = event.getButton();

        // 自己记录右键状态：事件被取消后 keyUse 不会再更新
        boolean pressed = event.getAction() == GLFW.GLFW_PRESS;
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            rightMouseDown = pressed;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            event.setCanceled(true);
        }
    }

    // ==================================================================
    // 开关
    // ==================================================================

    public static void enterFreeCam(Player player) {
        freeCam = true;
        height = DEFAULT_HEIGHT;
        camYaw = player.getYRot();
        camPitch = FIXED_PITCH;
        // 初始化绝对坐标：从玩家正上方 DEFAULT_HEIGHT 格开始
        camX = player.getX();
        camY = player.getY() + DEFAULT_HEIGHT;
        camZ = player.getZ();
        prevCamX = camX;
        prevCamY = camY;
        prevCamZ = camZ;
        savedYaw = player.getYRot();
        savedPitch = player.getXRot();
        lockedYaw = player.getYRot();
        lockedPitch = player.getXRot();
        player.displayClientMessage(Component.translatable("fib_mod.caller.freecam_enter",
                keyName(KEY_CAM_UP), keyName(KEY_CAM_DOWN), keyName(KEY_FREECAM)), true);
    }

    public static void exitFreeCam() {
        if (freeCam) {
            ModMessages.sendToServer(new CallerInputPacket(CallerInputPacket.ACTION_CANCEL));
        }
        freeCam = false;
        height = DEFAULT_HEIGHT;
        aimPos = null;
        lockProgress = 0;
        lockActive = false;
        lastRightDown = false;
        rightMouseDown = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.setYRot(savedYaw);
            mc.player.setXRot(savedPitch);
            mc.player.displayClientMessage(Component.translatable("fib_mod.caller.freecam_exit"), true);
        }    }

    private static void resetState() {
        freeCam = false;
        height = DEFAULT_HEIGHT;
        aimPos = null;
        lockProgress = 0;
        lockActive = false;
        lastRightDown = false;
        rightMouseDown = false;
        holding = false;
        heldTicks = 0;
        countdownTicks = -1;
        blastHeight = 0;
        groundKnown = false;
    }

    /**
     * 由 {@code CallerLockSyncPacket} 调用。
     *
     * <p><b>服务端的进度是权威值</b>：客户端本地累计的 {@link #heldTicks} 只用于
     * 在两包之间做视觉平滑，最终以服务端回传的 {@code progress} 为准。
     * 之前两边都在写 {@code lockProgress}，一旦客户端多跑一 tick 就会被服务端的
     * 旧值覆盖回去，表现为进度忽然跳回 0。</p>
     */
    public static void onLockSync(int progress, boolean locking, int countdown) {
        lockProgress = progress;
        lockActive = locking;
        countdownTicks = countdown;

        // 服务端说不在锁定了，本地计数也跟着对齐，避免下一 tick 又冒出来
        if (!locking) {
            heldTicks = 0;
        } else {
            // 让本地计数跟上服务端，避免两边步调越差越大
            heldTicks = progress * LOCK_TICKS / 100;
        }
    }
}
