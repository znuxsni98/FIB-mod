package com.fib.fib.genetics.gene;

/** 温控培养需求（供二期温控培养箱使用）。 */
public enum GeneTempMode {
    NORMAL("normal"),
    HOT("hot"),
    COLD("cold");

    private final String id;

    GeneTempMode(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static GeneTempMode fromId(String s) {
        if (s != null) {
            for (GeneTempMode m : values()) {
                if (m.id.equalsIgnoreCase(s)) {
                    return m;
                }
            }
        }
        return NORMAL;
    }
}
