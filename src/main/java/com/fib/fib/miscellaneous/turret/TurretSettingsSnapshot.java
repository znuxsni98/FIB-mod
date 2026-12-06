package com.fib.fib.miscellaneous.turret;

/**
 * 设置项的客户端只读快照。
 *
 * <h2>为什么需要它</h2>
 * <p>{@link TurretSettings} 是<b>服务端权威</b>的对象。
 * 客户端实体上那份 {@code settings} 字段永远是默认值（它不在同步链路里），
 * 如果 GUI 直接读它会显示错误的状态。</p>
 *
 * <p>所以服务端把全部开关打包成一个 int（{@code TurretSettings#pack()}）
 * 同步下来，客户端用这个类还原成可读的样子。
 * 与 {@link TurretSettings} 的区别：<b>这个类是只读的</b>，
 * 也不参与存档，纯做展示。</p>
 */
public final class TurretSettingsSnapshot {

    private boolean rocketBreachWalls;
    private boolean allowRocket = true;
    private boolean autoFire = true;
    private boolean networkShare = true;

    public boolean rocketBreachWalls() {
        return this.rocketBreachWalls;
    }

    public boolean allowRocket() {
        return this.allowRocket;
    }

    public boolean autoFire() {
        return this.autoFire;
    }

    public boolean networkShare() {
        return this.networkShare;
    }

    /** 按索引读取（与 {@link TurretSettings.Toggle} 顺序一致）。 */
    public boolean get(int index) {
        return switch (index) {
            case 0 -> this.autoFire;
            case 1 -> this.allowRocket;
            case 2 -> this.rocketBreachWalls;
            case 3 -> this.networkShare;
            default -> false;
        };
    }

    /** 从位打包还原。 */
    public void unpack(int v) {
        this.rocketBreachWalls = (v & 1) != 0;
        this.allowRocket = (v & (1 << 1)) != 0;
        this.autoFire = (v & (1 << 2)) != 0;
        this.networkShare = (v & (1 << 3)) != 0;
    }
}
