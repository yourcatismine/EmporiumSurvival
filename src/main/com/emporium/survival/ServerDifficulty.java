package com.emporium.survival;

/**
 * Represents server difficulty levels and provides modifiers
 * that other parts of the plugin can use to change behavior.
 */
public enum ServerDifficulty {
    EASY,
    NORMAL,
    HARD,
    VERY_HARD,
    EXTREME,
    EXTREME_PLUS;

    public static ServerDifficulty fromString(String s) {
        if (s == null) return NORMAL;
        try {
            return ServerDifficulty.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return NORMAL;
        }
    }

    /**
     * Multiplier applied to configured merge radius.
     * Higher difficulty => smaller radius (less forgiving stacking).
     */
    public double getMergeRadiusModifier() {
        switch (this) {
            case EASY:
                return 1.25; // more merging
            case HARD:
                return 0.75; // less merging
            case VERY_HARD:
                return 0.6;  // considerably less merging
            case EXTREME:
                return 0.45;  // minimal merging
            case EXTREME_PLUS:
                return 0.3;  // extremely minimal merging
            case NORMAL:
            default:
                return 1.0;
        }
    }

    /**
     * Multiplier applied to check interval (in ticks).
     * Higher difficulty => checks happen less frequently (higher interval).
     */
    public double getCheckIntervalModifier() {
        switch (this) {
            case EASY:
                return 0.8; // more frequent checks
            case HARD:
                return 1.25; // less frequent
            case VERY_HARD:
                return 1.4; // noticeably less frequent
            case EXTREME:
                return 1.6;  // much less frequent
            case EXTREME_PLUS:
                return 2.0;  // very infrequent checks
            case NORMAL:
            default:
                return 1.0;
        }
    }

    /**
     * Damage multiplier applied to damage taken by players.
     */
    public double getPlayerDamageMultiplier() {
        switch (this) {
            case EASY:
                return 0.9;
            case HARD:
                return 1.2;
            case VERY_HARD:
                return 1.4;
            case EXTREME:
                return 1.7;
            case EXTREME_PLUS:
                return 2.2;
            case NORMAL:
            default:
                return 1.0;
        }
    }

    /**
     * Multiplier for mob max health when they spawn.
     */
    public double getMobHealthMultiplier() {
        switch (this) {
            case EASY:
                return 0.9;
            case HARD:
                return 1.25;
            case VERY_HARD:
                return 1.5;
            case EXTREME:
                return 1.8;
            case EXTREME_PLUS:
                return 2.5;
            case NORMAL:
            default:
                return 1.0;
        }
    }

    /**
     * Multiplier applied to natural regeneration amounts.
     * Values < 1 reduce effective regen.
     */
    public double getNaturalRegenMultiplier() {
        switch (this) {
            case EASY:
                return 1.1;
            case HARD:
                return 0.8;
            case VERY_HARD:
                return 0.6;
            case EXTREME:
                return 0.4;
            case EXTREME_PLUS:
                return 0.2;
            case NORMAL:
            default:
                return 1.0;
        }
    }

    /**
     * Multiplier for drop quantities (items dropped by mobs).
     * Values < 1 reduce drops.
     */
    public double getDropRateMultiplier() {
        switch (this) {
            case EASY:
                return 1.1;
            case HARD:
                return 0.9;
            case VERY_HARD:
                return 0.8;
            case EXTREME:
                return 0.6;
            case EXTREME_PLUS:
                return 0.4;
            case NORMAL:
            default:
                return 1.0;
        }
    }
}
