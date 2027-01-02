package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import static dev.ragdoll.forge.body.BladeMotion.*;
import static dev.ragdoll.physics.Skeleton.*;
import static org.junit.jupiter.api.Assertions.*;

class BladeResponseTest {
    private static DuelPose pose(BladeMotion motion,double time) {
        var path=new DuelPose.Path(motion,0,0,1.12f,false);
        return new DuelPose(path,path.sample(Vec3.ZERO,BipedSize.ADULT,time),BipedSize.ADULT,Vec3.ZERO);
    }

    private static Vec3 at(PoseSource source,int part,double x,double y,double z) {
        double[] p=new double[3];
        Quaternionf q=new Quaternionf();
        source.lerpPart(part,0,p,q);
        assertEquals(1,q.lengthSquared(),1e-5);
        return new Vec3(p[0],p[1],p[2]).add(new Vec3(new Vec3(x,y,z).toVector3f().rotate(q)));
    }

    private static BladeHit chop(int part,float strain,double depth) {
        return new BladeHit(part,new Vec3(.1,0,0),new Vec3(0,-depth,0),new Vec3(0,-1,0),8,.72f,CHOP,strain);
    }

    @Test void descendingBlowCompressesBodyWithoutMovingTheFeet() {
        var base=pose(GUARD,3);
        var hit=chop(HEAD,.55f,.1);
        var displaced=hit.react(base,0,2);
        assertTrue(at(displaced,BODY,0,0,0).y<at(base,BODY,0,0,0).y-.035);
        for(int sign:new int[]{1,-1}) {
            int shin=sign==1?R_SHIN:L_SHIN;
            assertEquals(0,at(base,shin,sign*1.9/16,-1.5,0)
                    .distanceTo(at(displaced,shin,sign*1.9/16,-1.5,0)),1e-5);
        }
    }

    @Test void accumulatedStrainMovesOneFootAndCanDropOneKnee() {
        var base=pose(GUARD,3);
        var step=new BladeHit(R_THIGH,new Vec3(.1,-.9,0),Vec3.ZERO,new Vec3(0,0,1),7,.8f,SWING,.8f);
        assertTrue(step.steps() && !step.kneels());
        var stagger=step.react(base,0,3);
        assertTrue(at(stagger,R_SHIN,1.9/16,-1.5,0).z>at(base,R_SHIN,1.9/16,-1.5,0).z+.18);
        var hit=chop(R_THIGH,1.22f,.11);
        var down=hit.react(base,0,6);
        assertTrue(hit.kneels());
        double knee=at(down,R_THIGH,1.9/16,-1.125,0).y;
        assertTrue(knee>=.10 && knee<.19,"knee clearance "+knee);
        assertTrue(at(down,L_THIGH,-1.9/16,-1.125,0).y>.24);
        for(double age=0;age<hit.duration();age+=.25) {
            var sampled=hit.react(base,0,age);
            for(int i=2;i<PARTS;i++) {
                double[] pivot=JOINT_CENTER[i];
                double x=-pivot[0]/16,y=-pivot[1]/16,z=pivot[2]/16;
                assertEquals(0,at(sampled,i,x,y,z).distanceTo(at(sampled,PARENT[i],x,y,z)),1e-5);
            }
        }
        assertSame(base,hit.react(base,0,hit.duration()));
    }

    @Test void shallowAndDeepContactsReleaseOnDifferentTimelines() {
        var gouge=chop(BODY,0,.11);
        var graze=chop(BODY,0,.025);
        assertTrue(gouge.release(CHOP)>graze.release(CHOP));
        assertEquals(0,gouge.withdrawal(CHOP,2));
        assertTrue(gouge.draw(CHOP,gouge.release(CHOP)*.8)>.8);
        assertEquals(0,gouge.draw(CHOP,gouge.release(CHOP)),1e-6);
    }

    @Test void impactCarriesTheInterruptedPoseThenGivesControlBack() {
        var attack=pose(SWING,5);
        var base=pose(GUARD,3);
        assertSame(attack,BladeHit.handoff(attack,base,0,1));
        assertSame(base,BladeHit.handoff(attack,base,3,1));
        var mix=BladeHit.handoff(attack,base,1.5,1);
        double y=at(mix,HEAD,0,0,0).y;
        assertEquals(.5*(at(attack,HEAD,0,0,0).y+at(base,HEAD,0,0,0).y),y,1e-5);
    }

    @Test void axeLoadsTheRearFootLongerThanSwordAndFollowsThroughDeeper() {
        var axe=new DuelPose.Path(CHOP,0,0,.92f,false);
        var sword=new DuelPose.Path(SWING,0,0,1.12f,false);
        var heavy=axe.sample(Vec3.ZERO,BipedSize.ADULT,CHOP.windup);
        var light=sword.sample(Vec3.ZERO,BipedSize.ADULT,SWING.windup);
        assertTrue(heavy.hip().z>light.hip().z);
        var finish=axe.sample(Vec3.ZERO,BipedSize.ADULT,CHOP.end);
        var other=sword.sample(Vec3.ZERO,BipedSize.ADULT,SWING.end);
        assertTrue(finish.hip().y<other.hip().y && finish.neck().z<other.neck().z);
        assertTrue(heavy.hip().z-finish.hip().z>.12);
    }

    @Test void heavierContactLoadsKneesAndThrowsTheHandFurtherBack() {
        var small=new DuelPose.Path(PARRY,0,0,1.12f,false,false,.6f).sample(Vec3.ZERO,BipedSize.ADULT,2);
        var large=new DuelPose.Path(PARRY,0,0,1.12f,false,false,1.4f).sample(Vec3.ZERO,BipedSize.ADULT,2);
        assertTrue(large.hip().y<small.hip().y-.04);
        assertTrue(large.blade().hand().z>small.blade().hand().z+.08);
    }
}
