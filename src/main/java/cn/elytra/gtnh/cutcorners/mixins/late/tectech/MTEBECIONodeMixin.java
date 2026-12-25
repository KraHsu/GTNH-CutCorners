package cn.elytra.gtnh.cutcorners.mixins.late.tectech;
import cn.elytra.gtnh.cutcorners.runtime.RuntimeProgress;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.lang.reflect.Field;
@Mixin(targets = "tectech.thing.metaTileEntity.multi.bec.MTEBECIONode", remap = false)
public abstract class MTEBECIONodeMixin extends MTEMultiBlockBase {
    protected MTEBECIONodeMixin(String name) { super(name); }
    @Shadow protected abstract void incrementProgressTime();
    @Unique private boolean cc$substep;
    @Unique private static volatile Field cc$stateField;
    @Unique private static volatile boolean cc$stateFieldResolved;

    @Unique
    private boolean cc$isCraftingState() {
        Field field = cc$stateField;
        if (field == null && !cc$stateFieldResolved) {
            try {
                for (Class<?> c = getClass(); c != null; c = c.getSuperclass()) {
                    try {
                        field = c.getDeclaredField("state");
                        field.setAccessible(true);
                        cc$stateField = field;
                        break;
                    } catch (NoSuchFieldException ignored) {}
                }
            } finally {
                cc$stateFieldResolved = true;
            }
        }
        if (field == null) return false;
        try {
            Object val = field.get(this);
            return (val instanceof Enum) && "Crafting".equals(((Enum<?>) val).name());
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    @Inject(method = "incrementProgressTime", at = @At("HEAD"), cancellable = true, require = 1)
    private void cc$nativeSubsteps(CallbackInfo ci) {
        int speed = RuntimeProgress.increment(this, 0, Integer.MAX_VALUE);
        if (cc$substep || speed <= 1 || mProgresstime < 0 || mMaxProgresstime <= 0) return;
        cc$substep = true;
        try {
            // Each step rechecks power, nanite tier, pause gates and actual condensate.
            for (int i = 0; i < speed && mMaxProgresstime > 0 && mProgresstime >= 0 && mProgresstime < mMaxProgresstime; i++) {
                incrementProgressTime();
                if (mProgresstime < 0 || !cc$isCraftingState()) break;
            }
        } finally { cc$substep = false; }
        ci.cancel();
    }
}
