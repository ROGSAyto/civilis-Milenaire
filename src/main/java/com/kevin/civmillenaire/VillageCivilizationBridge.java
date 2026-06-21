package com.kevin.civmillenaire;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import civil.CivilServices;
import civil.civilization.BaseScoreApi;
import civil.civilization.BaseScoreSourceRegistry;
import civil.config.CivilConfig;

import org.millenaire.village.Village;
import org.millenaire.village.VillageSavedData;

/**
 * Periodically mirrors Millénaire villages into Civilis' civilization base-score system.
 *
 * <p>Every {@link CivMillenaireConfig#REFRESH_INTERVAL_TICKS} server ticks we enumerate Millénaire's
 * villages (and, optionally, lone buildings) and register each one's bounds with
 * {@code civil.civilization.BaseScoreApi} under a deterministic key. Civilis then treats those
 * regions as civilized: hostile mobs stop spawning there and the zones show up on supported
 * minimaps.
 *
 * <p>Civilis' {@code BaseScoreApi.add(...)} silently does nothing while its base-score registry is
 * not yet initialized (e.g. very early after world load). We therefore only consider a source
 * "registered" once a follow-up {@link BaseScoreApi#query} confirms Civilis actually accepted it;
 * otherwise we retry on the next pass. All work happens on the server thread inside
 * {@link ServerTickEvent.Post}, so the tracking map needs no synchronization.
 */
public final class VillageCivilizationBridge {

    /** Source-key prefix so our entries are clearly namespaced inside Civilis' registry. */
    private static final String KEY_PREFIX = "civmillenaire:";

    /** Registered source key -> last signature (bounds + score + dimension), to skip redundant updates. */
    private static final Map<String, String> registered = new HashMap<>();

    private static int tickCounter = 0;

    /** Last value we logged, so diagnostics only print when something actually changes. */
    private static int lastLoggedRegisteredCount = -1;
    private static boolean warnedRegistryNotReady = false;

    /** Players currently standing in a base-score-civilized area, for transition logging. */
    private static final Set<UUID> playersInZone = new HashSet<>();

    /** Civilis classifies a region as HIGH/CIVILIZED at/above this score (CivilConfig.spawnThresholdMid). */
    private static final double CIVILIZED_THRESHOLD = 0.3;

    private VillageCivilizationBridge() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!CivMillenaireConfig.ENABLED.get()) {
            if (!registered.isEmpty()) {
                clearAll();
            }
            return;
        }
        if (++tickCounter < CivMillenaireConfig.REFRESH_INTERVAL_TICKS.get()) {
            return;
        }
        tickCounter = 0;
        sync(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // Civilis storage is per-world; just drop our in-memory tracking so a later world starts clean.
        registered.clear();
        playersInZone.clear();
        tickCounter = 0;
        lastLoggedRegisteredCount = -1;
        warnedRegistryNotReady = false;
    }

    private static void sync(MinecraftServer server) {
        // Civilis' base-score registry must be initialized before add/query do anything useful.
        if (!registryReady()) {
            if (!warnedRegistryNotReady && anyVillagesPresent(server)) {
                CivMillenaire.LOGGER.warn("[civmillenaire] Civilis base-score registry not initialized yet; "
                        + "villages will be registered once it is ready.");
                warnedRegistryNotReady = true;
            }
            return;
        }
        warnedRegistryNotReady = false;

        applyZoneHudTuning();

        final Set<String> seen = new HashSet<>();
        final double score = CivMillenaireConfig.VILLAGE_SCORE.get();
        int villageCount = 0;

        for (ServerLevel level : server.getAllLevels()) {
            try {
                villageCount += syncLevel(level, score, seen);
            } catch (Throwable t) {
                CivMillenaire.LOGGER.debug("[civmillenaire] Failed syncing level {}", level.dimension().location(), t);
            }
        }

        // Remove sources whose villages / lone buildings no longer exist.
        Iterator<Map.Entry<String, String>> it = registered.entrySet().iterator();
        while (it.hasNext()) {
            String key = it.next().getKey();
            if (!seen.contains(key)) {
                safeRemove(key);
                it.remove();
            }
        }

        if (registered.size() != lastLoggedRegisteredCount) {
            CivMillenaire.LOGGER.info("[civmillenaire] Synced {} civilized zone(s) to Civilis "
                    + "({} Millénaire village(s) seen this pass).", registered.size(), villageCount);
            lastLoggedRegisteredCount = registered.size();
        }

        logPlayerZoneTransitions(server);
    }

    /**
     * Diagnostic: logs when a player crosses into/out of a base-score-civilized area, reporting the
     * score Civilis sees at their feet. Lets us confirm server-side that standing in a Millénaire
     * village reads as civilized (which is what drives Civilis' zone HUD popup and map overlays).
     */
    private static void logPlayerZoneTransitions(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (ServerPlayer player : level.players()) {
                double score;
                try {
                    score = BaseScoreApi.query(level, player.blockPosition());
                } catch (Throwable t) {
                    continue;
                }
                UUID id = player.getUUID();
                boolean inZone = score >= CIVILIZED_THRESHOLD;
                boolean wasInZone = playersInZone.contains(id);
                if (inZone && !wasInZone) {
                    playersInZone.add(id);
                    CivMillenaire.LOGGER.debug("[civmillenaire] {} entered a civilized area "
                            + "(Civilis base score = {} >= {}).", player.getGameProfile().getName(),
                            String.format("%.2f", score), CIVILIZED_THRESHOLD);
                } else if (!inZone && wasInZone) {
                    playersInZone.remove(id);
                    CivMillenaire.LOGGER.debug("[civmillenaire] {} left civilized areas "
                            + "(Civilis base score = {}).", player.getGameProfile().getName(),
                            String.format("%.2f", score));
                }
            }
        }
    }

    /** @return number of full villages seen in this level (whether or not registration succeeded). */
    private static int syncLevel(ServerLevel level, double score, Set<String> seen) {
        VillageSavedData data = VillageSavedData.get(level);
        if (data == null) {
            return 0;
        }

        int villageCount = 0;

        // --- Full villages ---
        for (Village village : data.getVillageManager().getAllVillages()) {
            try {
                BlockPos center = village.getCenter();
                if (center == null) {
                    continue;
                }
                villageCount++;
                String key = KEY_PREFIX + "village/" + village.getId().uuid();

                int hMargin = CivMillenaireConfig.HORIZONTAL_MARGIN.get();
                int minX, maxX, minZ, maxZ;
                AABB bounds = village.computeBounds();
                if (isValid(bounds)) {
                    minX = floor(bounds.minX) - hMargin;
                    maxX = ceil(bounds.maxX) + hMargin;
                    minZ = floor(bounds.minZ) - hMargin;
                    maxZ = ceil(bounds.maxZ) + hMargin;
                } else {
                    // Degenerate/empty village: fall back to a box around the center.
                    int r = hMargin + 16;
                    minX = center.getX() - r;
                    maxX = center.getX() + r;
                    minZ = center.getZ() - r;
                    maxZ = center.getZ() + r;
                }

                int[] y = yRange(level, center);
                int probeY = clamp(center.getY(), y[0], y[1]);
                upsert(level, key, new BlockPos(minX, y[0], minZ), new BlockPos(maxX, y[1], maxZ),
                        new BlockPos(center.getX(), probeY, center.getZ()), score, seen);
            } catch (Throwable t) {
                CivMillenaire.LOGGER.debug("[civmillenaire] Skipped a village in {}", level.dimension().location(), t);
            }
        }

        // --- Lone buildings (optional) ---
        if (CivMillenaireConfig.INCLUDE_LONE_BUILDINGS.get()) {
            int r = CivMillenaireConfig.LONE_BUILDING_RADIUS.get();
            for (VillageSavedData.LoneBuildingEntry lb : data.getLoneBuildingPositions()) {
                try {
                    BlockPos pos = lb.pos();
                    if (pos == null) {
                        continue;
                    }
                    String key = KEY_PREFIX + "lone/" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
                    int[] y = yRange(level, pos);
                    int probeY = clamp(pos.getY(), y[0], y[1]);
                    upsert(level, key,
                            new BlockPos(pos.getX() - r, y[0], pos.getZ() - r),
                            new BlockPos(pos.getX() + r, y[1], pos.getZ() + r),
                            new BlockPos(pos.getX(), probeY, pos.getZ()), score, seen);
                } catch (Throwable t) {
                    CivMillenaire.LOGGER.debug("[civmillenaire] Skipped a lone building in {}", level.dimension().location(), t);
                }
            }
        }

        return villageCount;
    }

    /** Computes the inclusive [minY, maxY] block range for the civilized box. */
    private static int[] yRange(ServerLevel level, BlockPos center) {
        int worldMin = level.getMinBuildHeight();
        int worldMaxBlock = level.getMaxBuildHeight() - 1; // getMaxBuildHeight() is exclusive
        if (CivMillenaireConfig.FULL_HEIGHT.get()) {
            return new int[] { worldMin, worldMaxBlock };
        }
        int v = CivMillenaireConfig.VERTICAL_RADIUS.get();
        int minY = Math.max(worldMin, center.getY() - v);
        int maxY = Math.min(worldMaxBlock, center.getY() + v);
        return new int[] { minY, maxY };
    }

    /**
     * Registers/updates a source, then verifies Civilis accepted it before caching it as done.
     * If verification fails (registry briefly unavailable), the key is left uncached so the next
     * pass retries it.
     */
    private static void upsert(ServerLevel level, String key, BlockPos a, BlockPos b, BlockPos probe,
            double score, Set<String> seen) {
        seen.add(key);
        String sig = a.getX() + "," + a.getY() + "," + a.getZ() + ":"
                + b.getX() + "," + b.getY() + "," + b.getZ() + ":"
                + score + ":" + level.dimension().location();

        String prev = registered.get(key);
        if (sig.equals(prev)) {
            return; // unchanged and already confirmed registered
        }

        if (prev == null) {
            BaseScoreApi.add(level, a, b, score, key);
        } else {
            BaseScoreApi.update(key, level, a, b, score);
        }

        if (verify(level, probe, score)) {
            registered.put(key, sig);
        } else {
            // Civilis didn't pick it up yet; drop any stale cache so we retry next pass.
            registered.remove(key);
            CivMillenaire.LOGGER.debug("[civmillenaire] Source {} not confirmed by Civilis yet; will retry.", key);
        }
    }

    /** Confirms a positive source actually raised the base score at the probe position. */
    private static boolean verify(ServerLevel level, BlockPos probe, double score) {
        if (score <= 0.0) {
            return true; // nothing measurable to confirm; assume applied
        }
        try {
            double q = BaseScoreApi.query(level, probe);
            return q >= score * 0.5;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Civilis' zone-transition HUD popup only fires for "strong civilized" areas — a near-maximal
     * civilization score tuned for dense Town Centers. A base-score-only village peaks around 0.97
     * and never crosses that bar, so no popup fires for villages by default. When enabled, we lower
     * Civilis' {@code zoneReceiptStrongCivilizedRatio} and {@code requiredCountEnter} so villages
     * qualify — but only ever in the more-permissive direction, never overriding a stricter value a
     * user set. Re-applied each pass so a Civilis config reload can't silently revert it.
     */
    private static void applyZoneHudTuning() {
        if (!CivMillenaireConfig.ENHANCE_ZONE_HUD.get()) {
            return;
        }
        try {
            double targetRatio = CivMillenaireConfig.ZONE_HUD_STRONG_RATIO.get();
            if (CivilConfig.zoneReceiptStrongCivilizedRatio > targetRatio) {
                CivilConfig.zoneReceiptStrongCivilizedRatio = targetRatio;
            }
            int targetCount = CivMillenaireConfig.ZONE_HUD_REQUIRED_COUNT.get();
            if (CivilConfig.requiredCountEnter > targetCount) {
                CivilConfig.requiredCountEnter = targetCount;
            }
        } catch (Throwable t) {
            CivMillenaire.LOGGER.debug("[civmillenaire] Could not tune Civilis zone HUD settings.", t);
        }
    }

    private static boolean registryReady() {
        try {
            BaseScoreSourceRegistry reg = CivilServices.getBaseScoreSourceRegistry();
            return reg != null && reg.isInitialized();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean anyVillagesPresent(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            try {
                VillageSavedData data = VillageSavedData.get(level);
                if (data != null && !data.getVillageManager().getAllVillages().isEmpty()) {
                    return true;
                }
            } catch (Throwable ignored) {
                // best-effort
            }
        }
        return false;
    }

    private static void clearAll() {
        for (String key : registered.keySet()) {
            safeRemove(key);
        }
        registered.clear();
        lastLoggedRegisteredCount = -1;
    }

    private static void safeRemove(String key) {
        try {
            BaseScoreApi.remove(key);
        } catch (Throwable t) {
            CivMillenaire.LOGGER.debug("[civmillenaire] Failed to remove source {}", key, t);
        }
    }

    private static boolean isValid(AABB b) {
        if (b == null) {
            return false;
        }
        double[] vals = { b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ };
        for (double d : vals) {
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                return false;
            }
        }
        return b.maxX >= b.minX && b.maxZ >= b.minZ;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int floor(double d) {
        return (int) Math.floor(d);
    }

    private static int ceil(double d) {
        return (int) Math.ceil(d);
    }
}
