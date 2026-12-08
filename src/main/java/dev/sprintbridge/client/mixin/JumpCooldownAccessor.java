package dev.sprintbridge.client.mixin;

import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface JumpCooldownAccessor {
    @Accessor("jumpingCooldown")
    int sprintbridge$getJumpCooldown();
}
