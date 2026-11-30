package dev.ragdoll.forge.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin({Entity.class})
public interface EntityStepAccessor {
   @Invoker("collide")
   Vec3 activeragdoll$resolveStep(Vec3 var1);
}
