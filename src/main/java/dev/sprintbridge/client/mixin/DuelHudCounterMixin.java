package dev.sprintbridge.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sprintbridge.client.RightClickCounters;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.duelhud.duelhud.input.InputTracker", remap = false)
abstract class DuelHudCounterMixin {
    @ModifyReturnValue(method = "getRightCps()I", at = @At("RETURN"), require = 0)
    private static int sprintbridge$includeGeneratedPresses(int sampled) {
        return sampled + RightClickCounters.recentPolledPresses();
    }
}
