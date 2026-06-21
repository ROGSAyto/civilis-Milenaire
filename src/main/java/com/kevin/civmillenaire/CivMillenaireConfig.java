package com.kevin.civmillenaire;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuration for the Civilis &lt;-&gt; Millénaire bridge.
 *
 * <p>Civilis clamps every base-score source to the range [-2.0, 2.0] and treats a position as
 * "civilized" once its combined score crosses a low threshold (~0.1-0.3 by default). Registering a
 * village at the cap (2.0) therefore makes it reliably civilized.
 */
public final class CivMillenaireConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Master switch. When false, no Millénaire villages are registered with Civilis.")
            .define("enabled", true);

    public static final ModConfigSpec.DoubleValue VILLAGE_SCORE = BUILDER
            .comment("Civilization base-score contributed by each Millénaire village.",
                    "Civilis clamps this to [-2.0, 2.0]; 2.0 = strongly civilized (mobs suppressed).")
            .defineInRange("villageCivilizationScore", 2.0D, -2.0D, 2.0D);

    public static final ModConfigSpec.IntValue REFRESH_INTERVAL_TICKS = BUILDER
            .comment("How often (in server ticks) to re-scan Millénaire villages and sync them to Civilis.",
                    "20 ticks = 1 second. Lower = more responsive as villages grow, but slightly more work.")
            .defineInRange("refreshIntervalTicks", 100, 20, 24000);

    public static final ModConfigSpec.IntValue HORIZONTAL_MARGIN = BUILDER
            .comment("Extra blocks added around a village's computed horizontal bounds when registering it,",
                    "so the civilized zone comfortably covers the village edges and walls.")
            .defineInRange("horizontalMargin", 8, 0, 128);

    public static final ModConfigSpec.BooleanValue FULL_HEIGHT = BUILDER
            .comment("If true, the civilized zone spans the whole world column (min to max build height),",
                    "suppressing hostile spawns in caves beneath the village too.",
                    "If false, only a vertical band around the village center (see verticalRadius) is covered.")
            .define("fullHeight", false);

    public static final ModConfigSpec.IntValue VERTICAL_RADIUS = BUILDER
            .comment("When fullHeight is false: half-height (in blocks) of the civilized band, measured from",
                    "the village center upward and downward.")
            .defineInRange("verticalRadius", 32, 4, 256);

    public static final ModConfigSpec.BooleanValue INCLUDE_LONE_BUILDINGS = BUILDER
            .comment("Also register Millénaire lone buildings (trade outposts, etc.) as small civilized zones.")
            .define("includeLoneBuildings", true);

    public static final ModConfigSpec.IntValue LONE_BUILDING_RADIUS = BUILDER
            .comment("Horizontal radius (in blocks) of the civilized zone around each lone building.")
            .defineInRange("loneBuildingRadius", 12, 1, 128);

    public static final ModConfigSpec.BooleanValue ENHANCE_ZONE_HUD = BUILDER
            .comment("Make Millénaire villages trigger Civilis' zone-transition HUD popup (Wilderness/Civilized).",
                    "Civilis' popup requires a near-maximal civilization score (its 'strong civilized' bar,",
                    "tuned for dense Town Centers). A base-score-only village tops out around 0.97 and never",
                    "reaches it, so by default no popup fires for villages. When true, this gently lowers Civilis'",
                    "zoneReceiptStrongCivilizedRatio and requiredCountEnter so villages qualify.",
                    "It only ever makes those values MORE permissive — it never overrides a stricter value you set.")
            .define("enhanceZoneHud", true);

    public static final ModConfigSpec.DoubleValue ZONE_HUD_STRONG_RATIO = BUILDER
            .comment("Target value for Civilis' advanced.prefetch.zoneReceiptStrongCivilizedRatio when enhanceZoneHud",
                    "is on. Lower = villages trigger the popup more easily. 0.5 -> 'strong' threshold ~0.65,",
                    "comfortably below a village's ~0.97 score. Range matches Civilis (0..1).")
            .defineInRange("zoneHudStrongRatio", 0.5D, 0.0D, 1.0D);

    public static final ModConfigSpec.IntValue ZONE_HUD_REQUIRED_COUNT = BUILDER
            .comment("Target value for Civilis' advanced.prefetch.requiredCountEnter when enhanceZoneHud is on.",
                    "How many nearby civilized voxel-chunks are needed to enter the civilized state. Lower so even",
                    "small villages / lone buildings qualify. Civilis default is 10.")
            .defineInRange("zoneHudRequiredCount", 3, 1, 256);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private CivMillenaireConfig() {
    }
}
