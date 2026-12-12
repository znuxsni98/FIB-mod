package com.fib.fib.miscellaneous.turret;

/**
 * 炮塔 v5 特种火箭弹类型（含普通高爆火箭弹 HE）。
 */
public enum TurretRocketKind {
    STANDARD_HE("standard_he", "fib_mod.turret.rocket.standard_he", true),
    HELLFIRE("hellfire", "fib_mod.turret.rocket.hellfire", true),
    FLARE("flare", "fib_mod.turret.rocket.flare", false),
    CRYO("cryo", "fib_mod.turret.rocket.cryo", true);

    private final String id;
    private final String langKey;
    private final boolean offensive;

    TurretRocketKind(String id, String langKey, boolean offensive) {
        this.id = id;
        this.langKey = langKey;
        this.offensive = offensive;
    }

    public String getId() {
        return id;
    }

    public String getLangKey() {
        return langKey;
    }

    /** 是否属于攻击性火力覆盖弹种（照明弹不进入火力覆盖菜单）。 */
    public boolean isOffensive() {
        return offensive;
    }

    public static TurretRocketKind byOrdinal(int ord) {
        TurretRocketKind[] vals = values();
        if (ord < 0 || ord >= vals.length) return STANDARD_HE;
        return vals[ord];
    }
}
