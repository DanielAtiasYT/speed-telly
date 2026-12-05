package dev.sprintbridge.client.mixin;

import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.SimpleOption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(GameOptions.class)
abstract class FrameLimitMixin {
    // The file already accepts every integer in [10, 260]. Vanilla's slider
    // otherwise rounds a saved value such as 144 down to 140 during validation.
    @ModifyArgs(method = "<init>", slice = @Slice(
            from = @At(value = "CONSTANT", args = "stringValue=options.framerateLimit"),
            to = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;maxFps:Lnet/minecraft/client/option/SimpleOption;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/option/SimpleOption;<init>(Ljava/lang/String;Lnet/minecraft/client/option/SimpleOption$TooltipFactory;Lnet/minecraft/client/option/SimpleOption$ValueTextGetter;Lnet/minecraft/client/option/SimpleOption$Callbacks;Lcom/mojang/serialization/Codec;Ljava/lang/Object;Ljava/util/function/Consumer;)V"))
    private void sprintbridge$exactFrameCap(Args args) {
        args.set(3, new SimpleOption.ValidatingIntSliderCallbacks(10, 260));
    }
}
