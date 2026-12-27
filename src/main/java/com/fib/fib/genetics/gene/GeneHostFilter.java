package com.fib.fib.genetics.gene;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** 宿主过滤：控制该基因允许植入的实体类别。 */
public enum GeneHostFilter {
    ALL("all"),
    PLAYER_ONLY("player_only"),
    NON_PLAYER_ONLY("non_player_only");

    private final String id;

    GeneHostFilter(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public boolean allows(LivingEntity entity) {
        return switch (this) {
            case ALL -> true;
            case PLAYER_ONLY -> entity instanceof Player;
            case NON_PLAYER_ONLY -> !(entity instanceof Player);
        };
    }

    public static GeneHostFilter fromId(String s) {
        if (s != null) {
            for (GeneHostFilter f : values()) {
                if (f.id.equalsIgnoreCase(s)) {
                    return f;
                }
            }
        }
        return ALL;
    }
}
