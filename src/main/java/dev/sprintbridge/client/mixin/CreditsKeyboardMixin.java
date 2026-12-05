package dev.sprintbridge.client.mixin;

import dev.sprintbridge.client.CreditScreen;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
abstract class CreditsKeyboardMixin {
    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void sprintbridge$showCredits(long window, int action, KeyInput key, CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS || key.key() != GLFW.GLFW_KEY_UP) return;
        var client = MinecraftClient.getInstance();
        if (window != client.getWindow().getHandle() || client.world == null || client.player == null || client.currentScreen != null) return;
        CreditScreen.open(client);
        ci.cancel();
    }
}
