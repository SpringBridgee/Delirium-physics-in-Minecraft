package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid="activeragdoll")
public final class CombatEvents {
   private CombatEvents() {}
   @SubscribeEvent
   public static void projectile(EntityJoinLevelEvent event) {
      if(event.getLevel().isClientSide() || event.getEntity().tickCount!=0) return;
      if((event.getEntity() instanceof AbstractArrow || event.getEntity() instanceof FireworkRocketEntity)
         && event.getEntity() instanceof Projectile projectile && projectile.getOwner() instanceof Mob mob
         && HostTypes.eligible(mob)) {
         Net.toTracking(mob,new Net.Shot(mob.getId()));
      }
   }
}
