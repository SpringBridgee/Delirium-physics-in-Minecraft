package dev.ragdoll.forge.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({AbstractArrow.class})
public interface ArrowAccessor {
   @Accessor("inGround")
   boolean activeragdoll$isInGround();
}
