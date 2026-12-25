package cn.elytra.gtnh.cutcorners.runtime;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressMathTest {
    @Test void cyclesRoundUpAndNeverRepeatScale() {
        for (int maximum : new int[]{1,2,9,10,11,19,20,99,100,198,300,1200,2400,512000}) {
            for (int speed : new int[]{1,2,3,10,1000}) {
                for (int batch=0; batch<3; batch++) {
                    int progress=0,ticks=0;
                    while(progress<maximum) { progress+=ProgressMath.increment(progress,maximum,speed); ticks++; }
                    assertEquals(ProgressMath.duration(maximum,speed),ticks);
                    assertEquals(maximum,progress);
                }
            }
        }
    }
    @Test void powerStutterRemainsARealTickCooldown() {
        int progress=-100;
        for(int tick=0;tick<100;tick++) progress+=ProgressMath.increment(progress,200,10);
        assertEquals(0,progress);
        assertEquals(10,ProgressMath.increment(progress,200,10));
    }
    @Test void computationSaturatesWithoutOverflowAndPreservesDisabledWork() {
        assertEquals(900,ProgressMath.afterExtraWork(990,10,10));
        assertEquals(0,ProgressMath.afterExtraWork(5,10,10));
        assertEquals(0,ProgressMath.afterExtraWork(Long.MAX_VALUE,Long.MAX_VALUE,1000));
        assertEquals(100,ProgressMath.afterExtraWork(100,10,1));
        assertEquals(100,ProgressMath.afterExtraWork(100,0,10));
    }
    @Test void disabledAndIdleKeepTheOriginalStep() {
        assertEquals(1,ProgressMath.increment(10,100,1));
        assertEquals(1,ProgressMath.increment(0,0,10));
        assertEquals(1,ProgressMath.increment(-1,0,1000));
        assertEquals(0,ProgressMath.duration(0,10));
    }
    @Test void nearIntegerLimitCannotWrapAndShortRecipesTakeOneTick() {
        assertEquals(4,ProgressMath.increment(Integer.MAX_VALUE-4,Integer.MAX_VALUE,1000));
        assertEquals(214748365,ProgressMath.duration(Integer.MAX_VALUE,10));
        assertEquals(1,ProgressMath.duration(1,1000));
    }
    @Test void miningClockChangesKeepCompletedAndPendingExtractionSeparate() {
        assertEquals(16, ProgressMath.miningProgress(80, 160, 32));
        assertEquals(30, ProgressMath.miningProgress(158, 160, 32));
        assertEquals(31, ProgressMath.miningProgress(159, 160, 32));
        assertEquals(159, ProgressMath.miningProgress(31, 32, 160));
        assertEquals(-100, ProgressMath.miningProgress(-100, 160, 32));
        assertEquals(0, ProgressMath.miningProgress(158, 160, 1));
        assertEquals(536_870_911, ProgressMath.miningProgress(1, 4, Integer.MAX_VALUE));
    }

    @Test void furnaceAndSpecialFurnaceStepToExactThresholdEvenAcrossSpeedChanges() {
        for (int max : new int[]{200, 100}) {
            for (int speed : new int[]{1, 2, 3, 5, 7, 10, 13, 100, 1000}) {
                int cookTime = 0;
                int ticks = 0;
                while (cookTime != max) {
                    cookTime += ProgressMath.increment(cookTime, max, speed);
                    ticks++;
                    assertTrue(cookTime <= max, "Strict == threshold must never be overshot");
                }
                assertEquals(ProgressMath.duration(max, speed), ticks);
            }
        }

        // Mid-cycle multiplier jump (1x -> 100x/1000x) must still hit exact == 200 / 100.
        int vanillaCook = 150;
        vanillaCook += ProgressMath.increment(vanillaCook, 200, 100);
        assertEquals(200, vanillaCook);

        int efrCook = 75;
        efrCook += ProgressMath.increment(efrCook, 100, 1000);
        assertEquals(100, efrCook);

        // Native 1x EFR Blast Furnace/Smoker keeps 100-tick duration (no extra / 2).
        int nativeEfrTicks = 0;
        int nativeEfrCook = 0;
        while (nativeEfrCook != 100) {
            nativeEfrCook += ProgressMath.increment(nativeEfrCook, 100, 1);
            nativeEfrTicks++;
        }
        assertEquals(100, nativeEfrTicks);
    }

    @Test void purificationSpeedCapLimitsModulo20PhasesToAtMostOnePerRealTick() {
        assertEquals(1, ProgressMath.purificationSpeed(-5));
        assertEquals(1, ProgressMath.purificationSpeed(0));
        assertEquals(1, ProgressMath.purificationSpeed(1));
        assertEquals(10, ProgressMath.purificationSpeed(10));
        assertEquals(20, ProgressMath.purificationSpeed(20));
        assertEquals(20, ProgressMath.purificationSpeed(21));
        assertEquals(20, ProgressMath.purificationSpeed(100));
        assertEquals(20, ProgressMath.purificationSpeed(1000));

        for (int requested : new int[]{1, 2, 5, 10, 17, 20, 25, 100, 1000}) {
            int speed = ProgressMath.purificationSpeed(requested);
            int totalPhases = 0;
            int cycleTicks = ProgressMath.duration(2400, speed);
            for (int tick = 0; tick < cycleTicks; tick++) {
                int phasesThisTick = 0;
                for (int i = 0; i < speed; i++) {
                    long virtualTick = (long) tick * speed + i;
                    if (virtualTick % 20 == 0) {
                        phasesThisTick++;
                        totalPhases++;
                    }
                }
                assertTrue(phasesThisTick <= 1, "At most one mod-20 phase per real tick at requested=" + requested);
            }
            if (2400 % speed == 0) {
                assertEquals(120, totalPhases);
            }
        }
    }

    @Test void minerPausedProgressConvertsAndClampsWithoutSkippingExtraction() {
        // Paused mid-cycle at 1x (mSpeed=160), raised to 5x (duration=32).
        assertEquals(20, ProgressMath.miningProgressWhenPaused(100, 160, 160, 32));
        // Paused right before extraction (159/160) -> resumes at 31/32 (extracts once on resume).
        assertEquals(31, ProgressMath.miningProgressWhenPaused(159, 160, 160, 32));
        assertEquals(0, ProgressMath.miningProgressWhenPaused(159, 160, 160, 1));
        // Legacy save without persisted lastDuration falls back to native mSpeed.
        assertEquals(20, ProgressMath.miningProgressWhenPaused(100, 0, 160, 32));
        // Idempotent while remaining paused at the same duration.
        assertEquals(20, ProgressMath.miningProgressWhenPaused(20, 32, 160, 32));
        // Overshot value clamped below duration so energy check (duration - progress) stays positive.
        assertEquals(31, ProgressMath.miningProgressWhenPaused(100, 32, 160, 32));
        // Idle and power-stutter progress remain unchanged.
        assertEquals(0, ProgressMath.miningProgressWhenPaused(0, 160, 160, 32));
        assertEquals(-50, ProgressMath.miningProgressWhenPaused(-50, 160, 160, 32));

        // Simulate active -> pause -> multiplier 1x->5x -> stay paused -> resume -> extract once.
        int mSpeed = 160;
        int duration = ProgressMath.duration(mSpeed, 1);
        int lastDuration = duration;
        int progress = 100;
        // Pause sets mMaxProgresstime = 0; change multiplier to 5x.
        duration = ProgressMath.duration(mSpeed, 5);
        for (int pausedTick = 0; pausedTick < 3; pausedTick++) {
            progress = ProgressMath.miningProgressWhenPaused(progress, lastDuration, mSpeed, duration);
            lastDuration = duration;
            assertTrue(progress >= 0 && progress < duration);
            assertTrue(duration - progress >= 1);
        }
        assertEquals(20, progress);
        int extractions = 0;
        int maxProgress = 0;
        for (int tick = 0; tick < 20; tick++) {
            // super.onPostTick increments only if maxProgress > 0
            if (maxProgress > 0) {
                progress++;
                if (progress >= maxProgress) {
                    progress = 0;
                    maxProgress = 0;
                    break;
                }
            }
            maxProgress = duration;
            if (progress == duration - 1) {
                extractions++;
            }
        }
        assertEquals(1, extractions);
    }

    @Test void steamOvenIncrementAndSteamCostStayQuantized() {
        assertEquals(8000, ProgressMath.steamOvenSteamCost(8000, 1));
        assertEquals(4236, ProgressMath.steamOvenSteamCost(8000, 2));
        assertEquals(2353, ProgressMath.steamOvenSteamCost(8000, 5));
        assertEquals(942, ProgressMath.steamOvenSteamCost(8000, 16));
        assertEquals(942, ProgressMath.steamOvenSteamCost(8000, 100));
        assertEquals(942, ProgressMath.steamOvenSteamCost(8000, 1000));
        assertEquals(0, ProgressMath.steamOvenSteamCost(0, 10));
        assertEquals(1, ProgressMath.steamOvenSteamCost(1, 1000));
        assertTrue(ProgressMath.steamOvenSteamCost(Integer.MAX_VALUE, 5) > 0);

        double nativeRate = 8000.0 / (17 * 16);
        for (int speed : new int[]{1, 2, 3, 4, 5, 8, 10, 15, 16, 20, 100, 1000}) {
            int steamCost = ProgressMath.steamOvenSteamCost(8000, speed);
            int cookTime = 1; // startup poll consumed 1 interval
            int cookingPolls = 0;
            while (cookTime < ProgressMath.STEAM_OVEN_COOK_MAX) {
                cookTime += ProgressMath.steamOvenIncrement(cookTime, speed);
                cookingPolls++;
            }
            int totalIntervals = 1 + cookingPolls;
            assertEquals(speed == 1 ? 257 : 256, cookTime);
            int expectedSteam = (int) Math.max(1L, (8000L * totalIntervals + 16L) / 17L);
            assertEquals(expectedSteam, steamCost);
            double effectiveRate = (double) steamCost / (totalIntervals * 16.0);
            assertTrue(effectiveRate >= nativeRate - 1e-6, "Steam rate must not drop below native at speed=" + speed);
        }

        // Mid-cycle multiplier jump completes cleanly on the next 16-tick poll.
        int cookTime = 241;
        cookTime += ProgressMath.steamOvenIncrement(cookTime, 100);
        assertEquals(256, cookTime);
    }
}
