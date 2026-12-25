package cn.elytra.gtnh.cutcorners.mixins.late.et_futurum_requiem;

import cn.elytra.gtnh.cutcorners.runtime.ProgressMath;
import cn.elytra.gtnh.cutcorners.runtime.RuntimeProgress;
import ganymedes01.etfuturum.tileentities.TileEntityBlastFurnace;
import ganymedes01.etfuturum.tileentities.TileEntitySmoker;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = { TileEntitySmoker.class, TileEntityBlastFurnace.class }, remap = false)
public class BlastFurnaceAndSmoker_Mixin {
    @Shadow(remap = false)
    public int furnaceCookTime;

    @ModifyConstant(
        method = { "updateEntity", "func_145845_h" },
        constant = @Constant(intValue = 1),
        require = 1,
        allow = 1,
        remap = false,
        slice = @Slice(
            from = @At(value = "FIELD", target = "furnaceCookTime:I", opcode = Opcodes.GETFIELD, ordinal = 0, remap = false),
            to = @At(value = "FIELD", target = "furnaceCookTime:I", opcode = Opcodes.PUTFIELD, ordinal = 0, remap = false)))
    private int cc$cookIncrement(int original) {
        return ProgressMath.increment(furnaceCookTime, 100, RuntimeProgress.furnaceSpeed());
    }
}
