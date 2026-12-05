package dev.sprintbridge.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sprintbridge.client.SprintBridge;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyBinding.class)
abstract class UseKeyMixin {

    @ModifyReturnValue(method = "isPressed", at = @At("RETURN"))
    private boolean sprintbridge$heldState(boolean physical) {
        return SprintBridge.keyState((KeyBinding) (Object) this, physical);
    }
}
