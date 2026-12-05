package dev.sprintbridge.client.mixin;

import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mouse.class)
public interface MouseButtonAccessor {
    @Invoker("onMouseButton")
    void sprintbridge$mouseButton(long window, MouseInput input, int action);
}
