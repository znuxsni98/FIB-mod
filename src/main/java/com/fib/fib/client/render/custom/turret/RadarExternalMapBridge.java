package com.fib.fib.client.render.custom.turret;

import com.fib.fib.miscellaneous.turret.RadarMapUnionManager;
import com.fib.fib.miscellaneous.turret.TurretConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 雷达外置地图桥接器（v5.3，零硬依赖反射 + 磁盘瓦片缓存）：
 * <ul>
 *   <li>自动检测是否安装 <b>Xaero's World Map</b>（{@code xaeroworldmap}）与 <b>JourneyMap</b>（{@code journeymap}）；</li>
 *   <li>两者同时存在时，按 {@code config/fib_mod-turret.toml} 的 {@code [radar].map_provider_priority} 选择优先来源；</li>
 *   <li>未探索的本地像素自动回落至 {@link RadarMapUnionManager}（网络其他成员的探索地图并集）与原版实时已加载区块。</li>
 * </ul>
 */
public final class RadarExternalMapBridge {

    public enum Provider {
        XAERO,
        JOURNEYMAP,
        VANILLA
    }

    private static final int JM_CACHE_LIMIT = 16;
    private static final Map<String, BufferedImage> JM_REGION_CACHE = new LinkedHashMap<>(24, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return size() > JM_CACHE_LIMIT;
        }
    };
    private static final Map<String, Long> JM_MISS_TIMESTAMP = new HashMap<>();

    // Xaero 反射句柄缓存（延迟初始化，失败时静默降级）
    private static boolean xaeroInitAttempted = false;
    private static boolean xaeroAvailable = false;
    private static Method mXaeroGetSession;
    private static Method mXaeroGetProcessor;
    private static Method mXaeroGetLeafRegion;
    private static Method mXaeroGetChunk;
    private static Method mXaeroGetTile;
    private static Method mXaeroGetBlock;
    private static Method mXaeroBlockGetState;
    private static Method mXaeroBlockGetHeight;

    private RadarExternalMapBridge() {
    }

    /** 根据已安装模组与配置文件优先级，决定当前生效的雷达地图来源。 */
    public static Provider activeProvider() {
        boolean hasXaero = ModList.get().isLoaded("xaeroworldmap");
        boolean hasJm = ModList.get().isLoaded("journeymap");
        if (hasXaero && hasJm) {
            String pref = TurretConfig.radarMapProviderPriority();
            return "journeymap".equalsIgnoreCase(pref) ? Provider.JOURNEYMAP : Provider.XAERO;
        }
        if (hasXaero) return Provider.XAERO;
        if (hasJm) return Provider.JOURNEYMAP;
        return Provider.VANILLA;
    }

    /**
     * 采样指定世界坐标的 ARGB 颜色（返回 0 表示全网络均未探索）。
     * 顺序：外置地图（Xaero / JourneyMap） -> 网络成员探索并集 -> 本地原版实时区块。
     */
    public static int sampleRadarPixelArgb(Minecraft mc, double originY, int wx, int wz,
                                           BlockPos.MutableBlockPos scratchPos) {
        if (mc.level == null) return 0;
        Provider provider = activeProvider();
        int rgb = 0;

        if (provider == Provider.JOURNEYMAP) {
            rgb = sampleJourneyMapRgb(mc, wx, wz);
        } else if (provider == Provider.XAERO) {
            rgb = sampleXaeroRgb(mc, originY, wx, wz, scratchPos);
        }

        if (rgb == 0) {
            String dimId = mc.level.dimension().location().toString();
            rgb = RadarMapUnionManager.sampleClientUnionRgb(dimId, wx, wz);
        }

        if (rgb == 0) {
            rgb = sampleVanillaRgb(mc, originY, wx, wz, scratchPos);
        }

        if (rgb == 0) return 0;
        // 外置地图使用较高不透明度以清晰呈现地图纹理，原版使用柔和战术透明
        int alpha = (provider == Provider.VANILLA) ? 0x84 : 0xD2;
        return (alpha << 24) | (rgb & 0x00FFFFFF);
    }

    /**
     * 收集本地已探索（外置地图或已加载区块）的区块 4×4 缩略色块，用于上报给服务端与其他网络成员共享并集。
     */
    public static Map<Long, int[]> collectLocalTilesForUpload(Minecraft mc, double originY,
                                                              int centerCx, int centerCz,
                                                              int radiusChunks, Set<Long> alreadyUploaded,
                                                              int maxCount) {
        Map<Long, int[]> out = new HashMap<>();
        if (mc.level == null) return out;
        Provider provider = activeProvider();
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        int r = Mth.clamp(radiusChunks, 1, 12);

        for (int dz = -r; dz <= r && out.size() < maxCount; dz++) {
            for (int dx = -r; dx <= r && out.size() < maxCount; dx++) {
                int cx = centerCx + dx;
                int cz = centerCz + dz;
                long key = RadarMapUnionManager.chunkKey(cx, cz);
                if (alreadyUploaded.contains(key)) continue;

                int[] tile = new int[RadarMapUnionManager.TILE_LEN];
                boolean any = false;
                int baseX = cx << 4;
                int baseZ = cz << 4;
                for (int rz = 0; rz < RadarMapUnionManager.CELLS_PER_CHUNK; rz++) {
                    int wz = baseZ + rz * 4 + 2;
                    for (int rx = 0; rx < RadarMapUnionManager.CELLS_PER_CHUNK; rx++) {
                        int wx = baseX + rx * 4 + 2;
                        int rgb = 0;
                        if (provider == Provider.JOURNEYMAP) {
                            rgb = sampleJourneyMapRgb(mc, wx, wz);
                        } else if (provider == Provider.XAERO) {
                            rgb = sampleXaeroRgb(mc, originY, wx, wz, mpos);
                        }
                        if (rgb == 0) {
                            rgb = sampleVanillaRgb(mc, originY, wx, wz, mpos);
                        }
                        if (rgb != 0) {
                            tile[rz * RadarMapUnionManager.CELLS_PER_CHUNK + rx] = rgb & 0x00FFFFFF;
                            any = true;
                        }
                    }
                }
                if (any) {
                    out.put(key, tile);
                    alreadyUploaded.add(key);
                }
            }
        }
        return out;
    }

    // ==================================================================
    // 1. JourneyMap 磁盘 512×512 PNG 瓦片读取
    // ==================================================================

    private static int sampleJourneyMapRgb(Minecraft mc, int wx, int wz) {
        if (mc.level == null) return 0;
        int regX = wx >> 9;
        int regZ = wz >> 9;
        String dimFolder = resolveJourneyMapDimFolder(mc);
        File worldDir = resolveJourneyMapWorldDir(mc);
        if (worldDir == null) return 0;

        String cacheKey = worldDir.getAbsolutePath() + "|" + dimFolder + "|" + regX + "," + regZ;
        BufferedImage img = JM_REGION_CACHE.get(cacheKey);
        if (img == null) {
            long now = System.currentTimeMillis();
            Long lastMiss = JM_MISS_TIMESTAMP.get(cacheKey);
            if (lastMiss != null && now - lastMiss < 8000L) {
                return 0;
            }
            File png = new File(new File(new File(worldDir, dimFolder), "day"), regX + "," + regZ + ".png");
            if (!png.isFile()) {
                // 兼容地形/夜视图目录
                png = new File(new File(new File(worldDir, dimFolder), "topo"), regX + "," + regZ + ".png");
            }
            if (!png.isFile()) {
                JM_MISS_TIMESTAMP.put(cacheKey, now);
                return 0;
            }
            try {
                img = ImageIO.read(png);
                if (img != null && img.getWidth() >= 512 && img.getHeight() >= 512) {
                    JM_REGION_CACHE.put(cacheKey, img);
                } else {
                    JM_MISS_TIMESTAMP.put(cacheKey, now);
                    return 0;
                }
            } catch (Exception ignored) {
                JM_MISS_TIMESTAMP.put(cacheKey, now);
                return 0;
            }
        }
        int px = wx & 511;
        int pz = wz & 511;
        int argb = img.getRGB(px, pz);
        int a = (argb >>> 24) & 0xFF;
        if (a < 16) return 0;
        return argb & 0x00FFFFFF;
    }

    @Nullable
    private static File resolveJourneyMapWorldDir(Minecraft mc) {
        try {
            Class<?> fh = Class.forName("journeymap.client.io.FileHandler");
            Method m = fh.getMethod("getJMWorldDir", Minecraft.class);
            Object res = m.invoke(null, mc);
            if (res instanceof File f && f.isDirectory()) return f;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String resolveJourneyMapDimFolder(Minecraft mc) {
        if (mc.level == null) return "DIM0";
        String path = mc.level.dimension().location().toString();
        if ("minecraft:overworld".equals(path)) return "DIM0";
        if ("minecraft:the_nether".equals(path)) return "DIM-1";
        if ("minecraft:the_end".equals(path)) return "DIM1";
        return path.replace(':', '~');
    }

    // ==================================================================
    // 2. Xaero's World Map 内存区域反射读取
    // ==================================================================

    private static void ensureXaeroReflection() {
        if (xaeroInitAttempted) return;
        xaeroInitAttempted = true;
        try {
            Class<?> sessionCls = Class.forName("xaero.map.WorldMapSession");
            mXaeroGetSession = sessionCls.getMethod("getCurrentSession");
            mXaeroGetProcessor = sessionCls.getMethod("getMapProcessor");

            Class<?> procCls = Class.forName("xaero.map.MapProcessor");
            try {
                mXaeroGetLeafRegion = procCls.getMethod("getLeafMapRegion", int.class, int.class, int.class, boolean.class);
            } catch (NoSuchMethodException e) {
                mXaeroGetLeafRegion = procCls.getMethod("getMapRegion", int.class, int.class, int.class, boolean.class);
            }

            Class<?> regCls = Class.forName("xaero.map.region.MapRegion");
            mXaeroGetChunk = regCls.getMethod("getChunk", int.class, int.class);

            Class<?> chunkCls = Class.forName("xaero.map.region.MapTileChunk");
            mXaeroGetTile = chunkCls.getMethod("getTile", int.class, int.class);

            Class<?> tileCls = Class.forName("xaero.map.region.MapTile");
            mXaeroGetBlock = tileCls.getMethod("getBlock", int.class, int.class);

            Class<?> blockCls = Class.forName("xaero.map.region.MapBlock");
            mXaeroBlockGetState = blockCls.getMethod("getState");
            try {
                mXaeroBlockGetHeight = blockCls.getMethod("getHeight");
            } catch (NoSuchMethodException ignored) {
                mXaeroBlockGetHeight = null;
            }
            xaeroAvailable = true;
        } catch (Throwable ignored) {
            xaeroAvailable = false;
        }
    }

    private static int sampleXaeroRgb(Minecraft mc, double originY, int wx, int wz,
                                      BlockPos.MutableBlockPos scratchPos) {
        ensureXaeroReflection();
        if (!xaeroAvailable || mc.level == null) return 0;
        try {
            Object session = mXaeroGetSession.invoke(null);
            if (session == null) return 0;
            Object processor = mXaeroGetProcessor.invoke(session);
            if (processor == null) return 0;

            int regX = wx >> 9;
            int regZ = wz >> 9;
            Object region = mXaeroGetLeafRegion.invoke(processor, Integer.MAX_VALUE, regX, regZ, false);
            if (region == null) return 0;

            int chunkInRegX = (wx >> 6) & 7;
            int chunkInRegZ = (wz >> 6) & 7;
            Object tileChunk = mXaeroGetChunk.invoke(region, chunkInRegX, chunkInRegZ);
            if (tileChunk == null) return 0;

            int tileInChunkX = (wx >> 4) & 3;
            int tileInChunkZ = (wz >> 4) & 3;
            Object tile = mXaeroGetTile.invoke(tileChunk, tileInChunkX, tileInChunkZ);
            if (tile == null) return 0;

            Object mapBlock = mXaeroGetBlock.invoke(tile, wx & 15, wz & 15);
            if (mapBlock == null) return 0;

            Object stateObj = mXaeroBlockGetState.invoke(mapBlock);
            if (!(stateObj instanceof BlockState bs)) return 0;
            int h = 64;
            if (mXaeroBlockGetHeight != null) {
                Object hObj = mXaeroBlockGetHeight.invoke(mapBlock);
                if (hObj instanceof Number num) h = num.intValue();
            }
            scratchPos.set(wx, h, wz);
            int mapRgb = bs.getMapColor(mc.level, scratchPos).col;
            if (mapRgb == 0) return 0;
            float shade = Mth.clamp(0.78F + (float) ((h - originY) * 0.010D), 0.50F, 1.18F);
            int r = Mth.clamp((int) (((mapRgb >> 16) & 0xFF) * shade), 0, 255);
            int g = Mth.clamp((int) (((mapRgb >> 8) & 0xFF) * shade), 0, 255);
            int b = Mth.clamp((int) ((mapRgb & 0xFF) * shade), 0, 255);
            return (r << 16) | (g << 8) | b;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    // ==================================================================
    // 3. 原版实时区块采样（兜底）
    // ==================================================================

    private static int sampleVanillaRgb(Minecraft mc, double originY, int wx, int wz,
                                        BlockPos.MutableBlockPos mpos) {
        if (mc.level == null) return 0;
        mpos.set(wx, 0, wz);
        if (!mc.level.isLoaded(mpos)) return 0;
        int topY = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz) - 1;
        mpos.set(wx, Math.max(mc.level.getMinBuildHeight(), topY), wz);
        BlockState bs = mc.level.getBlockState(mpos);
        int mapRgb = bs.getMapColor(mc.level, mpos).col;
        if (mapRgb == 0) return 0;
        float shade = Mth.clamp(0.75F + (float) ((topY - originY) * 0.012D), 0.45F, 1.20F);
        int r = Mth.clamp((int) (((mapRgb >> 16) & 0xFF) * shade), 0, 255);
        int gr = Mth.clamp((int) (((mapRgb >> 8) & 0xFF) * shade), 0, 255);
        int b = Mth.clamp((int) ((mapRgb & 0xFF) * shade), 0, 255);
        return (r << 16) | (gr << 8) | b;
    }
}
