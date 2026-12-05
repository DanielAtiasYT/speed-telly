package dev.sprintbridge.client.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MinecraftClient.class)
public interface ClientUseAccessor {
    @Invoker("doItemUse")
    void sprintbridge$use();
}
