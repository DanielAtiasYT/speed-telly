package dev.sprintbridge.client.mixin;

import dev.sprintbridge.client.SprintBridge;
import dev.sprintbridge.client.CreditScreen;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
abstract class ClientTickMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void sprintbridge$advanceLook(CallbackInfo ci) {
        CreditScreen.tick((MinecraftClient) (Object) this);
        SprintBridge.tickLook();
    }

    @Inject(method = "handleInputEvents", at = @At("HEAD"))
    private void sprintbridge$queueUse(CallbackInfo ci) {
        SprintBridge.queueUse((MinecraftClient) (Object) this);
    }

    @Inject(method = "handleInputEvents", at = @At("RETURN"))
    private void sprintbridge$observeUse(CallbackInfo ci) {
        SprintBridge.finishUse((MinecraftClient) (Object) this);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void sprintbridge$prepareInputs(CallbackInfo ci) {
        SprintBridge.nextInputs((MinecraftClient) (Object) this);
    }
}
