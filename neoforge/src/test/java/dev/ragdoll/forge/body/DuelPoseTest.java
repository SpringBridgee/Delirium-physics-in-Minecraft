package dev.ragdoll.forge.body;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DuelPoseTest {
    private static Vec3 point(DuelPose pose,int part,double x,double y,double z) {
        var q=new Quaternionf();
        double[] origin=new double[3];
        pose.lerpPart(part,1,origin,q);
        var p=new Vector3f((float)x,(float)y,(float)z).mul((float)pose.size().body/16).rotate(q);
        assertEquals(1,q.lengthSquared(),1e-5);
        return new Vec3(origin[0]+p.x,origin[1]+p.y,origin[2]+p.z);
    }

    @Test void gripAndJointsStayAttachedAcrossSweeps() {
        Vec3 base=new Vec3(11602,64,-5234);
        for (BipedSize size:BipedSize.values()) for (boolean left:new boolean[]{false,true}) {
            for (BladeMotion motion:BladeMotion.values()) {
                if (motion==BladeMotion.STOP) continue;
                var path=new DuelPose.Path(motion,2.42f,-.25f,(float)(1.1*size.body),left);
                for(double t=0;t<=motion.total;t+=.5) {
                    var frame=path.sample(base,size,t);
                    DuelPose pose=new DuelPose(path,frame,size,base);
                    assertEquals(path.length(),frame.blade().hand().distanceTo(frame.blade().tip()),1e-6);
                    Vec3 hand=point(pose,left?Skeleton.L_LARM:Skeleton.R_LARM,left?-6:6,-12,-2);
                    assertEquals(0,frame.blade().hand().distanceTo(hand),1e-5,motion+" hand @ "+t);
                    for(int part=2;part<Skeleton.PARTS;part++) {
                        double[] j=Skeleton.JOINT_CENTER[part];
                        Vec3 joint=point(pose,part,-j[0],-j[1],j[2]);
                        Vec3 parent=point(pose,Skeleton.PARENT[part],-j[0],-j[1],j[2]);
                        assertEquals(0,joint.distanceTo(parent),1e-5,motion+" joint "+part);
                    }
                }
            }
        }
    }

    @Test void guardMeetsEachWeaponBeforeItCanReachTheBody() {
        var size=BipedSize.ADULT;
        for (var weapon:DuelWeapon.values()) {
            if (weapon==DuelWeapon.NONE) continue;
            var move=weapon.attack(false);
            var a=new DuelPose.Path(move,0,0,(float)weapon.length,false,weapon.longGrip);
            var b=new DuelPose.Path(Duels.guardFor(move),(float)Math.PI,0,(float)DuelWeapon.AXE.length,false);
            for(double distance:new double[]{.75,.85,1.1,1.25,1.45,1.75,2}) {
                var feet=new Vec3(0,0,-distance);
                boolean met=false;
                for(int tick=move.windup*10+1;tick<=move.end*10;tick++) {
                    var attack=a.sample(Vec3.ZERO,size,tick*.1).blade();
                    var target=b.sample(feet,size,tick*.1-2);
                    var guard=target.blade();
                    var clash=BladeContact.crossing(attack.hand(),attack.tip(),guard.hand(),guard.tip());
                    var body=new DuelPose(b,target,size,feet).state();
                    var hit=Wounds.entry(body,attack.hand(),attack.tip(),size);
                    if (clash!=null && (hit==null || attack.hand().distanceTo(clash)
                            <=attack.hand().distanceTo(HostEnvironment.vector(hit.world()))+.06)) {
                        met=true;
                        break;
                    }
                    if(hit!=null) break;
                }
                assertTrue(met,b.move()+" missed "+weapon+" at "+distance);
            }
        }
    }

    @Test void longWeaponsKeepBothGripsOnTheShaft() {
        for (var weapon:DuelWeapon.values()) {
            if (!weapon.longGrip) continue;
            for (var move:new BladeMotion[]{weapon.attack(false),weapon.attack(true),
                    BladeMotion.GUARD,BladeMotion.HIGH_GUARD,BladeMotion.SIDE_GUARD,BladeMotion.PARRY}) for (boolean left:new boolean[]{false,true}) {
                var path=new DuelPose.Path(move,.73f,-.2f,(float)weapon.length,left,true);
                for (double age=0;age<=move.total;age+=.25) {
                    var frame=path.sample(Vec3.ZERO,BipedSize.ADULT,age);
                    var pose=new DuelPose(path,frame,BipedSize.ADULT,Vec3.ZERO);
                    var grip=point(pose,left?Skeleton.L_LARM:Skeleton.R_LARM,left?-6:6,-12,-2);
                    var lead=point(pose,left?Skeleton.R_LARM:Skeleton.L_LARM,left?6:-6,-12,-2);
                    assertEquals(0,frame.blade().hand().distanceTo(grip),1e-5,weapon+" main "+age);
                    assertEquals(0,frame.blade().at(.17).distanceTo(lead),1e-5,weapon+" support "+age);
                }
            }
        }
    }

    @Test void recoilKeepsBothFeetDownAndTheBladeForward() {
        for(boolean left:new boolean[]{false,true}) {
            var path=new DuelPose.Path(BladeMotion.PARRY,0,0,1.12f,left);
            for(double age=0;age<=BladeMotion.PARRY.total;age+=.25) {
                var frame=path.sample(Vec3.ZERO,BipedSize.ADULT,age);
                var pose=new DuelPose(path,frame,BipedSize.ADULT,Vec3.ZERO);
                assertEquals(0,frame.hip().x,1e-6);
                assertTrue(frame.blade().tip().z<frame.blade().hand().z-.5);
                for(int sign:new int[]{1,-1}) {
                    var foot=point(pose,sign==1?Skeleton.R_THIGH+1:Skeleton.L_THIGH+1,sign*1.9,-24,0);
                    assertEquals(0,foot.y,1e-5);
                    assertEquals(sign*.18,foot.x,1e-5);
                }
            }
        }
    }

    @Test void swordDropsFromAboveTheHeadOnBothAttackAndCounter() {
        for (boolean left:new boolean[]{false,true}) for (boolean counter:new boolean[]{false,true}) {
            var move=DuelWeapon.SWORD.attack(counter);
            assertTrue(move.cuts());
            var path=new DuelPose.Path(move,0,0,1.12f,left);
            var wind=path.sample(Vec3.ZERO,BipedSize.ADULT,move.windup);
            var hit=path.sample(Vec3.ZERO,BipedSize.ADULT,move.windup+2);
            var finish=path.sample(Vec3.ZERO,BipedSize.ADULT,move.end);
            assertTrue(wind.blade().tip().y>2.55);
            assertTrue(finish.blade().tip().y>.08 && finish.blade().tip().y<.4);
            assertTrue(hit.blade().tip().z< -1.6);
            assertEquals(1,hit.step(),1e-6);
            assertTrue(hit.hip().z<wind.hip().z);
            double last=Double.POSITIVE_INFINITY;
            for(double t=move.windup;t<=move.end;t+=.1) {
                var tip=path.sample(Vec3.ZERO,BipedSize.ADULT,t).blade().tip();
                assertTrue(Math.abs(tip.x)<.15 && tip.y<=last);
                last=tip.y;
            }
        }
    }

    @Test void edgeFollowsMovingWoundAndReleasesWithoutStretchingTheGrip() {
        for(boolean left:new boolean[]{false,true}) {
            var path=new DuelPose.Path(BladeMotion.SLASH,0,0,1.12f,left);
            var size=BipedSize.ADULT;
            var start=path.sample(Vec3.ZERO,size,6);
            var hit=new BladeHit(Skeleton.BODY,Vec3.ZERO,new Vec3(.1,0,0),new Vec3(1,0,0),6,.7f);
            var anchor=start.blade().at(.7).add(left?-.08:.08,0,.07);
            var held=path.embedded(Vec3.ZERO,size,7.5,hit,anchor);
            assertEquals(0,held.blade().at(.7).distanceTo(anchor),1e-5);
            assertEquals(path.length(),held.blade().hand().distanceTo(held.blade().tip()),1e-5);
            var pose=new DuelPose(path,held,size,Vec3.ZERO);
            var grip=point(pose,left?Skeleton.L_LARM:Skeleton.R_LARM,left?-6:6,-12,-2);
            assertEquals(0,held.blade().hand().distanceTo(grip),1e-5);
            var free=path.embedded(Vec3.ZERO,size,11,hit,anchor);
            assertEquals(path.sample(Vec3.ZERO,size,11).blade(),free.blade());
        }
    }

    @Test void hitMovesTheChestButKeepsBothLegsPlanted() {
        var path=new DuelPose.Path(BladeMotion.GUARD,0,0,1.12f,false);
        var base=new DuelPose(path,path.sample(Vec3.ZERO,BipedSize.ADULT,3),BipedSize.ADULT,Vec3.ZERO);
        var hit=new BladeHit(Skeleton.BODY,Vec3.ZERO,Vec3.ZERO,new Vec3(1,0,0),5,.8f);
        var shifted=hit.react(base,0,2);
        assertTrue(hit.anchor(shifted,0).x-hit.anchor(base,0).x>.15);
        for(int leg=Skeleton.R_THIGH;leg<Skeleton.PARTS;leg++) {
            var probe=new BladeHit(leg,Vec3.ZERO,Vec3.ZERO,Vec3.ZERO,0,0);
            assertEquals(probe.anchor(base,0),probe.anchor(shifted,0));
        }
        assertSame(base,hit.react(base,0,BladeHit.REACTION_TICKS));
    }

    @Test void bladeDoesNotTeleportWithOpponent() {
        var path=new DuelPose.Path(BladeMotion.SLASH,0,0,1.12f,false);
        var start=path.sample(Vec3.ZERO,BipedSize.ADULT,4);
        var mid=path.sample(Vec3.ZERO,BipedSize.ADULT,6);
        var end=path.sample(Vec3.ZERO,BipedSize.ADULT,8);
        assertTrue(start.blade().tip().x<-.55 && end.blade().tip().x>.55);
        assertTrue(mid.blade().tip().z < -1.6);
        assertTrue(mid.hip().z<start.hip().z);
    }
}
