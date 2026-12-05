package dev.sprintbridge.client.mixin;

import dev.sprintbridge.client.SpeedTellyScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.ControlsOptionsScreen;
import net.minecraft.client.gui.screen.option.GameOptionsScreen;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameOptionsScreen.class)
abstract class ControlsMenuMixin extends Screen {
    protected ControlsMenuMixin(Text title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void addSpeedTellyButton(CallbackInfo ci) {
        Screen parent = this;
        if (!(parent instanceof ControlsOptionsScreen || parent instanceof KeybindsScreen)) return;
        Text name = Text.literal("Speed Telly settings");
        addDrawableChild(ButtonWidget.builder(Text.literal("·"), button -> client.setScreen(new SpeedTellyScreen(parent)))
                .dimensions(4, 4, 14, 14).tooltip(Tooltip.of(name)).narrationSupplier(label -> name.copy()).build());
    }
}
