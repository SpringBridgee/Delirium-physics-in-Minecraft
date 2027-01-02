package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class DecalPoseTest {
    private static final BodyBlood.Appearance NORMAL = new BodyBlood.Appearance(false, false, false, false, true, 1);
    private final PoseStack.Pose matrices = new PoseStack().last();

    private BodyBlood.Surface surface(LimbMesh.DecalPose pose, int part, CompoundTag mark, BodyBlood.Appearance appearance) {
        return BodyBlood.Surface.at(pose, Vec3.ZERO, matrices, 0, mark, part, appearance);
    }

    @Test
    void tenWoundsOnOneArmShareTwoTransformsAndOneSkin() {
        int[] samples = new int[Skeleton.PARTS];
        var pose = new LimbMesh.DecalPose((part, delta, position, rotation) -> {
            samples[part]++;
            assertEquals(.25f, delta);
            rotation.identity();
        }, .25f);
        LimbMesh.Skin skin = null;
        for (int i = 0; i < 10; i++) {
            int part = i % 2 == 0 ? Skeleton.R_UARM : Skeleton.R_LARM;
            var mark = new CompoundTag();
            mark.putBoolean("Armor", i >= 5);
            var surface = surface(pose, part, mark, NORMAL);
            assertNotNull(surface.skin());
            if (i == 0) skin = surface.skin();
            else assertSame(skin, surface.skin());
        }
        assertEquals(1, samples[Skeleton.R_UARM]);
        assertEquals(1, samples[Skeleton.R_LARM]);
        assertEquals(2, Arrays.stream(samples).sum());
    }

    @Test
    void independentDrawsResampleAtTheirOwnTimeAndSize() {
        PoseSource first = (part, delta, p, q) -> { p[0] = delta; q.identity(); };
        PoseSource second = PoseSource.sized((part, delta, p, q) -> { p[0] = 9 + delta; q.identity(); }, BipedSize.BABY);
        var mark = new CompoundTag();
        var a = surface(new LimbMesh.DecalPose(first, .25f), Skeleton.R_LARM, mark, NORMAL);
        var b = surface(new LimbMesh.DecalPose(second, .25f), Skeleton.R_LARM, mark, NORMAL);
        var next = surface(new LimbMesh.DecalPose(first, .75f), Skeleton.R_LARM, mark, NORMAL);
        assertEquals(.25, a.skin().apply(0, 10, 0)[0], 1e-8);
        assertEquals(9.25, b.skin().apply(0, 10, 0)[0], 1e-8);
        assertEquals(.75, next.skin().apply(0, 10, 0)[0], 1e-8);
        assertEquals(a.scale() * .5, b.scale(), 1e-8);
        assertNotSame(a.skin(), next.skin());
    }

    @Test
    void transparentSkinSkipsSamplingButArmorAndBoneUseTheirOwnControls() {
        int[] samples = new int[Skeleton.PARTS];
        var pose = new LimbMesh.DecalPose((part, delta, p, q) -> { samples[part]++; q.identity(); }, 0);
        var hidden = new BodyBlood.Appearance(false, false, false, false, true, 0);
        var mark = new CompoundTag();
        assertNull(surface(pose, Skeleton.L_UARM, mark, hidden));
        var bone = new BodyBlood.Appearance(true, false, false, true, false, 0);
        assertNull(surface(pose, Skeleton.HEAD, mark, bone));
        assertEquals(0, Arrays.stream(samples).sum());
        mark.putBoolean("Armor", true);
        assertEquals(1f, surface(pose, Skeleton.BODY, mark, hidden).opacity());
        mark.remove("Armor");
        mark.putBoolean("Bone", true);
        assertEquals(1f, surface(pose, Skeleton.HEAD, mark, hidden).opacity());
        assertEquals(2, Arrays.stream(samples).sum());
    }
}
