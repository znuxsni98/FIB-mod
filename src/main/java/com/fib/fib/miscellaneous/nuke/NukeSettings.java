package com.fib.fib.miscellaneous.nuke;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 核武模组的调试开关持久化。
 *
 * <p>之前 {@code /fibnuke blindness} 和 {@code /fibnuke fog} 只改内存里的静态字段，
 * 服务器重启（甚至切换维度）就恢复默认值，玩家得重新设一遍。</p>
 *
 * <p>这里把它们写进世界存档。注意迷雾是<b>客户端</b>表现，但开关状态存在服务端存档里，
 * 登录/重载时同步给客户端（见 {@code FalloutSyncPacket}）。</p>
 */
public class NukeSettings extends SavedData {

    private static final String DATA_NAME = "fib_mod_settings";

    /** 核爆是否致盲。 */
    private boolean blindness = true;
    /** 辐射区迷雾是否启用。 */
    private boolean fog = true;

    public NukeSettings() {
    }

    public static NukeSettings get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                NukeSettings::load,
                NukeSettings::new,
                DATA_NAME);
    }

    public static NukeSettings load(CompoundTag tag) {
        NukeSettings data = new NukeSettings();
        data.blindness = !tag.contains("blindness") || tag.getBoolean("blindness");
        data.fog = !tag.contains("fog") || tag.getBoolean("fog");
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("blindness", blindness);
        tag.putBoolean("fog", fog);
        return tag;
    }

    public boolean isBlindness() {
        return blindness;
    }

    public void setBlindness(boolean value) {
        this.blindness = value;
        setDirty();
    }

    public boolean isFog() {
        return fog;
    }

    public void setFog(boolean value) {
        this.fog = value;
        setDirty();
    }

    /** 服务器启动时把存档里的值应用到运行时。 */
    public static void applyToRuntime(NukeSettings settings) {
        NukeExplosion.setBlindnessEnabled(settings.isBlindness());
    }
}