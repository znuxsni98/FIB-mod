package com.fib.fib.genetics.gene;

/** 基因词条类别。 */
public enum GeneKind {
    /** 纯正面基因：单纯提供增益，消耗代谢额度。 */
    POSITIVE("positive"),
    /** 纯负面基因：基因污染/缺陷，返还代谢额度，可由基因剪辑台精准剔除。 */
    NEGATIVE("negative"),
    /** 共生双刃剑基因：好坏绑定，纯科技无法单独删除负面，需靠魔法驯化或碎片重组。 */
    SYMBIOTIC("symbiotic");

    private final String id;

    GeneKind(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static GeneKind fromId(String s) {
        if (s != null) {
            for (GeneKind k : values()) {
                if (k.id.equalsIgnoreCase(s)) {
                    return k;
                }
            }
        }
        return POSITIVE;
    }
}
