package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.CombatMotion;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BabyPoseTest {
    @Test void runningAndWeaponLayersPreserveBabyProportions() {
        PoseSource adult = (part, delta, p, q) -> { p[0]=p[1]=p[2]=0; q.identity(); };
        PoseSource baby = PoseSource.sized(adult, BipedSize.BABY);
        for (int step=0; step<24; step++) {
            float phase=(float)(step*Math.PI/12);
            var a=RunPose.attach(adult,phase,1);
            var b=RunPose.attach(baby,phase,1);
            assertEquals(BipedSize.BABY,b.size());
            var frame=CombatMotion.sample(CombatMotion.Action.ZOMBIE_READY,0,0,0);
            a=CombatPose.attach(a,frame,false,0.7f);
            b=CombatPose.attach(b,frame,false,0.7f);
            assertEquals(BipedSize.BABY,b.size());
            for (int part=2; part<10; part++) {
                double[] ap=new double[3],bp=new double[3];
                Quaternionf aq=new Quaternionf(),bq=new Quaternionf();
                a.lerpPart(part,0,ap,aq); b.lerpPart(part,0,bp,bq);
                for (int axis=0; axis<3; axis++) assertEquals(ap[axis]*0.5,bp[axis],1e-6);
                assertEquals(1,Math.abs(aq.dot(bq)),1e-5);
            }
            for (int limb=0;limb<4;limb++) {
                double[] ap=LimbMesh.skinPoint(a,limb,3,12,2);
                double[] bp=LimbMesh.skinPoint(b,limb,3,12,2);
                for(int axis=0;axis<3;axis++) assertEquals(ap[axis]*0.5,bp[axis],1e-6);
            }
        }
    }
}
