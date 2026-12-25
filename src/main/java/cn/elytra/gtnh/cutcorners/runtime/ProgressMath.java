package cn.elytra.gtnh.cutcorners.runtime;

/** No game dependencies: the same math is exercised by unit and runtime tests. */
public final class ProgressMath {
    public static final int MAX_PURIFICATION_SPEED = 20;
    public static final int STEAM_OVEN_POLL_TICKS = 16;
    public static final int STEAM_OVEN_COOK_MAX = 256;
    public static final int STEAM_OVEN_NATIVE_INTERVALS = 17;

    private ProgressMath() {}

    public static int increment(int progress, int maximum, int multiplier) {
        // Negative progress is GT's power-stutter recovery, not productive work.
        if (progress < 0 || maximum <= progress || multiplier <= 1) return 1;
        return (int) Math.min((long) multiplier, (long) maximum - progress);
    }

    /** Native work has already subtracted one step. Saturate without long overflow. */
    public static long afterExtraWork(long remaining, long step, int multiplier) {
        if (remaining <= 0 || step <= 0 || multiplier <= 1) return remaining;
        long extra = multiplier - 1L;
        if (step > remaining / extra) return 0;
        return remaining - step * extra;
    }

    public static int duration(int original, int multiplier) {
        if (original <= 0 || multiplier <= 1) return original;
        return (int) Math.max(1L, ((long) original + multiplier - 1) / multiplier);
    }

    /** Cap purification speedup so at most one modulo-20 phase fires per real tick. */
    public static int purificationSpeed(int speed) {
        return Math.max(1, Math.min(MAX_PURIFICATION_SPEED, speed));
    }

    /** Preserve the miner's extraction-at-duration-1 boundary when its clock changes. */
    public static int miningProgress(int progress, int previous, int next) {
        if (progress < 0 || previous <= 0 || next <= 0 || previous == next) return progress;
        if (next == 1) return 0;
        // Extraction already happened at this boundary; let the next native
        // counter increment finish the cycle without extracting a second block.
        if (progress >= previous - 1) return next - 1;
        // Incomplete work must still reach the extraction boundary once.
        return (int) Math.min(next - 2L, (long) progress * next / previous);
    }

    /** Convert or clamp mining progress while paused (mMaxProgresstime == 0). */
    public static int miningProgressWhenPaused(int progress, int lastDuration, int nativeSpeed, int nextDuration) {
        if (progress <= 0 || nextDuration <= 0) return progress;
        int previous = lastDuration > 0 ? lastDuration : nativeSpeed;
        if (previous <= 0 || previous == nextDuration) {
            return Math.min(progress, nextDuration - 1);
        }
        return miningProgress(progress, previous, nextDuration);
    }

    /** Scale the Steam Oven's 16-tick cooking step without overshooting its 256 completion bound. */
    public static int steamOvenIncrement(int cookTime, int multiplier) {
        if (cookTime <= 0 || cookTime >= STEAM_OVEN_COOK_MAX || multiplier <= 1) {
            return STEAM_OVEN_POLL_TICKS;
        }
        long scaled = (long) STEAM_OVEN_POLL_TICKS * multiplier;
        return (int) Math.min(scaled, (long) STEAM_OVEN_COOK_MAX - cookTime);
    }

    /** Tie Steam Oven cycle steam cost to the quantized 16-tick intervals actually elapsed. */
    public static int steamOvenSteamCost(int baseSteam, int multiplier) {
        if (baseSteam <= 0 || multiplier <= 1) return baseSteam;
        long step = (long) STEAM_OVEN_POLL_TICKS * multiplier;
        long cookingPolls = ((STEAM_OVEN_COOK_MAX - 1L) + step - 1L) / step;
        long totalIntervals = cookingPolls + 1L;
        return (int) Math.max(1L, ((long) baseSteam * totalIntervals + (STEAM_OVEN_NATIVE_INTERVALS - 1L))
            / STEAM_OVEN_NATIVE_INTERVALS);
    }
}
