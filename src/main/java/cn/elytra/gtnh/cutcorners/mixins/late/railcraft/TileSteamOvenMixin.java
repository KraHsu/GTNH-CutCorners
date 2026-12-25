package cn.elytra.gtnh.cutcorners.mixins.late.railcraft;
import cn.elytra.gtnh.cutcorners.runtime.RuntimeProgress;
import cn.elytra.gtnh.cutcorners.runtime.ProgressMath;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
@Mixin(targets = "mods.railcraft.common.blocks.machine.alpha.TileSteamOven", remap = false)
public class TileSteamOvenMixin {
    @Shadow public int cookTime;

    // The oven prepays an entire cycle's operating steam. Keep its original
    // 8000 mB startup buffer check, and tie the charge to the quantized 16-tick intervals elapsed.
    @ModifyConstant(method = "drainSteam", constant = @Constant(intValue = 8000, ordinal = 2), require = 1, allow = 1)
    private int cc$cycleSteam(int original) {
        return ProgressMath.steamOvenSteamCost(original, RuntimeProgress.railcraftSpeed());
    }

    @ModifyConstant(
        method = { "updateEntity", "func_145845_h" },
        constant = @Constant(intValue = 16),
        require = 1,
        allow = 1,
        slice = @Slice(
            from = @At(
                value = "FIELD",
                target = "Lmods/railcraft/common/blocks/machine/alpha/TileSteamOven;cookTime:I",
                opcode = Opcodes.GETFIELD,
                ordinal = 2),
            to = @At(
                value = "FIELD",
                target = "Lmods/railcraft/common/blocks/machine/alpha/TileSteamOven;cookTime:I",
                opcode = Opcodes.PUTFIELD,
                ordinal = 1)))
    private int cc$cookIncrement(int original) {
        return ProgressMath.steamOvenIncrement(cookTime, RuntimeProgress.railcraftSpeed());
    }
}
