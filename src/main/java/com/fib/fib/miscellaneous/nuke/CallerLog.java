package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.FIBMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * 呼叫器流程诊断日志。
 *
 * <p>由于呼叫器涉及「客户端输入 → 网络包 → 服务端状态机 → 倒计时 → 投放」多个环节，
 * 出问题时光看现象很难定位到底断在哪一步。这里把每一环都打出来，
 * 日志统一带 {@code [Caller]} 前缀，方便在 {@code latest.log} 里过滤。</p>
 *
 * <p><b>格式约定</b>：使用 SLF4J 的 {@code {}} 占位符，而不是 {@code String.format} 的
 * {@code %s}。之前两者混用，导致日志里只剩字面的 {@code {}}，一个数值都看不到。</p>
 */
public final class CallerLog {

    /** 是否启用（默认开，调完可关）。 */
    public static boolean ENABLED = true;

    private CallerLog() {
    }

    public static void log(String format, Object... args) {
        if (!ENABLED) {
            return;
        }
        FIBMod.LOGGER.info("[Caller] " + format, args);
    }

    public static void warn(String format, Object... args) {
        FIBMod.LOGGER.warn("[Caller] " + format, args);
    }

    /** 打印一份完整的状态快照，供 /fibnuke caller 使用。 */
    public static String snapshot(ServerPlayer player) {
        CallerLockManager.State st = CallerLockManager.stateOf(player);
        StringBuilder sb = new StringBuilder();
        sb.append("玩家=").append(player.getGameProfile().getName());
        sb.append(" 维度=").append(player.level().dimension().location());
        sb.append(" 位置=").append(player.blockPosition().toShortString());

        ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND);
        ItemStack off = player.getItemInHand(InteractionHand.OFF_HAND);
        sb.append(" 主手=").append(main.isEmpty() ? "空" : main.getItem().toString());
        sb.append(" 副手=").append(off.isEmpty() ? "空" : off.getItem().toString());

        if (st == null) {
            sb.append(" | 状态=无（从未按过右键）");
            return sb.toString();
        }
        sb.append(" | locking=").append(st.locking);
        sb.append(" holdTicks=").append(st.holdTicks).append("/")
                .append(CallerLockManager.LOCK_TICKS);
        sb.append(" target=").append(st.target == null ? "null" : st.target.toShortString());
        sb.append(" blastHeight=").append(st.blastHeight);

        sb.append(" pending=").append(CallerLockManager.pendingCountFor(player));
        return sb.toString();
    }
}
