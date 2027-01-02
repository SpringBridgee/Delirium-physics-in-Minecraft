package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GravityGunGameTests {
    @GameTest(template = "empty5x5", batch = "gravity_gun", timeoutTicks = 60)
    public static void shinCanBeLiftedAndSweptSidewaysOnRelease(GameTestHelper helper) {
        var level = helper.getLevel();
        var feet = helper.absoluteVec(new Vec3(2.5, 1, 1.5));
        var corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse != null && corpse.initDummy(feet.x, feet.y, feet.z, 0), "native body unavailable");
        var body = corpse.physicsBody();
        body.die();
        corpse.initFromBody(body, true);
        level.addFreshEntity(corpse);
        Player player = armedPlayer(helper, feet.add(0, 0, 2.5));
        try {
            int shin = Skeleton.L_SHIN;
            var pose = body.renderState();
            var local = new net.minecraft.nbt.CompoundTag();
            local.putInt("Part", shin);
            for (int axis = 0; axis < 3; axis++) local.putDouble("Local" + axis,
                    (Skeleton.LMIN[shin][axis] + Skeleton.LMAX[shin][axis]) * .5);
            Vec3 foot = CorpseLead.point(pose, body.size().part(shin), local);
            aim(player, foot);
            var hit = GravityGun.pick(player);
            helper.assertTrue(hit != null && hit.target() == corpse && hit.hit().part() == shin,
                    "the ray must attach to the selected lower leg");
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.GRAB), "the shin did not attach");
            aim(player, player.getEyePosition().add(0, .35, -3));
            for (int i = 0; i < 8; i++) {
                helper.assertTrue(GravityGun.update(corpse, body), "the held corpse detached during lifting");
                body.tick(false);
            }
            Vec3 raised = CorpseLead.point(body.renderState(), body.size().part(shin), local);
            helper.assertTrue(raised.y > foot.y + .65, "the selected shin did not lift within eight ticks");
            for (int i = 0; i < 30; i++) {
                helper.assertTrue(GravityGun.update(corpse, body), "leg detached while hanging");
                body.tick(false);
            }
            Vec3 suspended = CorpseLead.point(body.renderState(), body.size().part(shin), local);
            helper.assertTrue(suspended.y > body.hipsMc()[1] + .25 && suspended.y > body.headMc()[1] + .55,
                    "the gun carried the body upright instead of hanging it from the shin");
            helper.assertTrue(suspended.distanceTo(player.getEyePosition().add(player.getLookAngle().scale(2.7))) < .4,
                    "the selected shin drifted away from the beam");
            aim(player, player.getEyePosition().add(2.5, .35, -3));
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.DROP), "releasing the grip failed");
            helper.assertTrue(!GravityGun.isHeld(corpse) && body.motionMc()[0] > 4,
                    "releasing during a sideways swing did not preserve its direction");
        } finally {
            GravityGun.releaseBy(player);
            corpse.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", batch = "gravity_gun", timeoutTicks = 50)
    public static void livingBodyHangsFromSelectedLeg(GameTestHelper helper) {
        // Keep the player's eyes below the test area's barrier ceiling.
        var mob = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 1));
        mob.setBaby(false);
        mob.setNoAi(true);
        mob.setYRot(0);
        mob.setYHeadRot(0);
        mob.setYBodyRot(0);
        var body = BodyManager.ensure(mob, helper.getLevel()).body;
        var player = armedPlayer(helper, mob.position().add(0, 0, 2.5));
        try {
            var pose = body.renderState();
            int shin = Skeleton.L_SHIN;
            var local = new net.minecraft.nbt.CompoundTag();
            local.putInt("Part", shin);
            for (int axis = 0; axis < 3; axis++) local.putDouble("Local" + axis,
                    (Skeleton.LMIN[shin][axis] + Skeleton.LMAX[shin][axis]) * .5);
            aim(player, CorpseLead.point(pose, body.size().part(shin), local));
            var hit = GravityGun.pick(player);
            helper.assertTrue(hit != null && hit.target() == mob && hit.hit().part() == shin, "missed live shin, hit " + (hit == null ? "nothing" : hit.target() + " part " + hit.hit().part()));
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.GRAB), "failed to hold a live leg");
            aim(player, player.getEyePosition().add(0, .35, -3));
            for (int tick = 0; tick < 45; tick++) {
                helper.assertTrue(GravityGun.update(mob, body), "lost the held mob");
                body.tick(false);
            }
            Vec3 point = CorpseLead.point(body.renderState(), body.size().part(shin), localPoint(hit.hit()));
            helper.assertTrue(point.y > body.hipsMc()[1] + .2 && point.y > body.headMc()[1] + .5,
                    "live mob stayed upright when lifted by a leg");
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.DROP) && !GravityGun.isHeld(mob),
                    "could not drop the live mob");
            double before = point.y;
            for (int tick = 0; tick < 15; tick++) body.tick(false);
            Vec3 after = CorpseLead.point(body.renderState(), body.size().part(shin), localPoint(hit.hit()));
            helper.assertTrue(after.y < before - .45, "grip remained after release");
            helper.succeed();
        } finally {
            GravityGun.releaseBy(player);
            mob.discard();
        }
    }

    @GameTest(template = "empty5x5", batch = "gravity_gun", timeoutTicks = 45)
    public static void reachesDistantZombieAndFollowsFastAimChanges(GameTestHelper helper) {
        var level = helper.getLevel();
        // Keep the target's chunk loaded and test the long ray above generated terrain.
        var mob = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 260, 3));
        mob.setBaby(false);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        var player = armedPlayer(helper, mob.position().add(0, 0, -21));
        level.getChunkAt(player.blockPosition());
        level.getChunkAt(BlockPos.containing(player.position().lerp(mob.position(), .5)));
        double[] state = BodyManager.bloodPose(mob);
        int torso = Skeleton.BODY * 7;
        aim(player, new Vec3(state[torso], state[torso + 1], state[torso + 2]));
        BlockPos obstruction = helper.absolutePos(new BlockPos(2, 261, -10));
        try {
            var pick = GravityGun.pick(player);
            helper.assertTrue(pick != null && pick.target() == mob, "the 21-block pickup ray missed its test zombie");
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.GRAB), "could not grab a zombie 21 blocks away");
            var body = BodyManager.ensure(mob, level).body;
            level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
            for (int tick = 0; tick < 6; tick++) {
                helper.assertTrue(GravityGun.update(mob, body), "brief line obstruction detached the distant zombie");
                body.tick(false);
            }
            level.setBlockAndUpdate(obstruction, Blocks.AIR.defaultBlockState());
            for (int tick = 0; tick < 16; tick++) {
                helper.assertTrue(GravityGun.update(mob, body), "the distant zombie detached during the pull");
                body.tick(false);
            }
            Vec3 near = HostEnvironment.vector(body.hipsMc());
            var contact = localPoint(pick.hit());
            double scale = body.size().part(pick.hit().part());
            Vec3 nearGrip = CorpseLead.point(body.renderState(), scale, contact);
            helper.assertTrue(near.distanceTo(player.getEyePosition()) < 4,
                    "the distant zombie was not pulled close within 22 ticks");
            aim(player, player.getEyePosition().add(3, 1.1, 0));
            for (int tick = 0; tick < 8; tick++) {
                helper.assertTrue(GravityGun.update(mob, body), "aim change detached the zombie");
                body.tick(false);
            }
            Vec3 moved = HostEnvironment.vector(body.hipsMc());
            Vec3 delta = CorpseLead.point(body.renderState(), scale, contact).subtract(nearGrip);
            helper.assertTrue(delta.x > 1.6 && delta.y > .4, "grip lagged behind the beam after eight ticks " + delta);
            helper.assertTrue(moved.x - near.x > 1.6 && moved.y - near.y > .4,
                    "the zombie did not follow the new direction and height within eight ticks " + moved.subtract(near));
        } finally {
            level.setBlockAndUpdate(obstruction, Blocks.AIR.defaultBlockState());
            GravityGun.releaseBy(player);
            mob.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", batch = "gravity_gun", timeoutTicks = 50)
    public static void strongGravityPushSeversAnImpactLimbWhenEnabled(GameTestHelper helper) {
        if (!BodyManager.detachedContactsSupported() || !BodyManager.nm().staticImpactsSupported) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var feet = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
        var corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse != null && corpse.initDummy(feet.x, feet.y, feet.z, 0), "native body unavailable");
        var body = corpse.physicsBody();
        body.die();
        corpse.initFromBody(body, true);
        level.addFreshEntity(corpse);
        var player = armedPlayer(helper, feet.add(-2.4, 0, 0));
        aim(player, feet.add(0, 1.25, 0));
        var impact = DismembermentOptions.setting(DismembermentOptions.Trigger.IMPACT);
        var blade = DismembermentOptions.setting(DismembermentOptions.Trigger.BLADE);
        var oldImpact = impact.get();
        var oldBlade = blade.get();
        try {
            impact.set(DismembermentOptions.Override.ON);
            blade.set(DismembermentOptions.Override.OFF);
            helper.assertTrue(!DismembermentOptions.enabled(DismembermentOptions.Trigger.BLADE),
                    "enabling impact cuts enabled blade cuts");
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.GRAB), "could not grip the corpse");
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.PUSH), "could not launch the corpse");
            double[] wall = {feet.x + 1.55, feet.y - 1, feet.z - 2, feet.x + 2.55, feet.y + 4, feet.z + 2};
            body.setTerrain(java.util.List.of(wall));
            for (int tick = 0; tick < 10 && body.severedMask() == 0; tick++) {
                body.tick(false);
                BodyManager.corpseTerrainImpact(corpse, body);
            }
            helper.assertTrue(Integer.bitCount(body.severedMask()) == 2, "the extreme wall impact did not sever one limb");
            helper.succeed();
        } finally {
            impact.set(oldImpact);
            blade.set(oldBlade);
            GravityGun.releaseBy(player);
            corpse.discard();
        }
    }

    @GameTest(template = "empty5x5", batch = "gravity_gun", timeoutTicks = 55)
    public static void wallBlocksPickupAndStrongPushCanKill(GameTestHelper helper) {
        var level = helper.getLevel();
        var mob = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        mob.setBaby(false);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setHealth(1);
        var player = armedPlayer(helper, mob.position().add(-2.4, 0, 0));
        aim(player, mob.position().add(0, 1.25, 0));
        for (int y = 2; y <= 4; y++) helper.setBlock(new BlockPos(1, y, 2), Blocks.STONE);
        helper.assertTrue(GravityGun.pick(player) == null, "the beam picked a body through a wall");
        for (int y = 2; y <= 4; y++) helper.setBlock(new BlockPos(1, y, 2), Blocks.AIR);
        for (int y = 1; y <= 5; y++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(4, y, z), Blocks.STONE);
        }
        helper.assertTrue(GravityGun.use(player, GravityGun.Action.GRAB), "an idle live humanoid should be grabbable");
        var body = BodyManager.ensure(mob, level).body;
        try {
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.PUSH), "strong push failed");
            helper.assertTrue(!GravityGun.isHeld(mob) && body.motionMc()[0] > 45, "strong push failed to launch the body");
        } finally {
            GravityGun.releaseBy(player);
        }
        if (!BodyManager.nm().staticImpactsSupported) {
            helper.succeed();
            return;
        }
        helper.succeedWhen(() -> {
            var source = mob.getLastDamageSource();
            helper.assertTrue(mob.isDeadOrDying() && source != null && source.getMsgId().equals("activeragdoll.wall_impact"),
                    "the thrown mob should die on the wall");
        });
    }

    @GameTest(template = "empty5x5", batch = "gravity_gun", timeoutTicks = 30)
    public static void unloadingAHeldMobClearsItsOwnerGrip(GameTestHelper helper) {
        var mob = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        mob.setBaby(false);
        mob.setNoAi(true);
        var player = armedPlayer(helper, mob.position().add(-2.4, 0, 0));
        aim(player, mob.position().add(0, 1.25, 0));
        try {
            helper.assertTrue(GravityGun.use(player, GravityGun.Action.GRAB), "the owner did not grab the mob");
            var other = armedPlayer(helper, player.position());
            aim(other, mob.position().add(0, 1.25, 0));
            helper.assertTrue(!GravityGun.use(other, GravityGun.Action.GRAB), "a second player stole the grip");
            mob.discard();
            helper.assertTrue(!GravityGun.isHeld(mob) && !GravityGun.use(player, GravityGun.Action.PUSH),
                    "the unloaded native body left a stale grip");
        } finally {
            GravityGun.releaseBy(player);
            mob.discard();
        }
        helper.succeed();
    }

    private static net.minecraft.nbt.CompoundTag localPoint(Wounds.Entry hit) {
        var local = new net.minecraft.nbt.CompoundTag();
        local.putInt("Part", hit.part());
        for (int axis = 0; axis < 3; axis++) local.putDouble("Local" + axis, hit.local()[axis]);
        return local;
    }

    private static Player armedPlayer(GameTestHelper helper, Vec3 position) {
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setPos(position);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RagdollForge.GRAVITY_GUN.get()));
        return player;
    }

    private static void aim(Player player, Vec3 target) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
    }
}
