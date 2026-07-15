package com.minecrafter.vbg;

import net.neoforged.neoforge.common.ModConfigSpec;

public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.DoubleValue MINIMUM_SPEED = BUILDER
            .comment("Minimum horizontal blocks-per-tick speed before directional bias is applied.")
            .defineInRange("minimumSpeed", 0.20D, 0.0D, 8.0D);

    public static final ModConfigSpec.DoubleValue SMOOTHING_FACTOR = BUILDER
            .comment("EMA alpha used to smooth server-side movement vectors.")
            .defineInRange("smoothingFactor", 0.35D, 0.01D, 1.0D);

    public static final ModConfigSpec.DoubleValue FULL_BIAS_SPEED = BUILDER
            .comment("Horizontal blocks-per-tick speed where the directional bias reaches full strength.")
            .defineInRange("fullBiasSpeed", 1.20D, 0.05D, 16.0D);

    public static final ModConfigSpec.IntValue MAXIMUM_FORWARD_BIAS = BUILDER
            .comment("Maximum queue-level promotion applied in STANDARD mode.")
            .defineInRange("maximumForwardBias", 2, 0, 4);

    public static final ModConfigSpec.DoubleValue FORWARD_CONE_ANGLE_DEGREES = BUILDER
            .comment("Full cone angle in degrees used when scoring chunks ahead of a player.")
            .defineInRange("forwardConeAngle", 110.0D, 1.0D, 180.0D);

    public static final ModConfigSpec.DoubleValue LOOK_AHEAD_DISTANCE = BUILDER
            .comment("Maximum look-ahead distance in blocks for directional scoring.")
            .defineInRange("lookAheadDistance", 160.0D, 16.0D, 1024.0D);

    public static final ModConfigSpec.IntValue MAX_PROMOTED_CHUNKS_PER_PLAYER = BUILDER
            .comment("Upper bound on the number of chunks a single player can promote each recompute.")
            .defineInRange("maxPromotedChunksPerPlayer", 48, 1, 512);

    public static final ModConfigSpec.IntValue RECOMPUTE_INTERVAL_TICKS = BUILDER
            .comment("Number of server ticks between directional influence recomputes.")
            .defineInRange("recomputeIntervalTicks", 1, 1, 20);

    public static final ModConfigSpec.DoubleValue TELEPORT_RESET_DISTANCE = BUILDER
            .comment("Horizontal displacement in blocks that resets motion smoothing as a teleport-like jump.")
            .defineInRange("teleportResetDistance", 48.0D, 1.0D, 4096.0D);

    public static final ModConfigSpec.BooleanValue DEBUG_MODE = BUILDER
            .comment("Logs compatibility and priority refresh information to the server log.")
            .define("debugMode", false);

    public static final ModConfigSpec.EnumValue<CompatibilityMode> COMPATIBILITY_MODE = BUILDER
            .comment("AUTO currently resolves to STANDARD; use DISABLED to force VBG off. If you have issues try switching to STRICT")
            .defineEnum("compatibilityMode", CompatibilityMode.STANDARD);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
