package com.fib.fib.miscellaneous.turret;

import net.minecraft.nbt.CompoundTag;

/**
 * 炮塔的可配置项集合（服务端权威，同步给 GUI）。
 *
 * <h2>为什么单独一个类</h2>
 * <p>设置项会越来越多（炸墙开关、网络成员、黑白名单…），
 * 如果全塞进 {@code ModularTurretEntity}，实体类会继续膨胀到没法读。
 * 放在这里 + {@link CompoundTag} 序列化，既方便存档也方便走网络包。</p>
 *
 * <h2>当前支持的设置</h2>
 * <table border="1">
 *   <tr><th>键</th><th>默认</th><th>含义</th></tr>
 *   <tr><td>{@code RocketBreachWalls}</td><td><b>false</b></td>
 *       <td>是否允许用火箭弹炸开墙壁攻击后面的敌人（作者指定<b>默认关</b>）</td></tr>
 *   <tr><td>{@code AllowRocket}</td><td>true</td>
 *       <td>总开关：是否允许发射导弹</td></tr>
 *   <tr><td>{@code AutoFire}</td><td>true</td>
 *       <td>是否自动开火（关掉后只瞄准不射击，便于挂机/布防不误伤）</td></tr>
 *   <tr><td>{@code NetworkShare}</td><td>true</td>
 *       <td>是否参与防御塔网络（参与后才会与其他塔协调目标）</td></tr>
 * </table>
 */
public final class TurretSettings {

    /** 是否允许火箭弹炸墙后攻击（默认关）。 */
    private boolean rocketBreachWalls = false;
    /** 是否允许发射导弹。 */
    private boolean allowRocket = true;
    /** 是否自动开火。 */
    private boolean autoFire = true;
    /** 是否参与防御塔网络。 */
    private boolean networkShare = true;

    public boolean isRocketBreachWalls() {
        return this.rocketBreachWalls;
    }

    public void setRocketBreachWalls(boolean v) {
        this.rocketBreachWalls = v;
    }

    public boolean isAllowRocket() {
        return this.allowRocket;
    }

    public void setAllowRocket(boolean v) {
        this.allowRocket = v;
    }

    public boolean isAutoFire() {
        return this.autoFire;
    }

    public void setAutoFire(boolean v) {
        this.autoFire = v;
    }

    public boolean isNetworkShare() {
        return this.networkShare;
    }

    public void setNetworkShare(boolean v) {
        this.networkShare = v;
    }

    /**
     * 按索引切换某个开关（GUI 按钮用）。
     *
     * <p>用索引而不是每个开关一个包：GUI 上一排按钮点哪个就传哪个索引，
     * 以后加开关只需要在 {@link Toggle} 里加一项，网络协议不用改。</p>
     *
     * @return 切换后的新值
     */
    public boolean toggle(int index) {
        Toggle t = Toggle.byIndex(index);
        boolean nv = !t.get(this);
        t.set(this, nv);
        return nv;
    }

    /** 读取某个开关的当前值（GUI 显示用）。 */
    public boolean get(int index) {
        return Toggle.byIndex(index).get(this);
    }

    /** 所有可切换的开关，顺序即 GUI 上的顺序。 */
    public enum Toggle {
        AUTO_FIRE("自动开火", "关闭后只瞄准不射击"),
        ALLOW_ROCKET("允许发射导弹", "关闭后只用机炮，不消耗火箭弹"),
        ROCKET_BREACH_WALLS("火箭弹炸墙", "允许用火箭弹炸开墙壁攻击后面的敌人（默认关）"),
        NETWORK_SHARE("加入防御塔网络", "与其他炮塔协调目标分配");

        public final String label;
        public final String hint;

        Toggle(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }

        public boolean get(TurretSettings s) {
            return switch (this) {
                case AUTO_FIRE -> s.autoFire;
                case ALLOW_ROCKET -> s.allowRocket;
                case ROCKET_BREACH_WALLS -> s.rocketBreachWalls;
                case NETWORK_SHARE -> s.networkShare;
            };
        }

        public void set(TurretSettings s, boolean v) {
            switch (this) {
                case AUTO_FIRE -> s.autoFire = v;
                case ALLOW_ROCKET -> s.allowRocket = v;
                case ROCKET_BREACH_WALLS -> s.rocketBreachWalls = v;
                case NETWORK_SHARE -> s.networkShare = v;
            }
        }

        public static Toggle byIndex(int i) {
            Toggle[] all = values();
            if (i < 0 || i >= all.length) {
                return AUTO_FIRE;
            }
            return all[i];
        }
    }

    // ==================================================================
    // 存档 / 同步
    // ==================================================================

    /**
     * 打包成一个 int 同步给客户端（每个开关一位）。
     *
     * <p>用位标记而不是多个 Float/Boolean 同步字段：
     * 一个 accessor 就能带上全部开关，以后加开关也不用再加同步通道。</p>
     */
    public int pack() {
        int v = 0;
        if (this.rocketBreachWalls) {
            v |= 1;
        }
        if (this.allowRocket) {
            v |= 1 << 1;
        }
        if (this.autoFire) {
            v |= 1 << 2;
        }
        if (this.networkShare) {
            v |= 1 << 3;
        }
        return v;
    }

    /** 从打包的 int 还原（客户端用）。 */
    public void unpack(int v) {
        this.rocketBreachWalls = (v & 1) != 0;
        this.allowRocket = (v & (1 << 1)) != 0;
        this.autoFire = (v & (1 << 2)) != 0;
        this.networkShare = (v & (1 << 3)) != 0;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("RocketBreachWalls", this.rocketBreachWalls);
        tag.putBoolean("AllowRocket", this.allowRocket);
        tag.putBoolean("AutoFire", this.autoFire);
        tag.putBoolean("NetworkShare", this.networkShare);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (tag == null) {
            return;
        }
        // 有默认值兜底：旧存档没有这些字段时保持默认
        if (tag.contains("RocketBreachWalls")) {
            this.rocketBreachWalls = tag.getBoolean("RocketBreachWalls");
        }
        if (tag.contains("AllowRocket")) {
            this.allowRocket = tag.getBoolean("AllowRocket");
        }
        if (tag.contains("AutoFire")) {
            this.autoFire = tag.getBoolean("AutoFire");
        }
        if (tag.contains("NetworkShare")) {
            this.networkShare = tag.getBoolean("NetworkShare");
        }
    }
}
