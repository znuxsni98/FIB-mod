package com.fib.fib.fungified.client;

import com.fib.fib.fungified.FungifiedStage;

/**
 * 客户端只读缓存（由 SyncFungifiedDataPacket 更新）
 */
public final class ClientFungifiedState {
    private static int stage = 0;
    private static int biomass = 0;
    private static int evolution = 0;
    private static float stability = 100.0F;
    private static int feralTicks = 0;

    private ClientFungifiedState() {}

    public static void update(int s, int b, int e, float st, int feral) {
        stage = s;
        biomass = b;
        evolution = e;
        stability = st;
        feralTicks = feral;
    }

    public static void reset() {
        update(0, 0, 0, 100.0F, 0);
    }

    public static int getStage() { return stage; }
    public static int getBiomass() { return biomass; }
    public static int getMaxBiomass() { return FungifiedStage.byLevel(stage).maxBiomass; }
    public static int getEvolution() { return evolution; }
    public static int getMaxEvolution() { return FungifiedStage.byLevel(stage).maxEvolution; }
    public static float getStability() { return stability; }
    public static int getFeralTicks() { return feralTicks; }
    public static boolean isFeral() { return stage > 0 && feralTicks > 0; }

    /** 0.0（完全稳定）~ 1.0（完全失控/归零） */
    public static float getInstabilityRatio() {
        if (stage <= 0) return 0.0F;
        if (feralTicks > 0) return 1.0F;
        return Math.max(0.0F, Math.min(1.0F, (100.0F - stability) / 100.0F));
    }
}
