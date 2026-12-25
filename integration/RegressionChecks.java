package runtimechecks;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/** Targeted regression checks for GTNH 2.9.3 + runtime bug fixes (H1-H4, M1-M6, L1-L3, client-side safety). */
public final class RegressionChecks extends CoverageExtraChecks {
    static int furnaceCoord = 0;
    static int minerCoord = 0;
    static int steamOvenCoord = 0;

    static void loadChunk(Object w, int bx, int bz) throws Exception {
        Object provider = call(w, "getChunkProvider", "func_72863_F", new Class<?>[]{});
        call(provider, "loadChunk", "func_73158_c", new Class<?>[]{int.class, int.class}, bx >> 4, bz >> 4);
    }

    static Object findBlock(String registryName, String classSuffix) throws Exception {
        Object blockReg = get(c("net.minecraft.block.Block"), "blockRegistry", "field_149771_c");
        Object air = get(c("net.minecraft.init.Blocks"), "air", "field_150350_a");
        Object b = call(blockReg, "getObject", "func_82594_a", new Class<?>[]{String.class}, registryName);
        if (b != null && b != air) return b;
        for (Object candidate : (Iterable<?>) blockReg) {
            if (candidate == null) continue;
            if (candidate.getClass().getName().endsWith(classSuffix)) {
                String name = String.valueOf(call(blockReg, "getNameForObject", "func_148750_c", new Class<?>[]{Object.class}, candidate));
                if (!name.toLowerCase(Locale.ROOT).contains("lit")) return candidate;
            }
        }
        throw new IllegalStateException("Missing block " + registryName + " (" + classSuffix + ")");
    }

    static Object findSmeltInput(String kind) throws Exception {
        Class<?> stackClass = c("net.minecraft.item.ItemStack");
        Object vanillaRecipes = call(c("net.minecraft.item.crafting.FurnaceRecipes"), "smelting", "func_77602_a", new Class<?>[]{});
        Map<?, ?> smelting = (Map<?, ?>) call(vanillaRecipes, "getSmeltingList", "func_77599_b", new Class<?>[]{});
        Method vanillaLookup = meth(vanillaRecipes.getClass(), "getSmeltingResult", "func_151395_a", stackClass);
        Object specialMgr = null;
        Method specialLookup = null;
        if (kind.equals("smoker")) {
            Class<?> rc = c("ganymedes01.etfuturum.recipes.SmokerRecipes");
            specialMgr = rc.getMethod("smelting").invoke(null);
            specialLookup = rc.getMethod("getSmeltingResult", stackClass);
        } else if (kind.equals("blast_furnace")) {
            Class<?> rc = c("ganymedes01.etfuturum.recipes.BlastFurnaceRecipes");
            specialMgr = rc.getMethod("smelting").invoke(null);
            specialLookup = rc.getMethod("getSmeltingResult", stackClass);
        }
        Object fallback = null;
        for (Object candidate : smelting.keySet()) {
            if (candidate == null) continue;
            Object copy = copyStack(candidate);
            count.setInt(copy, 1);
            if (((Number) damage.invoke(copy)).intValue() == 32767) {
                call(copy, "setItemDamage", "func_77964_b", new Class<?>[]{int.class}, 0);
            }
            if (specialMgr != null) {
                if (specialLookup.invoke(specialMgr, copy) == null) continue;
                return copy;
            }
            if (vanillaLookup.invoke(vanillaRecipes, copy) == null) continue;
            if (fallback == null) fallback = copy;
            if (items(new Object[]{copy}).startsWith("minecraft:potato:")) return copy;
        }
        if (fallback != null) return fallback;
        if (specialMgr != null) {
            Class<?> itemClass = c("net.minecraft.item.Item");
            Constructor<?> ctor = stackClass.getConstructor(itemClass, int.class, int.class);
            for (Object item : (Iterable<?>) registry) {
                if (item == null) continue;
                Object probe = ctor.newInstance(item, 1, 0);
                try {
                    if (specialLookup.invoke(specialMgr, probe) != null) return probe;
                } catch (Throwable ignored) {}
            }
        }
        throw new IllegalStateException("No valid smelting input found for " + kind);
    }

    static Map<String, Object> furnaceCase(String kind, String blockId, String classSuffix, int nativeTicks,
                                           int speed, boolean furnacesFlag, boolean enabledFlag,
                                           int switchAtTick, int switchToSpeed, Object sampleInput) throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        cfg.getField("enabled").setBoolean(null, enabledFlag);
        cfg.getField("furnaces").setBoolean(null, furnacesFlag);
        cfg.getField("multiplier").setInt(null, speed);

        Object w = world();
        Class<?> blockClass = c("net.minecraft.block.Block"), stackClass = c("net.minecraft.item.ItemStack"), itemClass = c("net.minecraft.item.Item");
        Object air = get(c("net.minecraft.init.Blocks"), "air", "field_150350_a");
        Object block = findBlock(blockId, classSuffix);
        int x = 2100 + 4 * furnaceCoord++, y = 250, z = 2100;
        loadChunk(w, x, z);
        call(w, "setBlock", "func_147465_d", new Class<?>[]{int.class, int.class, int.class, blockClass, int.class, int.class}, x, y, z, block, 0, 3);
        try {
            Object tile = call(w, "getTileEntity", "func_147438_o", new Class<?>[]{int.class, int.class, int.class}, x, y, z);
            check(tile != null, "Missing tile entity for " + kind);
            Object input = copyStack(sampleInput);
            count.setInt(input, 1);
            Object coalItem = call(registry, "getObject", "func_82594_a", new Class<?>[]{String.class}, "minecraft:coal");
            Object coal = stackClass.getConstructor(itemClass, int.class, int.class).newInstance(coalItem, 2, 0);
            call(tile, "setInventorySlotContents", "func_70299_a", new Class<?>[]{int.class, stackClass}, 0, input);
            call(tile, "setInventorySlotContents", "func_70299_a", new Class<?>[]{int.class, stackClass}, 1, coal);

            int ticks = 0, cookAt10 = -1, cookAtSwitch = -1;
            Object output = null;
            int limit = nativeTicks + 100;
            while (ticks < limit) {
                long now = ((Number) call(w, "getTotalWorldTime", "func_82737_E", new Class<?>[]{})).longValue();
                Object info = call(w, "getWorldInfo", "func_72912_H", new Class<?>[]{});
                call(info, "incrementTotalWorldTime", "func_82572_b", new Class<?>[]{long.class}, now + 1);
                call(tile, "updateEntity", "func_145845_h", new Class<?>[]{});
                ticks++;
                int cookNow = ((Number) get(tile, "furnaceCookTime", "field_145961_j")).intValue();
                output = call(tile, "getStackInSlot", "func_70301_a", new Class<?>[]{int.class}, 2);
                if (ticks == 10) cookAt10 = cookNow;
                if (switchAtTick > 0 && ticks == switchAtTick) {
                    cookAtSwitch = cookNow;
                    check(output == null, kind + " completed before mid-cycle switch at tick " + ticks);
                    check(cookNow == switchAtTick, kind + " cookTime before switch=" + cookNow + " expected=" + switchAtTick);
                    cfg.getField("multiplier").setInt(null, switchToSpeed);
                }
                if (output != null) break;
            }
            int expectedTicks;
            if (switchAtTick > 0) {
                int remaining = nativeTicks - switchAtTick;
                expectedTicks = switchAtTick + (remaining + switchToSpeed - 1) / switchToSpeed;
            } else {
                int eff = (enabledFlag && furnacesFlag) ? speed : 1;
                expectedTicks = (nativeTicks + eff - 1) / eff;
            }
            check(output != null, kind + " stalled/did not produce output after " + ticks + " ticks (speed=" + speed + ", switch=" + switchToSpeed + ")");
            check(ticks == expectedTicks, kind + " ticks=" + ticks + " expected=" + expectedTicks + " (speed=" + speed + ", furnaces=" + furnacesFlag + ", enabled=" + enabledFlag + ", switch=" + switchAtTick + "->" + switchToSpeed + ")");
            int cookAfter = ((Number) get(tile, "furnaceCookTime", "field_145961_j")).intValue();
            check(cookAfter == 0, kind + " cookTime did not reset after smelt: " + cookAfter);
            if (switchAtTick == 0 && enabledFlag && furnacesFlag && speed == 5) {
                check(cookAt10 == 50, kind + " mid-cook progress at tick 10 was " + cookAt10 + " expected 50 (GUI sync / step increment check)");
            }
            Map<String, Object> r = new LinkedHashMap<String, Object>();
            r.put("kind", kind);
            r.put("speed", speed);
            r.put("furnaces", furnacesFlag);
            r.put("enabled", enabledFlag);
            if (switchAtTick > 0) r.put("mid_cycle_switch", switchAtTick + "->x" + switchToSpeed);
            r.put("ticks", ticks);
            r.put("expected_ticks", expectedTicks);
            r.put("cook_at_10", cookAt10);
            if (switchAtTick > 0) r.put("cook_at_switch", cookAtSwitch);
            r.put("output", items(new Object[]{output}));
            return r;
        } finally {
            call(w, "setBlock", "func_147465_d", new Class<?>[]{int.class, int.class, int.class, blockClass, int.class, int.class}, x, y, z, air, 0, 3);
        }
    }

    static List<Object> furnaces() throws Exception {
        List<Object> rows = new ArrayList<Object>();
        String[][] specs = new String[][]{
            {"vanilla", "minecraft:furnace", "BlockFurnace", "200"},
            {"smoker", "etfuturum:smoker", "BlockSmoker", "100"},
            {"blast_furnace", "etfuturum:blast_furnace", "BlockBlastFurnace", "100"}
        };
        for (String[] spec : specs) {
            String kind = spec[0], blockId = spec[1], suffix = spec[2];
            int nativeTicks = Integer.parseInt(spec[3]);
            Object input = findSmeltInput(kind);
            rows.add(furnaceCase(kind, blockId, suffix, nativeTicks, 1, true, true, 0, 0, input));
            rows.add(furnaceCase(kind, blockId, suffix, nativeTicks, 5, true, true, 0, 0, input));
            rows.add(furnaceCase(kind, blockId, suffix, nativeTicks, 5, false, true, 0, 0, input));
            rows.add(furnaceCase(kind, blockId, suffix, nativeTicks, 5, true, false, 0, 0, input));
            rows.add(furnaceCase(kind, blockId, suffix, nativeTicks, 1, true, true, 53, 8, input));
        }
        return rows;
    }

    static Object makeResearchStation(boolean withHolderItem) throws Exception {
        Base base = new Base();
        Object controller = c("gregtech.api.metatileentity.BaseMetaTileEntity").newInstance();
        fld(controller.getClass(), "worldObj", "field_145850_b").set(controller, base.world);
        fld(controller.getClass(), "yCoord", "field_145848_d").setInt(controller, 250);
        Object machine = c("gregtech.api.interfaces.metatileentity.IMetaTileEntity")
            .getMethod("newMetaEntity", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity"))
            .invoke(prototype("MTEResearchStation", -1), controller);
        c("gregtech.api.metatileentity.MetaTileEntity")
            .getMethod("setBaseMetaTileEntity", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity"))
            .invoke(machine, controller);
        set(controller, "mStoredEnergy", 1000000L);
        set(controller, "mOwnerUuid", UUID.fromString("00000000-0000-0000-0000-000000000001"));
        set(controller, "mOwnerName", "RegressionChecks");
        Object hatch = cloneMachine(prototype("hatch.energy", 1), new Base());
        ((Collection) get(machine, "mEnergyHatches")).add(hatch);
        Object holder = cloneMachine(prototype("MTEHatchObjectHolder", -1), new Base());
        ((Object[]) get(holder, "mInventory"))[0] = withHolderItem ? outputStack() : null;
        ((Collection) get(machine, "eHolders")).add(holder);
        stage(machine, 20, true);
        set(machine, "maxEUinputMin", 32L);
        set(machine, "eMaxAmpereFlow", 1L);
        set(machine, "eAmpereFlow", 1L);
        return machine;
    }

    static Map<String, Object> researchStationGuards() throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        Object oldBlacklist = cfg.getField("recipeMapBlacklist").get(null);
        cfg.getField("enabled").setBoolean(null, true);
        cfg.getField("gregTech").setBoolean(null, true);
        cfg.getField("multiplier").setInt(null, 5);
        Method onRunning = declared(c("tectech.thing.metaTileEntity.multi.MTEResearchStation"), "onRunningTick", c("net.minecraft.item.ItemStack"));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        try {
            // 1. Packet-loss gate: 0 < eAvailableData < eRequiredData -> native 1x drip only
            Object mLoss = makeResearchStation(true);
            set(mLoss, "eAvailableData", 5L);
            set(mLoss, "eRequiredData", 10L);
            set(mLoss, "computationRemaining", 500L);
            set(mLoss, "computationRequired", 500L);
            boolean okLoss = (Boolean) onRunning.invoke(mLoss, new Object[]{null});
            long remLoss = ((Number) get(mLoss, "computationRemaining")).longValue();
            check(okLoss && remLoss == 495L, "Research packet-loss gate bypassed: ok=" + okLoss + " rem=" + remLoss + " expected 495");
            out.put("packet_loss_remaining", remLoss);

            // 2. Control: eAvailableData >= eRequiredData -> accelerated 5x
            Object mOk = makeResearchStation(true);
            set(mOk, "eAvailableData", 10L);
            set(mOk, "eRequiredData", 10L);
            set(mOk, "computationRemaining", 500L);
            set(mOk, "computationRequired", 500L);
            boolean okFull = (Boolean) onRunning.invoke(mOk, new Object[]{null});
            long remFull = ((Number) get(mOk, "computationRemaining")).longValue();
            check(okFull && remFull == 450L, "Research normal acceleration broken: ok=" + okFull + " rem=" + remFull + " expected 450");
            out.put("normal_5x_remaining", remFull);

            // 3. recipeMapBlacklist respected
            Object map = c("gregtech.api.interfaces.tileentity.RecipeMapWorkable").getMethod("getRecipeMap").invoke(mOk);
            if (map == null) {
                map = get(c("tectech.recipe.TecTechRecipeMaps"), "researchStationFakeRecipes");
            }
            check(map != null, "MTEResearchStation recipe map not found");
            String mapName = (String) get(map, "unlocalizedName");
            cfg.getField("recipeMapBlacklist").set(null, new String[]{mapName});
            Object mBlack = makeResearchStation(true);
            set(mBlack, "eAvailableData", 10L);
            set(mBlack, "eRequiredData", 1L);
            set(mBlack, "computationRemaining", 500L);
            set(mBlack, "computationRequired", 500L);
            boolean okBlack = (Boolean) onRunning.invoke(mBlack, new Object[]{null});
            long remBlack = ((Number) get(mBlack, "computationRemaining")).longValue();
            check(okBlack && remBlack == 490L, "Research blacklist ignored for " + mapName + ": rem=" + remBlack + " expected 490");
            out.put("blacklisted_map", mapName);
            out.put("blacklisted_remaining", remBlack);
            cfg.getField("recipeMapBlacklist").set(null, oldBlacklist);

            // 4. STRUCTURE_INCOMPLETE (empty holder slot 0) stops machine via resetProgress()
            Object mInc = makeResearchStation(false);
            set(mInc, "eAvailableData", 10L);
            set(mInc, "eRequiredData", 1L);
            set(mInc, "computationRemaining", 500L);
            set(mInc, "computationRequired", 500L);
            onRunning.invoke(mInc, new Object[]{null});
            int maxAfter = ((Number) get(mInc, "mMaxProgresstime")).intValue();
            long remInc = ((Number) get(mInc, "computationRemaining")).longValue();
            check(maxAfter == 0, "Research STRUCTURE_INCOMPLETE did not stop machine: mMaxProgresstime=" + maxAfter);
            check(remInc == 0L, "Research STRUCTURE_INCOMPLETE did not reset computationRemaining: rem=" + remInc + " expected 0");
            out.put("incomplete_max_progress", maxAfter);
            out.put("incomplete_remaining", remInc);

            // 5. Isolate MTEResearchStationMixin mMaxProgresstime <= 0 guard (holder present, mMaxProgresstime=0 -> native 1x only)
            Object mZero = makeResearchStation(true);
            set(mZero, "mMaxProgresstime", 0);
            set(mZero, "eAvailableData", 10L);
            set(mZero, "eRequiredData", 1L);
            set(mZero, "computationRemaining", 500L);
            set(mZero, "computationRequired", 500L);
            boolean okZero = (Boolean) onRunning.invoke(mZero, new Object[]{null});
            long remZero = ((Number) get(mZero, "computationRemaining")).longValue();
            check(okZero && remZero == 490L, "Research mMaxProgresstime<=0 guard bypassed: ok=" + okZero + " rem=" + remZero + " expected 490");
            out.put("zero_max_progress_remaining", remZero);
            return out;
        } finally {
            cfg.getField("recipeMapBlacklist").set(null, oldBlacklist);
        }
    }

    static List<Object> becPauseStepSubtick() throws Exception {
        fixtures();
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        cfg.getField("enabled").setBoolean(null, true);
        cfg.getField("gregTech").setBoolean(null, true);
        List<Object> rows = new ArrayList<Object>();
        Class<?> tier = c("gregtech.api.enums.NaniteTier");
        Class<?> stepClass = c("tectech.thing.metaTileEntity.multi.bec.MTEBECIONode$RecipeStep");
        Constructor<?> stepCtor = stepClass.getDeclaredConstructor(tier, int.class, int.class, int.class);
        stepCtor.setAccessible(true);
        Method inc = declared(c("tectech.thing.metaTileEntity.multi.bec.MTEBECIONode"), "incrementProgressTime");
        Object water = c("net.minecraftforge.fluids.FluidRegistry").getMethod("getFluid", String.class).invoke(null, "water");

        for (int speed : new int[]{1, 5}) {
            cfg.getField("multiplier").setInt(null, speed);
            Object node = cloneMachine(prototype("tectech.thing.metaTileEntity.multi.bec.MTEBECIONode", -1), new Base());
            stage(node, 200, true);
            set(node, "mProgresstime", 20);
            set(node, "subtickCounter", 0);
            Object assembler = allocate(assemblerFixture);
            set(assembler, "mMaxProgresstime", 200);
            set(assembler, "nanites", 1);
            set(assembler, "tier", get(tier, "Carbon"));
            Object hatch = allocate(losFixture);
            set(hatch, "assembler", assembler);
            set(node, "losHatch", hatch);
            set(node, "powered", true);
            set(node, "parallelRecipesInProgress", 10);
            List<Object> steps = new ArrayList<Object>();
            steps.add(stepCtor.newInstance(get(tier, "Carbon"), 0, 20, 0));
            steps.add(stepCtor.newInstance(get(tier, "Carbon"), 20, 200, 1));
            set(node, "recipeSteps", steps);
            Object required = c("tectech.mechanics.boseEinsteinCondensate.CondensateList").newInstance();
            Object consumed = required.getClass().newInstance();
            required.getClass().getMethod("addTo", Object.class, long.class).invoke(required, water, 12L);
            set(node, "requiredCondensate", required);
            set(node, "consumedCondensate", consumed);

            Object pause = allocate(pauseFixture);
            try {
                set(pause, "control", get(c("tectech.thing.metaTileEntity.hatch.bec.MTEHatchIONodeController$Control"), "PAUSE"));
                set(pause, "pauseMode", get(c("tectech.thing.metaTileEntity.hatch.bec.MTEHatchIONodeController$PauseMode"), "PAUSE_STEP"));
            } catch (ClassNotFoundException ignored) {
                set(pause, "mode", get(c("tectech.thing.metaTileEntity.hatch.bec.MTEHatchIONodeController$Mode"), "PAUSE_STEP"));
            }
            ((List) get(node, "controllerHatches")).add(pause);

            inc.invoke(node);
            int sub1 = ((Number) get(node, "subtickCounter")).intValue();
            String state1 = String.valueOf(get(node, "state"));
            int prog1 = ((Number) get(node, "mProgresstime")).intValue();
            check(sub1 == 1, "BEC PAUSE_STEP speed=" + speed + " corrupted subtickCounter=" + sub1 + " expected 1");
            check(state1.equals("PausedStep"), "BEC PAUSE_STEP speed=" + speed + " state=" + state1);
            check(prog1 == 20, "BEC PAUSE_STEP speed=" + speed + " moved progress=" + prog1);

            inc.invoke(node);
            int sub2 = ((Number) get(node, "subtickCounter")).intValue();
            String state2 = String.valueOf(get(node, "state"));
            check(sub2 == 2, "BEC PAUSE_STEP second tick speed=" + speed + " subtickCounter=" + sub2 + " expected 2");
            check(state2.equals("PausedStep"), "BEC PAUSE_STEP second tick state=" + state2);

            Map<String, Object> r = new LinkedHashMap<String, Object>();
            r.put("speed", speed);
            r.put("mode", "pause-step-boundary");
            r.put("subtick_after_1", sub1);
            r.put("subtick_after_2", sub2);
            r.put("state", state2);
            rows.add(r);
        }

        // Unpowered halt should not spin subtickCounter
        cfg.getField("multiplier").setInt(null, 5);
        Object unp = cloneMachine(prototype("tectech.thing.metaTileEntity.multi.bec.MTEBECIONode", -1), new Base());
        stage(unp, 200, true);
        set(unp, "mProgresstime", 10);
        set(unp, "subtickCounter", 0);
        Object assembler = allocate(assemblerFixture);
        set(assembler, "mMaxProgresstime", 200);
        set(assembler, "nanites", 1);
        set(assembler, "tier", get(tier, "Carbon"));
        Object hatch = allocate(losFixture);
        set(hatch, "assembler", assembler);
        set(unp, "losHatch", hatch);
        set(unp, "powered", false);
        set(unp, "parallelRecipesInProgress", 10);
        List<Object> steps = new ArrayList<Object>();
        steps.add(stepCtor.newInstance(get(tier, "Carbon"), 0, 200, 0));
        set(unp, "recipeSteps", steps);
        Object required = c("tectech.mechanics.boseEinsteinCondensate.CondensateList").newInstance();
        set(unp, "requiredCondensate", required);
        set(unp, "consumedCondensate", required.getClass().newInstance());
        inc.invoke(unp);
        check(((Number) get(unp, "subtickCounter")).intValue() == 0, "BEC Unpowered mutated subtickCounter");
        check(String.valueOf(get(unp, "state")).equals("Unpowered"), "BEC Unpowered state=" + get(unp, "state"));
        Map<String, Object> ru = new LinkedHashMap<String, Object>();
        ru.put("speed", 5);
        ru.put("mode", "unpowered");
        ru.put("subtick_after_1", get(unp, "subtickCounter"));
        ru.put("state", String.valueOf(get(unp, "state")));
        rows.add(ru);
        return rows;
    }

    static final class MinerBase extends Base {
        final int x = 3000 + 32 * minerCoord++, y = 160, z = 3000;
        long timer;
        MinerBase() throws Exception {
            allowed = true;
            loadChunk(world, x, z);
            Object air = get(c("net.minecraft.init.Blocks"), "air", "field_150350_a");
            for (int dx = 0; dx <= 4; dx++) for (int dy = -5; dy <= 0; dy++) place(dx, dy, 0, air);
        }
        void place(int dx, int dy, int dz, Object block) throws Exception {
            call(world, "setBlock", "func_147465_d",
                new Class<?>[]{int.class, int.class, int.class, c("net.minecraft.block.Block"), int.class, int.class},
                x + dx, y + dy, z + dz, block, 0, 2);
        }
        Object block(int bx, int by, int bz) throws Exception {
            return call(world, "getBlock", "func_147439_a", new Class<?>[]{int.class, int.class, int.class}, bx, by, bz);
        }
        void cleanup() throws Exception {
            Object air = get(c("net.minecraft.init.Blocks"), "air", "field_150350_a");
            for (int dx = 0; dx <= 4; dx++) for (int dy = -5; dy <= 0; dy++) place(dx, dy, 0, air);
        }
        @Override public Object invoke(Object unused, Method method, Object[] args) throws Throwable {
            String n = method.getName();
            if (n.equals("getXCoord")) return x;
            if (n.equals("getYCoord")) return (short) y;
            if (n.equals("getZCoord")) return z;
            if (n.equals("getTimer")) return timer;
            if (n.equals("disableWorking")) { allowed = false; return null; }
            if (n.equals("enableWorking")) { allowed = true; return null; }
            if (n.equals("isUniversalEnergyStored")) return energy >= ((Number) args[0]).longValue();
            if (n.equals("getBlockOffset")) return block(x + (Integer) args[0], y + (Integer) args[1], z + (Integer) args[2]);
            if (n.equals("getBlock")) return block((Integer) args[0], (Integer) args[1], (Integer) args[2]);
            if (n.equals("getMetaIDOffset")) return call(world, "getBlockMetadata", "func_72805_g",
                new Class<?>[]{int.class, int.class, int.class}, x + (Integer) args[0], y + (Integer) args[1], z + (Integer) args[2]);
            if (n.equals("addStackToSlot") && args[1] == null) return false;
            return super.invoke(unused, method, args);
        }
    }

    static int minerOresLeft(MinerBase b, Object ore) throws Exception {
        int left = 0;
        for (int dx = 1; dx <= 4; dx++) if (b.block(b.x + dx, b.y - 1, b.z) == ore) left++;
        return left;
    }

    static Map<String, Object> minerPausedCase(int runTicksBeforePause, boolean checkZeroEuGate,
                                               int expectedConvertedProgress, int expectedFirstExtract) throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        cfg.getField("enabled").setBoolean(null, true);
        cfg.getField("gregTech").setBoolean(null, true);
        cfg.getField("mining").setBoolean(null, true);
        cfg.getField("multiplier").setInt(null, 1);

        MinerBase b = new MinerBase();
        try {
            b.energy = 10000000L;
            Object m = cloneMachine(prototype("gregtech.common.tileentities.machines.basic.MTEMiner", 1), b);
            Object ore = get(c("net.minecraft.init.Blocks"), "iron_ore", "field_150366_p");
            Object pipeBlock = get(c("gregtech.common.misc.DrillingLogicDelegate"), "MINING_PIPE_TIP_BLOCK");
            int nativeSpeed = ((Number) get(m, "mSpeed")).intValue();
            check(nativeSpeed == 160, "Unexpected LV MTEMiner mSpeed=" + nativeSpeed);
            Object[] inventory = (Object[]) get(m, "mInventory");
            int inputSlot = (Integer) m.getClass().getMethod("getInputSlot").invoke(m);
            int outputSlot = (Integer) m.getClass().getMethod("getOutputSlot").invoke(m);
            Object pipes = copyStack(get(c("gregtech.common.misc.DrillingLogicDelegate"), "MINING_PIPE_STACK"));
            count.setInt(pipes, 4);
            inventory[inputSlot] = pipes;
            b.place(0, -1, 0, pipeBlock);
            for (int dx = 1; dx <= 4; dx++) b.place(dx, -1, 0, ore);

            m.getClass().getMethod("onFirstTick", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity")).invoke(m, b.proxy);
            Method onPostTick = m.getClass().getMethod("onPostTick", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity"), long.class);

            long t = 200;
            for (int i = 0; i < runTicksBeforePause; i++) {
                b.timer = ++t;
                onPostTick.invoke(m, b.proxy, b.timer);
            }
            check(minerOresLeft(b, ore) == 4, "Miner extracted before pause");
            // Pause on a tick that is not a multiple of 32 (160/5) so pipe does not retract
            b.allowed = false;
            b.timer = ++t;
            if (b.timer % 32 == 0) b.timer = ++t;
            onPostTick.invoke(m, b.proxy, b.timer);
            int pausedMax = ((Number) get(m, "mMaxProgresstime")).intValue();
            int pausedProg = ((Number) get(m, "mProgresstime")).intValue();
            check(pausedMax == 0, "Paused miner did not clear mMaxProgresstime: " + pausedMax);
            check(pausedProg == runTicksBeforePause, "Paused miner progress=" + pausedProg + " expected=" + runTicksBeforePause);

            // Switch multiplier to 5x while paused
            cfg.getField("multiplier").setInt(null, 5);
            b.allowed = true;

            int convertedProg = -1;
            if (checkZeroEuGate) {
                b.energy = 0L;
                long spentBefore = b.spent;
                b.timer = ++t;
                onPostTick.invoke(m, b.proxy, b.timer);
                check(b.spent == spentBefore, "Paused miner spent EU with 0 stored energy (negative EU gate)");
                check(minerOresLeft(b, ore) == 4, "Paused miner extracted while unpowered");
                check(((Number) get(m, "mMaxProgresstime")).intValue() == 0, "Unpowered miner set mMaxProgresstime > 0");
                convertedProg = ((Number) get(m, "mProgresstime")).intValue();
                check(convertedProg == expectedConvertedProgress,
                    "Paused miner converted progress=" + convertedProg + " expected=" + expectedConvertedProgress);
                b.energy = 10000000L;
            }

            List<Integer> extracted = new ArrayList<Integer>();
            int outputTotal = 0, previous = 4, resumedTicks = 0;
            while (resumedTicks < 300) {
                resumedTicks++;
                b.timer = ++t;
                onPostTick.invoke(m, b.proxy, b.timer);
                for (int slot = outputSlot; slot < outputSlot + 2; slot++) {
                    if (inventory[slot] != null) {
                        outputTotal += count.getInt(inventory[slot]);
                        inventory[slot] = null;
                    }
                }
                int left = minerOresLeft(b, ore);
                if (left < previous) {
                    check(left == previous - 1, "Miner extracted multiple ores in one tick");
                    extracted.add(resumedTicks);
                    previous = left;
                }
                if (left == 0) break;
            }
            check(extracted.size() == 4, "Miner did not finish all 4 ores: " + extracted);
            check(extracted.get(0) == expectedFirstExtract,
                "Miner first extraction after paused switch=" + extracted.get(0) + " expected=" + expectedFirstExtract + " all=" + extracted);
            for (int i = 1; i < extracted.size(); i++) {
                check(extracted.get(i) - extracted.get(i - 1) == 32, "Miner post-resume period wrong: " + extracted);
            }
            check(outputTotal == 4, "Miner outputs duplicated/lost: " + outputTotal);

            Map<String, Object> r = new LinkedHashMap<String, Object>();
            r.put("paused_at_progress", runTicksBeforePause);
            r.put("zero_eu_gate_checked", checkZeroEuGate);
            if (checkZeroEuGate) r.put("converted_progress", convertedProg);
            r.put("extraction_ticks_after_resume", extracted);
            r.put("outputs", outputTotal);
            return r;
        } finally {
            b.cleanup();
        }
    }

    static List<Object> minerPausedClockSwitch() throws Exception {
        List<Object> rows = new ArrayList<Object>();
        rows.add(minerPausedCase(100, true, 20, 12));
        rows.add(minerPausedCase(31, false, 6, 26));
        return rows;
    }

    static Map<String, Object> purificationHighSpeedCap() throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        cfg.getField("enabled").setBoolean(null, true);
        cfg.getField("gregTech").setBoolean(null, true);
        cfg.getField("multiplier").setInt(null, 100);

        Class<?> runtime = c("cn.elytra.gtnh.cutcorners.runtime.RuntimeProgress");
        Method purSpeed = runtime.getMethod("purificationSpeed", Object.class);

        // 1. Controller + PhAdjustment linked clock cap and controller==null && controllerSet==true fallback
        Base plantBase = new Base();
        Object plant = cloneMachine(prototype("gregtech.common.tileentities.machines.multi.purification.MTEPurificationPlant", -1), plantBase);
        stage(plant, 2400, true);
        set(plant, "mMachine", true);
        ((Collection) get(plant, "mEnergyHatches")).add(cloneMachine(prototype("hatch.energy", 1), new Base()));

        Base phBase = new Base();
        Class<?> phType = c("gregtech.common.tileentities.machines.multi.purification.MTEPurificationUnitPhAdjustment");
        Object ph = cloneMachine(prototype(phType.getName(), -1), phBase);
        stage(ph, 2400, true);

        int plantCap = (Integer) purSpeed.invoke(null, plant);
        check(plantCap == 20, "Purification plant speed not capped at 20: " + plantCap);

        // Standalone unit (controller == null, controllerSet == false) -> capped at 20
        set(ph, "controller", null);
        set(ph, "controllerSet", false);
        int standaloneCap = (Integer) purSpeed.invoke(null, ph);
        check(standaloneCap == 20, "Standalone purification unit speed=" + standaloneCap + " expected 20");

        // Chunk-load pending link (controller == null, controllerSet == true) -> returns 1
        set(ph, "controller", null);
        set(ph, "controllerSet", true);
        int pendingLinkSpeed = (Integer) purSpeed.invoke(null, ph);
        check(pendingLinkSpeed == 1, "Unlinked purification unit with controllerSet=true returned " + pendingLinkSpeed + " expected 1");

        // Linked to controller -> capped at 20
        set(ph, "controller", plant);
        set(ph, "controllerSet", true);
        int linkedCap = (Integer) purSpeed.invoke(null, ph);
        check(linkedCap == 20, "Linked purification unit speed=" + linkedCap + " expected 20");

        Object link = c("gregtech.common.tileentities.machines.multi.purification.LinkedPurificationUnit")
            .getConstructor(c("gregtech.common.tileentities.machines.multi.purification.MTEPurificationUnitBase"))
            .newInstance(ph);
        link.getClass().getMethod("setActive", boolean.class).invoke(link, true);
        ((List) get(plant, "linkedUnits")).add(link);

        set(plant, "mProgresstime", 10);
        set(ph, "mProgresstime", 10);
        declared(c("gregtech.common.tileentities.machines.multi.purification.MTEPurificationPlant"),
            "runMachine", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity"), long.class)
            .invoke(plant, plantBase.proxy, 20L);
        int plantProg = ((Number) get(plant, "mProgresstime")).intValue();
        int phProg = ((Number) get(ph, "mProgresstime")).intValue();
        check(plantProg == 30 && phProg == 30, "Plant high-speed tick advanced to " + plantProg + "/" + phProg + " expected 30");

        // 2. PhAdjustment single real tick at 100x executes at most 20 virtual ticks (1 mod-20 dosing step)
        Object alkBus = cloneMachine(prototype("gregtech.api.metatileentity.implementations.MTEHatchInputBus", 1), new Base());
        Object acidHatch = cloneMachine(prototype("gregtech.api.metatileentity.implementations.MTEHatchInput", 1), new Base());
        set(ph, "alkalineInputBus", alkBus);
        set(ph, "acidInputHatch", acidHatch);
        Object acidMat = get(phType, "ACIDIC_MATERIAL");
        Field mFluidField = fld(c("gregtech.api.metatileentity.implementations.MTEBasicTank"), "mFluid");
        mFluidField.set(acidHatch, acidMat.getClass().getMethod("getFluid", long.class).invoke(acidMat, 100L));
        set(ph, "mMaxProgresstime", 2400);
        set(ph, "mEfficiency", 0);
        set(ph, "mEfficiencyIncrease", 1);
        set(ph, "currentpHValue", 7.0f);
        declared(phType, "runMachine", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity"), long.class)
            .invoke(ph, phBase.proxy, 1L);
        int phEff = ((Number) get(ph, "mEfficiency")).intValue();
        float phVal = ((Number) get(ph, "currentpHValue")).floatValue();
        int phMax = ((Number) get(ph, "mMaxProgresstime")).intValue();
        check(phEff == 20, "PhAdjustment ran " + phEff + " virtual ticks at 100x, expected 20");
        check(Math.abs(phVal - 6.9f) < 0.005f, "PhAdjustment pH after single dosing=" + phVal + " expected 6.9");
        check(phMax == 2400, "PhAdjustment unexpectedly stopped: mMaxProgresstime=" + phMax);

        // 3. PlasmaHeater single real tick at 100x with 100 mB plasma executes at most ONE mod-20 phase (+1000 K, 10 mB used, no overheat)
        Class<?> heaterType = c("gregtech.common.tileentities.machines.multi.purification.MTEPurificationUnitPlasmaHeater");
        Base heaterBase = new Base();
        Object heater = cloneMachine(prototype(heaterType.getName(), -1), heaterBase);
        stage(heater, 2400, true);
        Object plasmaHatch = cloneMachine(prototype("gregtech.api.metatileentity.implementations.MTEHatchInput", 1), new Base());
        Object coolantHatch = cloneMachine(prototype("gregtech.api.metatileentity.implementations.MTEHatchInput", 1), new Base());
        set(heater, "plasmaInputHatch", plasmaHatch);
        set(heater, "coolantInputHatch", coolantHatch);
        Object plasmaMat = get(heaterType, "plasmaMaterial");
        mFluidField.set(plasmaHatch, plasmaMat.getClass().getMethod("getPlasma", long.class).invoke(plasmaMat, 100L));
        mFluidField.set(coolantHatch, null);
        set(heater, "currentTemperature", 11000L);
        set(heater, "ruinedCycle", false);
        declared(heaterType, "runMachine", c("gregtech.api.interfaces.tileentity.IGregTechTileEntity"), long.class)
            .invoke(heater, heaterBase.proxy, 1L);
        Object plasmaLeft = mFluidField.get(plasmaHatch);
        int remainingPlasma = plasmaLeft == null ? 0 : ((Number) get(plasmaLeft, "amount")).intValue();
        long tempAfter = ((Number) get(heater, "currentTemperature")).longValue();
        boolean ruined = (Boolean) get(heater, "ruinedCycle");
        check(remainingPlasma == 90, "PlasmaHeater consumed " + (100 - remainingPlasma) + " mB in one real tick at 100x, expected 10 mB");
        check(tempAfter == 12000L, "PlasmaHeater temperature=" + tempAfter + " expected 12000");
        check(!ruined, "PlasmaHeater overheated in one real tick at 100x");

        Map<String, Object> r = new LinkedHashMap<String, Object>();
        r.put("configured_multiplier", 100);
        r.put("plant_speed_cap", plantCap);
        r.put("standalone_unit_speed_cap", standaloneCap);
        r.put("pending_link_speed", pendingLinkSpeed);
        r.put("linked_unit_speed_cap", linkedCap);
        r.put("plant_progress_after_tick", plantProg);
        r.put("ph_virtual_ticks", phEff);
        r.put("ph_after_dosing", phVal);
        r.put("heater_plasma_used_mB", 100 - remainingPlasma);
        r.put("heater_temp_after", tempAfter);
        r.put("heater_ruined", ruined);
        return r;
    }

    static Map<String, Object> alchemyFurnaceConfigFlag() throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        Class<?> afClass = c("thaumcraft.common.tiles.TileAlchemyFurnace");
        Class<?> tcm = c("thaumcraft.common.lib.crafting.ThaumcraftCraftingManager");
        Class<?> stackClass = c("net.minecraft.item.ItemStack");
        Method getTags = tcm.getMethod("getObjectTags", stackClass);
        Method getBonus = tcm.getMethod("getBonusTags", stackClass, c("thaumcraft.api.aspects.AspectList"));

        Object chosen = null;
        for (String id : new String[]{"minecraft:coal", "minecraft:cobblestone", "minecraft:stone", "minecraft:iron_ingot", "minecraft:log", "minecraft:planks"}) {
            Object item = call(registry, "getObject", "func_82594_a", new Class<?>[]{String.class}, id);
            if (item == null) continue;
            Object s = stackClass.getConstructor(c("net.minecraft.item.Item"), int.class, int.class).newInstance(item, 1, 0);
            Object tags = getBonus.invoke(null, s, getTags.invoke(null, s));
            if (tags == null) continue;
            int vis = ((Number) tags.getClass().getMethod("visSize").invoke(tags)).intValue();
            if (vis > 0 && vis <= 50) { chosen = s; break; }
        }
        check(chosen != null, "No Thaumcraft aspected item found for TileAlchemyFurnace");

        Object tile = afClass.newInstance();
        set(tile, "bellows", 0);
        set(tile, "vis", 0);
        ((Object[]) get(tile, "furnaceItemStacks"))[0] = chosen;
        Method canSmelt = declared(afClass, "canSmelt");

        // 1x baseline
        cfg.getField("enabled").setBoolean(null, true);
        cfg.getField("multiplier").setInt(null, 1);
        cfg.getField("furnaces").setBoolean(null, true);
        cfg.getField("otherMachines").setBoolean(null, true);
        check((Boolean) canSmelt.invoke(tile), "TileAlchemyFurnace.canSmelt() false at 1x");
        int baseTime = ((Number) get(tile, "smeltTime")).intValue();
        check(baseTime >= 10, "Unexpected TileAlchemyFurnace base smeltTime=" + baseTime);

        // 5x with furnaces=false, otherMachines=true -> MUST accelerate
        cfg.getField("multiplier").setInt(null, 5);
        cfg.getField("furnaces").setBoolean(null, false);
        cfg.getField("otherMachines").setBoolean(null, true);
        check((Boolean) canSmelt.invoke(tile), "TileAlchemyFurnace.canSmelt() false with furnaces=false");
        int timeFurnacesOff = ((Number) get(tile, "smeltTime")).intValue();
        int expected5x = (baseTime + 4) / 5;
        check(timeFurnacesOff == expected5x,
            "TileAlchemyFurnace did not accelerate when furnaces=false, otherMachines=true: got=" + timeFurnacesOff + " expected=" + expected5x);

        // 5x with furnaces=true, otherMachines=false -> MUST NOT accelerate
        cfg.getField("furnaces").setBoolean(null, true);
        cfg.getField("otherMachines").setBoolean(null, false);
        check((Boolean) canSmelt.invoke(tile), "TileAlchemyFurnace.canSmelt() false with otherMachines=false");
        int timeOtherOff = ((Number) get(tile, "smeltTime")).intValue();
        check(timeOtherOff == baseTime,
            "TileAlchemyFurnace still accelerated when otherMachines=false: got=" + timeOtherOff + " expected=" + baseTime);

        // 5x with enabled=false -> MUST NOT accelerate
        cfg.getField("enabled").setBoolean(null, false);
        cfg.getField("otherMachines").setBoolean(null, true);
        check((Boolean) canSmelt.invoke(tile), "TileAlchemyFurnace.canSmelt() false with enabled=false");
        int timeDisabled = ((Number) get(tile, "smeltTime")).intValue();
        check(timeDisabled == baseTime,
            "TileAlchemyFurnace still accelerated when enabled=false: got=" + timeDisabled + " expected=" + baseTime);

        Map<String, Object> r = new LinkedHashMap<String, Object>();
        r.put("item", items(new Object[]{chosen}));
        r.put("base_smelt_time", baseTime);
        r.put("5x_furnaces_off_other_on", timeFurnacesOff);
        r.put("5x_furnaces_on_other_off", timeOtherOff);
        r.put("5x_disabled", timeDisabled);
        return r;
    }

    static int expectedSteamOvenCost(int baseSteam, int speed) {
        if (speed <= 1) return baseSteam;
        long step = 16L * speed;
        long cookPolls = (255L + step - 1L) / step;
        long totalIntervals = cookPolls + 1L;
        return (int) Math.max(1L, ((long) baseSteam * totalIntervals + 16L) / 17L);
    }

    static void clearCube(Object w, int cx, int cy, int cz, int radius) throws Exception {
        Class<?> blockClass = c("net.minecraft.block.Block");
        Object air = get(c("net.minecraft.init.Blocks"), "air", "field_150350_a");
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    call(w, "setBlock", "func_147465_d",
                        new Class<?>[]{int.class, int.class, int.class, blockClass, int.class, int.class},
                        cx + dx, cy + dy, cz + dz, air, 0, 2);
                }
            }
        }
    }

    static Object findSteamOvenMaster(List<Object> ovens, Method isMasterM, Method isValidM) throws Exception {
        for (Object te : ovens) {
            if ((Boolean) isMasterM.invoke(te) && (isValidM == null || (Boolean) isValidM.invoke(te))) {
                return te;
            }
        }
        return null;
    }

    static Map<String, Object> steamOvenQuantized() throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        Class<?> ovenClass = c("mods.railcraft.common.blocks.machine.alpha.TileSteamOven");
        Class<?> pm = c("cn.elytra.gtnh.cutcorners.runtime.ProgressMath");
        Method pmCost = pm.getMethod("steamOvenSteamCost", int.class, int.class);
        Method drainSteam = declared(ovenClass, "drainSteam");
        Method getFluidStack = c("net.minecraftforge.fluids.FluidRegistry").getMethod("getFluidStack", String.class, int.class);
        Class<?> fluidStackClass = c("net.minecraftforge.fluids.FluidStack");

        List<Object> drainCases = new ArrayList<Object>();
        int[][] configs = new int[][]{
            {1, 1, 1}, {2, 1, 1}, {5, 1, 1}, {16, 1, 1}, {100, 1, 1}, {1000, 1, 1},
            {100, 0, 1}, {100, 1, 0}
        };
        for (int[] row : configs) {
            int speed = row[0];
            boolean rcOn = row[1] == 1, enOn = row[2] == 1;
            cfg.getField("multiplier").setInt(null, speed);
            cfg.getField("railcraft").setBoolean(null, rcOn);
            cfg.getField("enabled").setBoolean(null, enOn);
            Object oven = ovenClass.newInstance();
            Object tank = get(oven, "tank");
            Object steam = getFluidStack.invoke(null, "steam", 8000);
            tank.getClass().getMethod("fill", fluidStackClass, boolean.class).invoke(tank, steam, true);
            boolean ok = (Boolean) drainSteam.invoke(oven);
            int rem = ((Number) tank.getClass().getMethod("getFluidAmount").invoke(tank)).intValue();
            int drained = 8000 - rem;
            int eff = (rcOn && enOn) ? speed : 1;
            int expected = expectedSteamOvenCost(8000, eff);
            int pmExpected = (Integer) pmCost.invoke(null, 8000, eff);
            check(ok, "SteamOven drainSteam failed at speed=" + speed);
            check(drained == expected && drained == pmExpected,
                "SteamOven drained=" + drained + " expected=" + expected + " pm=" + pmExpected + " (speed=" + speed + ", rc=" + rcOn + ", en=" + enOn + ")");
            Map<String, Object> cRow = new LinkedHashMap<String, Object>();
            cRow.put("speed", speed);
            cRow.put("railcraft", rcOn);
            cRow.put("enabled", enOn);
            cRow.put("drained_mB", drained);
            drainCases.add(cRow);
        }

        // Startup buffer check: 7999 mB at 100x must still fail without draining
        cfg.getField("multiplier").setInt(null, 100);
        cfg.getField("railcraft").setBoolean(null, true);
        cfg.getField("enabled").setBoolean(null, true);
        Object underOven = ovenClass.newInstance();
        Object underTank = get(underOven, "tank");
        underTank.getClass().getMethod("fill", fluidStackClass, boolean.class).invoke(underTank, getFluidStack.invoke(null, "steam", 7999), true);
        boolean underOk = (Boolean) drainSteam.invoke(underOven);
        int underRem = ((Number) underTank.getClass().getMethod("getFluidAmount").invoke(underTank)).intValue();
        check(!underOk && underRem == 7999, "SteamOven bypassed 8000 mB startup gate: ok=" + underOk + " rem=" + underRem);

        // Real placed 2x2x2 TileSteamOven multiblock tick cycles at 1x, 5x, 100x
        Method placeSteamOven = null;
        for (Method m : ovenClass.getDeclaredMethods()) {
            if (m.getName().equals("placeSteamOven")) { m.setAccessible(true); placeSteamOven = m; break; }
        }
        check(placeSteamOven != null, "TileSteamOven.placeSteamOven method not found");
        Method isMasterM = ovenClass.getMethod("isMaster");
        Method isValidM = null;
        try { isValidM = ovenClass.getMethod("isStructureValid"); } catch (NoSuchMethodException ignored) {}

        Object w = world();
        Class<?> stackClass = c("net.minecraft.item.ItemStack");
        Object sampleInput = findSmeltInput("vanilla");
        List<Object> tickCases = new ArrayList<Object>();
        for (int speed : new int[]{1, 5, 100}) {
            cfg.getField("multiplier").setInt(null, speed);
            cfg.getField("railcraft").setBoolean(null, true);
            cfg.getField("enabled").setBoolean(null, true);
            int cx = 2508 + 16 * steamOvenCoord++, cy = 248, cz = 2508;
            for (int dx = -3; dx <= 3; dx += 3) for (int dz = -3; dz <= 3; dz += 3) loadChunk(w, cx + dx, cz + dz);
            clearCube(w, cx, cy, cz, 3);
            try {
                Class<?>[] ptypes = placeSteamOven.getParameterTypes();
                Object[] pargs = new Object[ptypes.length];
                pargs[0] = w; pargs[1] = cx; pargs[2] = cy; pargs[3] = cz;
                for (int i = 4; i < ptypes.length; i++) {
                    if (ptypes[i] == boolean.class) pargs[i] = false;
                    else if (ptypes[i] == int.class) pargs[i] = 0;
                    else pargs[i] = null;
                }
                placeSteamOven.invoke(null, pargs);

                List<Object> ovens = new ArrayList<Object>();
                for (int dx = -3; dx <= 3; dx++) {
                    for (int dy = -3; dy <= 3; dy++) {
                        for (int dz = -3; dz <= 3; dz++) {
                            Object te = call(w, "getTileEntity", "func_147438_o", new Class<?>[]{int.class, int.class, int.class}, cx + dx, cy + dy, cz + dz);
                            if (ovenClass.isInstance(te)) ovens.add(te);
                        }
                    }
                }
                check(ovens.size() >= 8, "placeSteamOven placed " + ovens.size() + " TileSteamOven blocks, expected >= 8");

                Object master = findSteamOvenMaster(ovens, isMasterM, isValidM);
                for (int formTick = 0; master == null && formTick < 100; formTick++) {
                    for (Object te : ovens) call(te, "updateEntity", "func_145845_h", new Class<?>[]{});
                    master = findSteamOvenMaster(ovens, isMasterM, isValidM);
                }
                check(master != null, "Placed TileSteamOven multiblock did not form a valid master");

                int invSize = ((Number) call(master, "getSizeInventory", "func_70302_i_", new Class<?>[]{})).intValue();
                for (int slot = 0; slot < invSize; slot++) {
                    call(master, "setInventorySlotContents", "func_70299_a", new Class<?>[]{int.class, stackClass}, slot, null);
                }
                Object tank = get(master, "tank");
                int existing = ((Number) tank.getClass().getMethod("getFluidAmount").invoke(tank)).intValue();
                if (existing > 0) tank.getClass().getMethod("drain", int.class, boolean.class).invoke(tank, existing, true);
                tank.getClass().getMethod("fill", fluidStackClass, boolean.class).invoke(tank, getFluidStack.invoke(null, "steam", 8000), true);

                Object in = copyStack(sampleInput);
                count.setInt(in, 1);
                call(master, "setInventorySlotContents", "func_70299_a", new Class<?>[]{int.class, stackClass}, 0, in);
                check(call(master, "getStackInSlot", "func_70301_a", new Class<?>[]{int.class}, 0) != null, "SteamOven slot 0 did not store input");
                set(master, "clock", 1);
                set(master, "cookTime", 0);

                int startTick = -1, finishTick = -1, drainedOnStart = -1;
                Object produced = null;
                for (int t = 1; t <= 350; t++) {
                    call(master, "updateEntity", "func_145845_h", new Class<?>[]{});
                    int cookNow = ((Number) get(master, "cookTime")).intValue();
                    if (startTick < 0 && cookNow > 0) {
                        startTick = t;
                        drainedOnStart = 8000 - ((Number) tank.getClass().getMethod("getFluidAmount").invoke(tank)).intValue();
                        check(cookNow == 1, "SteamOven startup cookTime=" + cookNow + " expected 1");
                    }
                    for (int slot = 1; slot < invSize; slot++) {
                        Object s = call(master, "getStackInSlot", "func_70301_a", new Class<?>[]{int.class}, slot);
                        if (s != null) { produced = s; break; }
                    }
                    if (produced != null) { finishTick = t; break; }
                }
                int expectedCookPolls = (int) ((255L + 16L * speed - 1L) / (16L * speed));
                int expectedCookTicks = 16 * expectedCookPolls;
                int expectedDrain = expectedSteamOvenCost(8000, speed);
                check(startTick > 0 && finishTick > startTick, "SteamOven did not complete real tick cycle at speed=" + speed + " start=" + startTick + " finish=" + finishTick);
                check(finishTick - startTick == expectedCookTicks,
                    "SteamOven real cook ticks=" + (finishTick - startTick) + " expected=" + expectedCookTicks + " speed=" + speed);
                check(drainedOnStart == expectedDrain,
                    "SteamOven real drained steam=" + drainedOnStart + " expected=" + expectedDrain + " speed=" + speed);
                check(((Number) get(master, "cookTime")).intValue() == 0, "SteamOven cookTime did not reset after smelt");
                check(call(master, "getStackInSlot", "func_70301_a", new Class<?>[]{int.class}, 0) == null, "SteamOven input item was not consumed");
                for (int slot = 0; slot < invSize; slot++) {
                    call(master, "setInventorySlotContents", "func_70299_a", new Class<?>[]{int.class, stackClass}, slot, null);
                }

                Map<String, Object> tRow = new LinkedHashMap<String, Object>();
                tRow.put("speed", speed);
                tRow.put("start_tick", startTick);
                tRow.put("finish_tick", finishTick);
                tRow.put("cook_ticks_after_start", finishTick - startTick);
                tRow.put("drained_mB", drainedOnStart);
                tRow.put("output", items(new Object[]{produced}));
                tickCases.add(tRow);
            } finally {
                clearCube(w, cx, cy, cz, 3);
            }
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("drain_cases", drainCases);
        out.put("startup_gate_7999_rejected", true);
        out.put("real_tick_cases", tickCases);
        return out;
    }

    static void expectCommandException(Object cmd, Method process, Object sender, String[] args, Class<?> cmdEx, String label) throws Exception {
        try {
            process.invoke(cmd, sender, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            check(cmdEx.isInstance(cause), label + " threw " + cause + " instead of CommandException");
            return;
        }
        throw new IllegalStateException(label + " did not throw CommandException");
    }

    static Map<String, Object> commandAndConfigSanity() throws Exception {
        Map<String, Object> out = new LinkedHashMap<String, Object>();

        // 1. M1: CutCornersCommand error handling
        Object cmd = c("cn.elytra.gtnh.cutcorners.CutCorners").getMethod("getCutCornersCommand").invoke(null);
        Class<?> cmdIface = c("net.minecraft.command.ICommand");
        Class<?> senderIface = c("net.minecraft.command.ICommandSender");
        Class<?> cmdEx = c("net.minecraft.command.CommandException");
        Method process = meth(cmdIface, "processCommand", "func_71515_b", senderIface, String[].class);
        process.setAccessible(true);
        final List<String> chat = new ArrayList<String>();
        final Object overworld = world();
        final Object coords = c("net.minecraft.util.ChunkCoordinates").getConstructor(int.class, int.class, int.class).newInstance(0, 250, 0);
        final Object senderChat = c("net.minecraft.util.ChatComponentText").getConstructor(String.class).newInstance("RegressionSender");
        Object nonPlayer = Proxy.newProxyInstance(senderIface.getClassLoader(), new Class<?>[]{senderIface}, new InvocationHandler() {
            public Object invoke(Object proxy, Method m, Object[] args) throws Throwable {
                String n = m.getName();
                if (n.equals("addChatMessage") || n.equals("func_145747_a")) {
                    chat.add(String.valueOf(args[0]));
                    return null;
                }
                if (n.equals("getCommandSenderName") || n.equals("func_70005_c_")) return "RegressionSender";
                if (n.equals("getFormattedCommandSenderName") || n.equals("func_145748_c_")) return senderChat;
                if (n.equals("canCommandSenderUseCommand") || n.equals("func_70003_b")) return true;
                if (n.equals("getEntityWorld") || n.equals("func_130014_f_")) return overworld;
                if (n.equals("getPlayerCoordinates") || n.equals("func_82114_b")) return coords;
                Class<?> rt = m.getReturnType();
                if (rt == boolean.class) return false;
                if (rt == int.class) return 0;
                return null;
            }
        });
        expectCommandException(cmd, process, nonPlayer, new String[]{"getMachineInfo"}, cmdEx, "non-player 0-arg");
        expectCommandException(cmd, process, nonPlayer, new String[]{"getMachineInfo", "0"}, cmdEx, "1-arg");
        expectCommandException(cmd, process, nonPlayer, new String[]{"getMachineInfo", "0", "64"}, cmdEx, "2-arg");
        expectCommandException(cmd, process, nonPlayer, new String[]{"getMachineInfo", "0", "64", "0"}, cmdEx, "non-player 3-arg no dim");
        expectCommandException(cmd, process, nonPlayer, new String[]{"getMachineInfo", "0", "64", "0", "99999"}, cmdEx, "invalid dim 99999");

        // FakePlayer looking straight up at sky (null raytrace)
        Class<?> wsClass = c("net.minecraft.world.WorldServer");
        Class<?> gpClass = c("com.mojang.authlib.GameProfile");
        Object profile = gpClass.getConstructor(UUID.class, String.class)
            .newInstance(UUID.fromString("00000000-0000-0000-0000-000000000002"), "RegressionPlayer");
        Object fakePlayer = c("net.minecraftforge.common.util.FakePlayerFactory")
            .getMethod("get", wsClass, gpClass).invoke(null, overworld, profile);
        fld(fakePlayer.getClass(), "posX", "field_70165_t").setDouble(fakePlayer, 0.5);
        fld(fakePlayer.getClass(), "posY", "field_70163_u").setDouble(fakePlayer, 252.0);
        fld(fakePlayer.getClass(), "posZ", "field_70161_v").setDouble(fakePlayer, 0.5);
        fld(fakePlayer.getClass(), "prevPosX", "field_70169_q").setDouble(fakePlayer, 0.5);
        fld(fakePlayer.getClass(), "prevPosY", "field_70167_r").setDouble(fakePlayer, 252.0);
        fld(fakePlayer.getClass(), "prevPosZ", "field_70166_s").setDouble(fakePlayer, 0.5);
        fld(fakePlayer.getClass(), "rotationPitch", "field_70125_A").setFloat(fakePlayer, -90.0f);
        fld(fakePlayer.getClass(), "prevRotationPitch", "field_70127_C").setFloat(fakePlayer, -90.0f);
        fld(fakePlayer.getClass(), "rotationYaw", "field_70177_z").setFloat(fakePlayer, 0.0f);
        fld(fakePlayer.getClass(), "prevRotationYaw", "field_70126_B").setFloat(fakePlayer, 0.0f);
        expectCommandException(cmd, process, fakePlayer, new String[]{"getMachineInfo"}, cmdEx, "player sky raytrace");

        // Valid coordinates succeed cleanly
        chat.clear();
        process.invoke(cmd, nonPlayer, new String[]{"getMachineInfo", "0", "250", "0", "0"});
        check(!chat.isEmpty(), "Valid /cutcorners getMachineInfo produced no output");
        out.put("command_errors_handled", true);
        out.put("command_valid_lines", chat.size());

        // 2. H3: RuntimeConfig @Config + GTNHLib ConfigurationManager + live proxy save/sync
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        Class<?> configAnn = c("com.gtnewhorizon.gtnhlib.config.Config");
        @SuppressWarnings("unchecked")
        Object ann = cfg.getAnnotation((Class) configAnn);
        check(ann != null, "RuntimeConfig missing @Config");
        String modid = (String) configAnn.getMethod("modid").invoke(ann);
        String filename = (String) configAnn.getMethod("filename").invoke(ann);
        check("CutCorners".equals(modid), "RuntimeConfig @Config modid=" + modid + " expected CutCorners");
        check("CutCornersRuntime".equals(filename), "RuntimeConfig @Config filename=" + filename + " expected CutCornersRuntime");

        Class<?> cm = c("com.gtnewhorizon.gtnhlib.config.ConfigurationManager");
        check((Boolean) cm.getMethod("isModRegistered", String.class).invoke(null, "CutCorners"),
            "CutCorners not registered in GTNHLib ConfigurationManager");
        Object forgeCfg = cm.getMethod("getConfig", Class.class).invoke(null, cfg);
        check(forgeCfg != null, "ConfigurationManager.getConfig(RuntimeConfig) returned null");
        File cfgFile = (File) forgeCfg.getClass().getMethod("getConfigFile").invoke(forgeCfg);
        check(cfgFile != null && cfgFile.getName().equals("CutCornersRuntime.cfg"), "Unexpected config file: " + cfgFile);

        Class<?> icElem = c("cpw.mods.fml.client.config.IConfigElement");
        Method elemReqMc = icElem.getMethod("requiresMcRestart");
        Method elemReqWorld = icElem.getMethod("requiresWorldRestart");
        Method elemGetName = icElem.getMethod("getName");
        Method elemSet = icElem.getMethod("set", Object.class);
        List<?> elements = (List<?>) cm.getMethod("getConfigElements", Class.class).invoke(null, cfg);
        check(elements != null && !elements.isEmpty(), "ConfigurationManager.getConfigElements(RuntimeConfig) empty");
        Object multElem = null;
        for (Object elem : elements) {
            boolean reqMc = (Boolean) elemReqMc.invoke(elem);
            boolean reqWorld = (Boolean) elemReqWorld.invoke(elem);
            String name = String.valueOf(elemGetName.invoke(elem));
            check(!reqMc && !reqWorld, "Config element " + name + " unexpectedly requires restart (mc=" + reqMc + ", world=" + reqWorld + ")");
            if ("multiplier".equals(name)) multElem = elem;
        }
        check(multElem != null, "multiplier element missing from getConfigElements(RuntimeConfig)");

        Path cfgPath = cfgFile.toPath();
        byte[] origBytes = Files.readAllBytes(cfgPath);
        try {
            elemSet.invoke(multElem, "7");
            int liveMult = cfg.getField("multiplier").getInt(null);
            String savedText = new String(Files.readAllBytes(cfgPath), "UTF-8");
            check(liveMult == 7, "IConfigElementProxy.set did not update RuntimeConfig.multiplier: " + liveMult);
            check(savedText.contains("I:multiplier=7"), "IConfigElementProxy.set did not persist I:multiplier=7 to disk");
        } finally {
            Files.write(cfgPath, origBytes);
            c("cn.elytra.gtnh.cutcorners.api.CutCornersAPI").getMethod("reloadConfig").invoke(null);
        }
        out.put("config_modid", modid);
        out.put("config_filename", filename);
        out.put("config_elements_count", elements.size());
        out.put("proxy_live_save_verified", true);

        // 3. H3 + M6: ASM bytecode check on GTNHModifyGuiConfig and ClientProxy (no GuiScreen classload on server!)
        Class<?> anchor = c("cn.elytra.gtnh.cutcorners.CutCorners");
        final boolean[] guiFlags = new boolean[4]; // [0]=usesGTNHLibElements, [1]=usesRawConfigElement, [2]=hasDoubleFalse, [3]=isSimpleGuiConfig
        try (InputStream in = anchor.getResourceAsStream("/com/github/wohaopa/GTNHModify/client/gui/GTNHModifyGuiConfig.class")) {
            check(in != null, "GTNHModifyGuiConfig.class resource not found");
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM5) {
                @Override public void visit(int v, int acc, String name, String sig, String superName, String[] ifaces) {
                    if ("com/gtnewhorizon/gtnhlib/config/SimpleGuiConfig".equals(superName)) guiFlags[3] = true;
                }
                @Override public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                    return new MethodVisitor(Opcodes.ASM5) {
                        int prevInsn = -1;
                        @Override public void visitInsn(int opcode) {
                            if (prevInsn == Opcodes.ICONST_0 && opcode == Opcodes.ICONST_0) guiFlags[2] = true;
                            prevInsn = opcode;
                        }
                        @Override public void visitIntInsn(int opcode, int operand) { prevInsn = -1; }
                        @Override public void visitVarInsn(int opcode, int var) { prevInsn = -1; }
                        @Override public void visitFieldInsn(int opcode, String owner, String fname, String fdesc) { prevInsn = -1; }
                        @Override public void visitJumpInsn(int opcode, Label label) { prevInsn = -1; }
                        @Override public void visitLdcInsn(Object cst) { prevInsn = -1; }
                        @Override public void visitTypeInsn(int opcode, String type) {
                            prevInsn = -1;
                            if ("net/minecraftforge/common/config/ConfigElement".equals(type)) guiFlags[1] = true;
                        }
                        @Override public void visitMethodInsn(int opcode, String owner, String mname, String mdesc, boolean itf) {
                            prevInsn = -1;
                            if ("com/gtnewhorizon/gtnhlib/config/ConfigurationManager".equals(owner) && mname.startsWith("getConfigElements")) {
                                guiFlags[0] = true;
                            }
                            if ("net/minecraftforge/common/config/ConfigElement".equals(owner)) guiFlags[1] = true;
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        check(guiFlags[0] || guiFlags[3], "GTNHModifyGuiConfig does not use ConfigurationManager.getConfigElements or SimpleGuiConfig");
        check(!guiFlags[1], "GTNHModifyGuiConfig still constructs raw Forge ConfigElement");
        check(guiFlags[2] || guiFlags[3], "GTNHModifyGuiConfig still passes restart-required=true to GuiConfig");
        out.put("gui_config_bytecode_clean", true);

        final boolean[] legacyCmdRef = new boolean[1];
        try (InputStream in = anchor.getResourceAsStream("/com/github/wohaopa/GTNHModify/ClientProxy.class")) {
            check(in != null, "ClientProxy.class resource not found");
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM5) {
                @Override public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                    return new MethodVisitor(Opcodes.ASM5) {
                        @Override public void visitTypeInsn(int opcode, String type) {
                            if (type.contains("GTNHModifyCommand")) legacyCmdRef[0] = true;
                        }
                        @Override public void visitMethodInsn(int opcode, String owner, String mname, String mdesc, boolean itf) {
                            if (owner.contains("GTNHModifyCommand")) legacyCmdRef[0] = true;
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        check(!legacyCmdRef[0], "ClientProxy still references legacy GTNHModifyCommand (M6)");
        out.put("client_proxy_legacy_command_removed", true);

        // 4. L3: RuntimeConfig fields volatile + CutCornersAPI.isDev() null-safe
        for (String fieldName : new String[]{"enabled", "multiplier", "gregTech", "furnaces", "railcraft", "mining", "pumping", "otherMachines", "recipeMapBlacklist"}) {
            Field f = cfg.getField(fieldName);
            check(Modifier.isVolatile(f.getModifiers()), "RuntimeConfig." + fieldName + " is not volatile (L3)");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> blackboard = (Map<String, Object>) get(c("net.minecraft.launchwrapper.Launch"), "blackboard");
        boolean hadKey = blackboard.containsKey("fml.deobfuscatedEnvironment");
        Object priorVal = blackboard.remove("fml.deobfuscatedEnvironment");
        try {
            boolean devWhenMissing = (Boolean) c("cn.elytra.gtnh.cutcorners.api.CutCornersAPI").getMethod("isDev").invoke(null);
            check(!devWhenMissing, "CutCornersAPI.isDev() returned true when blackboard key missing");
        } finally {
            if (hadKey) blackboard.put("fml.deobfuscatedEnvironment", priorVal);
        }
        out.put("runtime_config_volatile_and_isDev_safe", true);
        return out;
    }

    static final class ClientBase extends Base {
        final boolean clientSide;
        ClientBase(boolean clientSide) throws Exception { super(); this.clientSide = clientSide; active = false; allowed = true; }
        @Override public Object invoke(Object unused, Method method, Object[] args) throws Throwable {
            String n = method.getName();
            if (n.equals("isServerSide")) return false;
            if (n.equals("isClientSide")) return clientSide;
            return super.invoke(unused, method, args);
        }
    }

    static Object makeRemoteWorld() throws Exception {
        Object real = world();
        Object remote = allocate(real.getClass());
        for (String[] pair : new String[][]{
            {"worldInfo", "field_72986_A"},
            {"provider", "field_73011_w"},
            {"rand", "field_73012_v"},
            {"theProfiler", "field_72984_F"},
            {"chunkProvider", "field_73020_y"}
        }) {
            try {
                Field f = fld(real.getClass(), pair);
                f.set(remote, f.get(real));
            } catch (NoSuchFieldException ignored) {}
        }
        try {
            fld(remote.getClass(), "worldAccesses", "field_73021_x").set(remote, new ArrayList<Object>());
        } catch (NoSuchFieldException ignored) {}
        fld(remote.getClass(), "isRemote", "field_72995_K").setBoolean(remote, true);
        return remote;
    }

    static List<Object> clientLogicalSideSafety() throws Exception {
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        cfg.getField("enabled").setBoolean(null, true);
        cfg.getField("multiplier").setInt(null, 5);
        cfg.getField("gregTech").setBoolean(null, true);
        cfg.getField("furnaces").setBoolean(null, true);
        cfg.getField("railcraft").setBoolean(null, true);
        cfg.getField("mining").setBoolean(null, true);
        cfg.getField("pumping").setBoolean(null, true);
        cfg.getField("otherMachines").setBoolean(null, true);

        List<Object> checked = new ArrayList<Object>();
        Class<?> igte = c("gregtech.api.interfaces.tileentity.IGregTechTileEntity");

        // GT machines with ClientBase (isServerSide=false, isClientSide=true, active=false)
        Object[][] gtCases = new Object[][]{
            {"macerator", 1, false, 200},
            {"alloyblastsmelter", -1, true, 200},
            {"gregtech.common.tileentities.machines.basic.MTEMiner", 1, false, 160},
            {"gregtech.common.tileentities.machines.basic.MTEPump", 1, false, 80},
            {"gregtech.common.tileentities.machines.multi.MTEBrickedBlastFurnace", -1, false, 200},
            {"gregtech.common.tileentities.machines.multi.MTECokeOven", -1, false, 200},
            {"gregtech.common.tileentities.machines.multi.MTEFusionComputer1", -1, true, 200}
        };
        for (Object[] spec : gtCases) {
            String key = (String) spec[0];
            int tier = (Integer) spec[1];
            boolean multi = (Boolean) spec[2];
            int maxP = (Integer) spec[3];
            // MTEBrickedBlastFurnace.onPostTick reads @SideOnly(CLIENT)-stripped activitySoundLoop inside
            // if (isClientSide()) even when inactive; pass isServerSide=false, isClientSide=false on dedicated
            // server to exercise its server-side progress guard without hitting stripped client sound fields.
            ClientBase cb = new ClientBase(!key.contains("MTEBrickedBlastFurnace"));
            Object m = cloneMachine(prototype(key, tier), cb);
            if (key.contains("MTECokeOven") || key.contains("MTEBrickedBlastFurnace") || key.contains("MTEMiner") || key.contains("MTEPump")) {
                set(m, "mMaxProgresstime", maxP);
                set(m, "mProgresstime", 10);
                if (key.contains("MTEPump")) set(m, "mPumpTimer", 80);
                if (key.contains("MTECokeOven") || key.contains("MTEBrickedBlastFurnace")) set(m, "mMachine", true);
            } else {
                stage(m, maxP, multi);
                set(m, "mProgresstime", 10);
                if (multi) set(m, "mMachine", true);
            }
            c("gregtech.api.interfaces.metatileentity.IMetaTileEntity").getMethod("onPostTick", igte, long.class).invoke(m, cb.proxy, 201L);
            int progAfter = ((Number) get(m, "mProgresstime")).intValue();
            int maxAfter = ((Number) get(m, "mMaxProgresstime")).intValue();
            check(progAfter == 10 && maxAfter == maxP && cb.spent == 0,
                "Client-side GT tick mutated state on " + m.getClass().getName() + " prog=" + progAfter + " max=" + maxAfter + " spent=" + cb.spent);
            if (key.contains("MTEPump")) {
                check(((Number) get(m, "mPumpTimer")).intValue() == 80, "Client-side MTEPump mutated mPumpTimer");
            }
            checked.add(m.getClass().getName());
        }

        // Non-GT TileEntities with remoteWorld (isRemote = true)
        Object remoteWorld = makeRemoteWorld();
        String[][] teSpecs = new String[][]{
            {"net.minecraft.tileentity.TileEntityFurnace", "furnaceCookTime", "field_145961_j"},
            {"ganymedes01.etfuturum.tileentities.TileEntitySmoker", "furnaceCookTime", "furnaceCookTime"},
            {"ganymedes01.etfuturum.tileentities.TileEntityBlastFurnace", "furnaceCookTime", "furnaceCookTime"},
            {"thaumcraft.common.tiles.TileAlchemyFurnace", "furnaceCookTime", "furnaceCookTime"},
            {"thaumcraft.common.tiles.TileCentrifuge", "process", "process"},
            {"mods.railcraft.common.blocks.machine.alpha.TileRockCrusher", "processTime", "processTime"},
            {"mods.railcraft.common.blocks.machine.alpha.TileRollingMachine", "progress", "progress"},
            {"mods.railcraft.common.blocks.machine.alpha.TileSteamOven", "cookTime", "cookTime"}
        };
        for (String[] spec : teSpecs) {
            Object te = c(spec[0]).newInstance();
            fld(te.getClass(), "worldObj", "field_145850_b").set(te, remoteWorld);
            fld(te.getClass(), "xCoord", "field_145851_c").setInt(te, 0);
            fld(te.getClass(), "yCoord", "field_145848_d").setInt(te, 250);
            fld(te.getClass(), "zCoord", "field_145849_e").setInt(te, 0);
            Field progField = fld(te.getClass(), spec[1], spec[2]);
            progField.setInt(te, 10);
            if (spec[0].contains("Furnace") || spec[0].contains("Smoker")) {
                fld(te.getClass(), "furnaceBurnTime", "field_145956_a").setInt(te, 100);
            }
            if (spec[0].endsWith("TileAlchemyFurnace")) set(te, "smeltTime", 100);
            if (spec[0].endsWith("TileSteamOven")) set(te, "clock", 15);
            call(te, "updateEntity", "func_145845_h", new Class<?>[]{});
            int after = progField.getInt(te);
            check(after == 10, "Client-side TE tick mutated progress on " + spec[0] + ": " + after);
            if (spec[0].endsWith("TileAlchemyFurnace")) {
                check(((Number) get(te, "smeltTime")).intValue() == 100, "Client-side TileAlchemyFurnace mutated smeltTime");
            }
            checked.add(spec[0]);
        }
        return checked;
    }

    public static void run(String output) throws Exception {
        Map<String, Object> report = new LinkedHashMap<String, Object>();
        Class<?> cfg = c("cn.elytra.gtnh.cutcorners.config.RuntimeConfig");
        Map<Field, Object> saved = new LinkedHashMap<Field, Object>();
        for (String name : new String[]{"enabled", "multiplier", "gregTech", "furnaces", "railcraft", "mining", "pumping", "otherMachines", "recipeMapBlacklist"}) {
            Field f = cfg.getField(name);
            saved.put(f, f.get(null));
        }
        try {
            snapshot();
            report.put("furnaces_H1_H2", furnaces());
            report.put("researchStation_H4", researchStationGuards());
            report.put("becPauseStep_M2", becPauseStepSubtick());
            report.put("minerPausedSwitch_M3", minerPausedClockSwitch());
            report.put("purificationCap_M4", purificationHighSpeedCap());
            report.put("alchemyFurnaceFlag_M5", alchemyFurnaceConfigFlag());
            report.put("steamOvenQuantized_L1", steamOvenQuantized());
            report.put("commandAndConfig_M1_H3_M6_L3", commandAndConfigSanity());
            report.put("clientLogicalSideSafety", clientLogicalSideSafety());
            report.put("status", "passed");
        } catch (Throwable e) {
            e.printStackTrace();
            report.put("status", "failed");
            report.put("error", e.toString());
        } finally {
            for (Map.Entry<Field, Object> entry : saved.entrySet()) {
                entry.getKey().set(null, entry.getValue());
            }
        }
        Object gson = c("com.google.gson.Gson").newInstance();
        Files.write(Paths.get(output), ((String) gson.getClass().getMethod("toJson", Object.class).invoke(gson, report)).getBytes("UTF-8"));
    }
}
