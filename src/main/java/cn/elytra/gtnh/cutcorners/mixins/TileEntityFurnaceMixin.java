package cn.elytra.gtnh.cutcorners.mixins;

import cn.elytra.gtnh.cutcorners.runtime.ProgressMath;
import cn.elytra.gtnh.cutcorners.runtime.RuntimeProgress;
import net.minecraft.tileentity.TileEntityFurnace;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(TileEntityFurnace.class)
public abstract class TileEntityFurnaceMixin {
    @Shadow public int furnaceCookTime;

    @ModifyConstant(
        method = "updateEntity",
        constant = @Constant(intValue = 1),
        require = 1,
        allow = 1,
        slice = @Slice(
            from = @At(
                value = "FIELD",
                target = "Lnet/minecraft/tileentity/TileEntityFurnace;furnaceCookTime:I",
                opcode = Opcodes.GETFIELD,
                ordinal = 0),
            to = @At(
                value = "FIELD",
                target = "Lnet/minecraft/tileentity/TileEntityFurnace;furnaceCookTime:I",
                opcode = Opcodes.PUTFIELD,
                ordinal = 0)))
    private int cc$cookIncrement(int original) {
        return ProgressMath.increment(furnaceCookTime, 200, RuntimeProgress.furnaceSpeed());
    }
}
