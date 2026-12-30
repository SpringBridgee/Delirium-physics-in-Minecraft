package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.AnimationCombat;
import dev.ragdoll.forge.body.CombatMotion;
import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.BipedSize;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CombatHandoffPoseTest {
    @Test void taczAlwaysUsesTheRightModelPassEvenAtTheLeftWrist() {
        assertFalse(EquipmentRenderer.renderLeft(true, true));
        assertFalse(EquipmentRenderer.renderLeft(false, true));
        assertTrue(EquipmentRenderer.renderLeft(true, false));
        assertFalse(EquipmentRenderer.renderLeft(false, false));
    }

    @Test void handedOffArmsMatchRenderedWeaponPose() {
        for(var size:new BipedSize[]{BipedSize.ADULT,BipedSize.BABY})
        for(boolean left:new boolean[]{false,true})
        for(double yaw:new double[]{0,90,180,-90})
        for(float progress:new float[]{0,.18f,.32f,.48f,.62f,.82f,1})
        for(var action:CombatMotion.Action.values()) {
            double[] origin={10000,70,-9000};
            var rig=McRig.walkingPose(new double[]{0,0,.75},yaw,progress*2*Math.PI,.8);
            var clip=CombatMotion.sample(action,progress,.2f,-.3f);
            var expected=CombatPose.attach(PoseSource.fromState(McRig.renderState(rig,origin,size),size),clip,left,1);
            AnimationCombat.applyArms(rig,clip,left);
            var actual=PoseSource.fromState(McRig.renderState(rig,origin,size),size);
            for(int part=2;part<=5;part++) {
                double[] ep=new double[3],ap=new double[3];
                var eq=new Quaternionf();var aq=new Quaternionf();
                expected.lerpPart(part,1,ep,eq);actual.lerpPart(part,1,ap,aq);
                assertArrayEquals(ep,ap,2e-6,action+" part "+part+" socket");
                assertEquals(1,Math.abs(eq.dot(aq)),2e-6,action+" part "+part+" orientation");
            }
        }
    }
}
