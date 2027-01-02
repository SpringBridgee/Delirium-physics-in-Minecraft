package dev.ragdoll.forge.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface TotemCheck {
    @Invoker("checkTotemDeathProtection")
    boolean activeragdoll$tryTotem(DamageSource source);
}
