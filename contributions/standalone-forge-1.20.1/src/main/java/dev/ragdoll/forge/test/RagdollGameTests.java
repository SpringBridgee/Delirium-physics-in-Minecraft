package dev.ragdoll.forge.test;

import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll")
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
   private RagdollGameTests() {
   }

   private static Zombie zombieOnFloor(GameTestHelper helper) {
      for (int x = 0; x < 5; x++) {
         for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
         }
      }

      Zombie zombie = (Zombie)helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
      zombie.setNoAi(true);
      zombie.setPersistenceRequired();
      return zombie;
   }

   private static void shoot(GameTestHelper helper, Zombie zombie) {
      Arrow arrow = new Arrow(helper.getLevel(), zombie.getX() - 3.0, zombie.getY() + 1.4, zombie.getZ());
      arrow.setDeltaMovement(new Vec3(2.5, 0.0, 0.0));
      zombie.hurt(helper.getLevel().damageSources().arrow(arrow, null), 3.0F);
   }

   @GameTest(
      template = "empty5x5"
   )
   public static void arrowHitGivesTheZombieAPhysicalBody(GameTestHelper helper) {
      Zombie zombie = zombieOnFloor(helper);
      helper.runAfterDelay(5L, () -> shoot(helper, zombie));
      helper.succeedWhen(() -> {
         helper.assertTrue(zombie.isAlive(), "the zombie died from one arrow");
         helper.assertTrue(BodyManager.hasBody(zombie), "the hit zombie has no physical body");
      });
   }

   @GameTest(
      template = "empty5x5",
      timeoutTicks = 100
   )
   public static void taczBulletsHitTheZombie(GameTestHelper helper) {
      if (!ModList.get().isLoaded("tacz")) {
         helper.succeed();
      } else {
         helper.assertTrue(Tacz.loaded(), "TACZ is loaded but its API was not found");
         Zombie zombie = zombieOnFloor(helper);
         float before = zombie.getHealth();
         helper.runAfterDelay(5L, () -> {
            try {
               Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
               EntityType<?> bulletType = (EntityType<?>)type.getField("TYPE").get(null);

               for (int i = 0; i < 3; i++) {
                  Entity bullet = (Entity)type.getConstructor(EntityType.class, Level.class).newInstance(bulletType, helper.getLevel());
                  bullet.setPos(zombie.getX() - 4.0, zombie.getY() + 1.3 + i * 0.1, zombie.getZ());
                  bullet.setDeltaMovement(new Vec3(15.0, 0.0, 0.0));
                  helper.assertTrue(Tacz.isBullet(bullet), "a TACZ bullet is not recognised");
                  zombie.invulnerableTime = 0;
                  zombie.hurt(helper.getLevel().damageSources().thrown(bullet, null), 2.0F);
               }
            } catch (ReflectiveOperationException var6) {
               throw new AssertionError("could not make a TACZ bullet: " + var6);
            }
         });
         helper.runAfterDelay(30L, () -> helper.succeedIf(() -> {
            helper.assertTrue(zombie.getHealth() < before, "the bullets did no damage");
            helper.assertTrue(!zombie.isAlive() || BodyManager.hasBody(zombie), "the shot zombie has no physical body");
         }));
      }
   }

   @GameTest(
      template = "empty5x5",
      timeoutTicks = 120
   )
   public static void killedZombieBecomesACorpse(GameTestHelper helper) {
      Zombie zombie = zombieOnFloor(helper);
      helper.runAfterDelay(5L, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000.0F));
      helper.succeedWhen(() -> {
         AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6.0);
         helper.assertTrue(!helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, r -> r.isCorpse()).isEmpty(), "no corpse after the zombie died");
         helper.assertTrue(zombie.isInvisible(), "the vanilla zombie is still drawn");
      });
   }
}
