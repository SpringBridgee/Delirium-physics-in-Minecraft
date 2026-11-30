package dev.ragdoll.nm;

import com.sun.jna.Pointer;
import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

public final class NmBody {
   public static final float DT = 0.05F;
   public static final double GETUP_TIME = 1.9;
   public static final double GETUP_BLEND = 0.35;
   private static final double HEALTHY_GETUP_SECONDS = 1.8;
   private static final double WOUNDED_GETUP_SECONDS = 2.1;
   private static final double SHOULDER_TWIST_KEPT = 0.15;
   private final NmSystem nm;
   private final NmLib L;
   private Pointer world;
   private Pointer agent;
   private Pointer rig;
   public final double[] origin;
   public NmBody.Phase phase = NmBody.Phase.ACTIVE;
   public int ticks;
   public double health = 200.0;
   private float strength = 1.0F;
   private final float[] poseBuf = new float[75];
   private final float[] velocity = new float[3];
   private double[][] bones;
   private boolean bodyContact;
   private int idleArmTicks;
   private final float[] gripParts = new float[147];
   private double[] leftGrip;
   private double[] rightGrip;
   private boolean ledgeCaught;
   private static final int NAVIGATION_LANDING_TICKS = 5;
   private double[][] landingFrom;
   private int landingTick;
   private double getupElapsed;
   private double getupDuration;
   private double getupYaw;
   private double groundZ;
   private boolean getupProne;
   private double[] getupHips;
   private double[][] getupStand;
   private float getupStandYaw;
   private double[][] getupFrom;
   private GetUpClips.Rise rise;
   private int lastTerrainHash;
   private StairGait stairGait;
   private int fallWallsUntil;
   private List<double[]> fallSurfaces = List.of();
   private int lastMovers;
   private final float[] pelvisBuf = new float[7];
   private double[] hipsOffset = new double[]{0.0, 0.0, 0.0};
   public double[] lastHit;
   public static final int HEAD_PART = 12;
   private static boolean shotForceMissing;
   private static boolean shotgunMissing;

   private NmBody(NmSystem nm, double[] origin) {
      this.nm = nm;
      this.L = nm.lib;
      this.origin = origin;
   }

   public static NmBody takeOver(
      NmSystem nm, double[] feetMc, double mcYaw, double limbPos, double limbSpeed, double armPitch, double[] velMc, List<double[]> terrain
   ) {
      NmBody b = new NmBody(nm, new double[]{Math.floor(feetMc[0]), Math.floor(feetMc[1]), Math.floor(feetMc[2])});
      NmLib L = nm.lib;
      b.world = L.nm_world_create();
      L.nm_world_set_scale(b.world, nm.scale);
      b.setTerrain(terrain);
      double[] hips = b.toNm(new double[]{feetMc[0], feetMc[1] + 0.75, feetMc[2]});
      double[][] now = McRig.bipedPose(hips, mcYaw, limbPos, limbSpeed, armPitch);
      double[] dv = b.dirToNm(velMc);
      double[][] before = McRig.bipedPose(M.sub(hips, M.mul(dv, 0.05F)), mcYaw, limbPos - limbSpeed, limbSpeed, armPitch);

      try {
         b.createAgent(now, before);
         return b;
      } catch (RuntimeException var19) {
         b.destroy();
         throw var19;
      }
   }

   private void createAgent(double[][] now, double[][] before) {
      this.agent = this.L.nm_agent_create(this.nm.build, new float[]{0.0F, 0.0F, 0.0F}, 0.0F, (float)Math.random());
      if (this.agent == null) {
         throw new IllegalStateException("nm_agent_create: " + this.nm.lastError());
      } else {
         float[] pos = new float[3];
         float[] rot = new float[4];
         float[] zero = new float[3];

         for (int i = 0; i < 21; i++) {
            if (this.L.nm_build_part_frame(this.nm.build, i, pos, rot) >= 0) {
               for (int k = 0; k < 3; k++) {
                  pos[k] *= this.nm.scale;
               }

               this.L.nm_agent_set_part_state(this.agent, i, pos, rot, zero, zero);
            }
         }

         this.fitShoulderTwist(6, zero);
         this.fitShoulderTwist(9, zero);
         this.idleArmTicks = 0;
         this.rig = this.L.nm_rig_create(this.agent, 18, this.nm.parents, McRig.bindFrames(), this.nm.map);
         if (this.rig == null) {
            throw new IllegalStateException("nm_rig_create: " + this.nm.lastError());
         } else {
            float[] t = new float[7];
            this.L.nm_agent_get_part_transforms(this.agent, t, 1);
            double[] pq = new double[]{t[3], t[4], t[5], t[6]};
            this.hipsOffset = M.rot(M.qConj(pq), M.sub(McRig.BIND[0], new double[]{t[0], t[1], t[2]}));
            this.L.nm_rig_take(this.rig, this.agent, McRig.flatten(now), before != null ? McRig.flatten(before) : null, before != null ? 0.05F : 0.0F);
            this.bones = now;
         }
      }
   }

   private void fitShoulderTwist(int bone, float[] zero) {
      int part = this.nm.map[bone];
      int forearm = this.nm.map[bone + 1];
      int hand = this.nm.map[bone + 2];
      float[] angles = new float[3];
      float[] limits = new float[3];
      float[] shoulder = new float[3];
      float[] elbow = new float[3];
      this.L.nm_agent_get_joint_angle(this.agent, part, angles);
      if (this.L.nm_agent_get_joint(this.agent, part, null, shoulder, null, limits, null) == 1) {
         if (this.L.nm_agent_get_joint(this.agent, forearm, null, elbow, null, null, null) >= 0) {
            double twist = angles[2];
            if (!(Math.abs(twist) <= limits[2])) {
               double target = twist * 0.15;
               double[] pivot = new double[]{shoulder[0], shoulder[1], shoulder[2]};
               double[] axis = M.norm(M.sub(new double[]{elbow[0], elbow[1], elbow[2]}, pivot));
               double a0 = 0.0;
               double t0 = twist;
               double a1 = 0.2;
               double t1 = this.turnArm(part, forearm, hand, pivot, axis, a1, zero);

               for (int i = 0; i < 4 && Math.abs(t1 - target) > 0.01 && Math.abs(t1 - t0) > 1.0E-4; i++) {
                  double a2 = a1 + (target - t1) * (a1 - a0) / (t1 - t0);
                  a0 = a1;
                  t0 = t1;
                  a1 = a2;
                  t1 = this.turnArm(part, forearm, hand, pivot, axis, a2, zero);
               }

               this.nm.check(this.L.nm_agent_recentre_joint(this.agent, part), "fit the shoulder's twist range");
            }
         }
      }
   }

   private double turnArm(int shoulder, int forearm, int hand, double[] pivot, double[] axis, double angle, float[] zero) {
      double[] turn = M.qAxisAngle(axis, angle);
      float[] position = new float[3];
      float[] rotation = new float[4];

      for (int part : new int[]{shoulder, forearm, hand}) {
         this.nm.check(this.L.nm_build_part_frame(this.nm.build, part, position, rotation), "read the arm bind frame");
         double[] p = M.add(
            pivot, M.rot(turn, M.sub(new double[]{position[0] * this.nm.scale, position[1] * this.nm.scale, position[2] * this.nm.scale}, pivot))
         );
         double[] q = M.qMul(turn, new double[]{rotation[0], rotation[1], rotation[2], rotation[3]});
         this.nm
            .check(
               this.L.nm_agent_set_part_state(this.agent, part, f(p), new float[]{(float)q[0], (float)q[1], (float)q[2], (float)q[3]}, zero, zero),
               "turn the arm about its length"
            );
      }

      float[] angles = new float[3];
      this.L.nm_agent_get_joint_angle(this.agent, shoulder, angles);
      return angles[2];
   }

   private double imp(double ns) {
      return ns * Math.pow(this.nm.scale, 3.5);
   }

   private double[] imp(double[] v) {
      return M.mul(v, Math.pow(this.nm.scale, 3.5));
   }

   public double[] toNm(double[] mc) {
      return new double[]{mc[0] - this.origin[0], -(mc[2] - this.origin[2]), mc[1] - this.origin[1]};
   }

   public double[] toMc(double[] nmv) {
      return new double[]{nmv[0] + this.origin[0], nmv[2] + this.origin[1], -nmv[1] + this.origin[2]};
   }

   public double[] dirToNm(double[] d) {
      return new double[]{d[0], -d[2], d[1]};
   }

   public double[] dirToMc(double[] d) {
      return new double[]{d[0], d[2], -d[1]};
   }

   private static float[] f(double[] v) {
      return new float[]{(float)v[0], (float)v[1], (float)v[2]};
   }

   public void addFloor(double yMc) {
      this.L.nm_world_add_floor(this.world, 0.0F, 0.0F, (float)(yMc - this.origin[1]), 50.0F);
   }

   public boolean usingStepSupport() {
      return this.stairGait != null;
   }

   public void stepSupport(V3 feet, V3 direction, double speed, float yaw, DoubleBinaryOperator tread) {
      this.setCombatPosture(false);
      if (this.stairGait == null) {
         this.releaseIdleArms();
         this.stairGait = new StairGait(this, this.bones, direction);
         this.stopWalking();
         this.L.nm_agent_task_stop(this.agent);
         this.L.nm_msg_send_text(this.agent, this.world, "stopAllBehaviours");
         this.nm.check(this.L.nm_agent_keyframe(this.agent, "lb", 1), "guide stair walking legs");
         this.nm.check(this.L.nm_agent_keyframe(this.agent, "uk", 1), "guide the spine and neck on stairs");
         this.nm.check(this.L.nm_agent_hold(this.agent, "ua", 7.0F, 1.0F, 0.9F), "support physical arms on stairs");
         this.nm.check(this.L.nm_agent_follow(this.agent, "ua", 1.0F), "guide the arm swing on stairs");
      }

      double[][] pose = this.stairGait.advance(this, feet, direction, speed, yaw, tread);
      this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, McRig.flatten(pose)), "guide stair foot placement");
   }

   public boolean stairFeetPlanted(V3 feet) {
      return this.stairGait != null && this.stairGait.onLevelTread(feet);
   }

   public void resumeFromStairs(V3 movement) {
      double[][] previous = new double[this.bones.length][];
      double[] motion = this.dirToNm(new double[]{movement.x, 0.0, movement.z});

      for (int i = 0; i < this.bones.length; i++) {
         previous[i] = (double[])this.bones[i].clone();

         for (int axis = 0; axis < 3; axis++) {
            previous[i][axis] = previous[i][axis] - motion[axis];
         }
      }

      this.rebuildAndBalance(this.bones, previous);
   }

   public boolean finishStepSupport() {
      if (this.stairGait == null) {
         return false;
      } else {
         this.nm.check(this.L.nm_agent_keyframe(this.agent, "lb", 0), "release stair walking legs");
         this.nm.check(this.L.nm_agent_keyframe(this.agent, "uk", 0), "release the spine and neck");
         this.nm.check(this.L.nm_agent_hold(this.agent, "ua", 0.0F, 0.0F, 0.0F), "release stair arm support");
         this.nm.check(this.L.nm_agent_follow(this.agent, "ua", 0.0F), "clear stair arm targets");
         this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, null), "clear stair pose");
         this.stairGait = null;
         return true;
      }
   }

   public void setTerrain(List<double[]> boxes) {
      if (boxes != null) {
         int hash = 1;

         for (double[] b : boxes) {
            for (double v : b) {
               hash = hash * 31 + Double.hashCode(v);
            }
         }

         if (hash != this.lastTerrainHash) {
            this.lastTerrainHash = hash;
            BlockMesh.Mesh mesh = BlockMesh.build(boxes);
            float[] pos = new float[mesh.verts.size() * 3];

            for (int i = 0; i < mesh.verts.size(); i++) {
               double[] p = this.toNm(mesh.verts.get(i));
               pos[i * 3] = (float)p[0];
               pos[i * 3 + 1] = (float)p[1];
               pos[i * 3 + 2] = (float)p[2];
            }

            int[] tri = new int[mesh.tris.size() * 3];

            for (int i = 0; i < mesh.tris.size(); i++) {
               System.arraycopy(mesh.tris.get(i), 0, tri, i * 3, 3);
            }

            this.nm.check(this.L.nm_world_set_mesh(this.world, 0, pos, mesh.verts.size(), tri, mesh.tris.size(), null), "terrain mesh");
         }
      }
   }

   public boolean needsFallTerrain(double verticalSpeed) {
      return verticalSpeed < -6.0 || !this.fallSurfaces.isEmpty();
   }

   public void setFallTerrain(List<double[]> terrain, double[] motion) {
      boolean fast = motion[1] < -6.0;
      if (fast) {
         this.fallWallsUntil = this.ticks + 8;
      }

      if (fast || !this.fallSurfaces.isEmpty()) {
         double[] hips = this.hipsMc();
         double x = hips[0];
         double y = hips[1];
         double z = hips[2];
         double dx = motion[0] * 0.05F;
         double dz = motion[2] * 0.05F;
         double minY = y - 1.5 + Math.min(0.0, motion[1] * 0.05F);
         float[] boxes = new float[terrain.size() * 10];
         List<double[]> surfaces = new ArrayList<>();
         if (this.ticks < this.fallWallsUntil) {
            for (double[] b : terrain) {
               if (!(b[4] < minY)
                  && !(b[4] > y + 0.02)
                  && !(b[3] <= x + Math.min(0.0, dx) - 1.0)
                  && !(b[0] >= x + Math.max(0.0, dx) + 1.0)
                  && !(b[5] <= z + Math.min(0.0, dz) - 1.0)
                  && !(b[2] >= z + Math.max(0.0, dz) + 1.0)) {
                  int i = surfaces.size() * 10;
                  surfaces.add(b);
                  double[] center = this.toNm(new double[]{(b[0] + b[3]) / 2.0, (b[1] + b[4]) / 2.0, (b[2] + b[5]) / 2.0});
                  boxes[i] = (float)center[0];
                  boxes[i + 1] = (float)center[1];
                  boxes[i + 2] = (float)center[2];
                  boxes[i + 6] = 1.0F;
                  boxes[i + 7] = (float)((b[3] - b[0]) / 2.0);
                  boxes[i + 8] = (float)((b[5] - b[2]) / 2.0);
                  boxes[i + 9] = (float)((b[4] - b[1]) / 2.0);
               }
            }
         }

         int count = surfaces.size();
         if (count > 0 || !this.fallSurfaces.isEmpty()) {
            this.nm.check(this.L.nm_world_set_walls(this.world, count == 0 ? null : boxes, count), "solid landing surfaces");
         }

         this.fallSurfaces = surfaces;
      }
   }

   public void setMovers(List<double[]> boxes) {
      if (!boxes.isEmpty() || this.lastMovers != 0) {
         float[] f = new float[boxes.size() * 13];

         for (int i = 0; i < boxes.size(); i++) {
            double[] b = boxes.get(i);
            double[] c = this.toNm(new double[]{b[0], b[1], b[2]});
            double[] v = this.dirToNm(new double[]{b[6], b[7], b[8]});
            int o = i * 13;
            f[o] = (float)c[0];
            f[o + 1] = (float)c[1];
            f[o + 2] = (float)c[2];
            f[o + 6] = 1.0F;
            f[o + 7] = (float)b[3];
            f[o + 8] = (float)b[5];
            f[o + 9] = (float)b[4];
            f[o + 10] = (float)v[0];
            f[o + 11] = (float)v[1];
            f[o + 12] = (float)v[2];
         }

         this.nm.check(this.L.nm_world_set_boxes(this.world, boxes.isEmpty() ? null : f, boxes.size()), "moving boxes");
         this.lastMovers = boxes.size();
      }
   }

   public void setHostMovers(List<double[]> players, double[] vehicle, boolean playerDriver) {
      List<double[]> boxes = new ArrayList<>(players.size() + 1);
      boxes.add(vehicle != null ? vehicle : new double[]{this.origin[0], this.origin[1] + 1024.0, this.origin[2], 0.05, 0.05, 0.05, 0.0, 0.0, 0.0});
      boxes.addAll(players);
      this.setMovers(boxes);
      int[] kinds = new int[boxes.size()];
      Arrays.fill(kinds, 1);
      kinds[0] = playerDriver ? 16 : 0;
      this.nm.check(this.L.nm_world_set_box_kinds(this.world, kinds, kinds.length), "moving box kinds");
   }

   public void tick() {
      this.tick(true);
   }

   public void tick(boolean allowIdleArms) {
      this.ticks++;
      if (allowIdleArms
         && this.phase == NmBody.Phase.ACTIVE
         && !this.bodyContact
         && this.stairGait == null
         && this.landingFrom == null
         && this.leftGrip == null
         && this.settledStanding()
         && !this.taskRunning()
         && this.movingSlowly(0.3)) {
         if (++this.idleArmTicks == 1) {
            this.nm.check(this.L.nm_agent_hold(this.agent, "ua", 6.0F, 1.0F, 0.9F), "support resting arms");
            this.nm.check(this.L.nm_agent_follow(this.agent, "ua", 1.0F), "guide resting arms");
         }

         this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, McRig.flatten(McRig.restingArms(this.bones))), "set the resting arm pose");
      } else {
         this.releaseIdleArms();
      }

      if (this.walkingPosture && this.phase == Phase.ACTIVE && this.stairGait == null && this.landingFrom == null && this.leftGrip == null) {
         double[][] target = McRig.restingArms(this.bones);
         double[] chest = Arrays.copyOfRange(this.bones[3], 3, 7);
         for (int bone : new int[]{4, 5}) {
            double[] position = M.add(Arrays.copyOf(this.bones[3], 3), M.rot(chest, M.sub(McRig.BIND[bone], McRig.BIND[3])));
            target[bone] = new double[]{position[0],position[1],position[2],chest[0],chest[1],chest[2],chest[3]};
         }
         this.nm.check(this.L.nm_agent_hold(this.agent, "ua", 6.0F, 1.0F, 0.9F), "support walking arms");
         this.nm.check(this.L.nm_agent_follow(this.agent, "ua", 0.45F), "keep walking arms clear of the torso");
         this.nm.check(this.L.nm_agent_hold(this.agent, "un", 8.0F, 1.0F, 1.0F), "walking neck support");
         this.nm.check(this.L.nm_agent_follow(this.agent, "un", 1.0F), "walking neck posture");
         this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, McRig.flatten(target)), "walking posture target");
      }
      if(this.combatPosture && this.phase==Phase.ACTIVE && !this.bodyContact && this.stairGait==null && this.landingFrom==null && this.leftGrip==null) {
         float ramp=(float)M.smoothstep(0,1,Math.min(1,++this.combatPostureTicks/6.0));
         this.nm.check(this.L.nm_agent_hold(this.agent,"uk",5.0f*ramp,0.9f,0.65f),"support combat spine");
         this.nm.check(this.L.nm_agent_follow(this.agent,"uk",0.6f*ramp),"guide combat spine");
         this.nm.check(this.L.nm_rig_incoming(this.rig,this.agent,McRig.flatten(McRig.combatPosture(this.bones))),"combat posture target");
      }
      this.bodyContact = false;
      if (this.phase == NmBody.Phase.GETUP) {
         this.getupElapsed = Math.min(this.getupDuration, this.getupElapsed + 0.05F);
         double clipTime = this.getUpClipDuration() * (this.getupElapsed / this.getupDuration);
         double[][] clip = this.getUpFrame(clipTime);
         if (clipTime < 0.35) {
            clip = McRig.blend(this.getupFrom, clip, M.smoothstep(0.0, 1.0, clipTime / 0.35));
         }

         this.L.nm_rig_incoming(this.rig, this.agent, McRig.flatten(clip));
      }

      double[] before = this.phase != NmBody.Phase.GETUP && !this.fallSurfaces.isEmpty() ? this.hipsMc() : null;
      this.nm.check(this.L.nm_agent_step(this.agent, this.world, 0.05F), "physics step");
      this.readPose();
      if (before != null) {
         this.preventFloorCrossing(before, this.hipsMc());
      }

      if (this.landingFrom != null && this.landingTick == 5) {
         this.landingFrom = null;
         this.rebuildAndBalance(this.bones, null);
      }
   }

   public boolean idleArmsReady() {
      return this.idleArmTicks >= 16;
   }

   private void releaseIdleArms() {
      if (this.idleArmTicks != 0) {
         this.idleArmTicks = 0;
         this.nm.check(this.L.nm_agent_hold(this.agent, "ua", 0.0F, 0.0F, 0.0F), "release resting arm support");
         this.nm.check(this.L.nm_agent_follow(this.agent, "ua", 0.0F), "release resting arm targets");
         this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, null), "clear the resting arm pose");
      }
   }

   public boolean navigationLanding() {
      return this.landingFrom != null;
   }

   public void startNavigationLanding() {
      this.releaseIdleArms();
      this.landingFrom = this.bones;
      this.landingTick = 0;
      this.nm.check(this.L.nm_agent_keyframe(this.agent, "fb", 1), "hold the physical landing pose");
   }

   public void guideNavigationLanding(double[] feet, float yaw) {
      double[] root = this.toNm(new double[]{feet[0], feet[1] + 0.75, feet[2]});
      double[][] target = McRig.bipedPose(root, yaw, 0.0, 0.0, 0.0);
      double progress = M.smoothstep(0.0, 1.0, ++this.landingTick / 5.0);
      double[][] frame = McRig.blend(this.landingFrom, target, progress);
      double[] shift = M.sub(root, frame[0]);

      for (double[] bone : frame) {
         for (int axis = 0; axis < 3; axis++) {
            bone[axis] += shift[axis];
         }
      }

      this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, McRig.flatten(frame)), "guide the physical landing pose");
   }

   public void cancelNavigationLanding() {
      if (this.landingFrom != null) {
         this.landingFrom = null;
         this.L.nm_agent_keyframe(this.agent, "fb", 0);
         this.L.nm_rig_incoming(this.rig, this.agent, null);
      }
   }

   private void preventFloorCrossing(double[] before, double[] after) {
      double descent = before[1] - after[1];
      if (descent > 0.0) {
         double floor = Double.NEGATIVE_INFINITY;

         for (double[] box : this.fallSurfaces) {
            double top = box[4];
            if (!(before[1] < top - 0.02) && !(after[1] >= top)) {
               double t = Math.max(0.0, (before[1] - top) / descent);
               double x = before[0] + (after[0] - before[0]) * t;
               double z = before[2] + (after[2] - before[2]) * t;
               if (x >= box[0] && x <= box[3] && z >= box[2] && z <= box[5]) {
                  floor = Math.max(floor, top);
               }
            }
         }

         if (Double.isFinite(floor)) {
            this.shiftBody(new double[]{0.0, 0.0, floor + 0.14 - after[1]}, new double[3], true);
            this.fallWallsUntil = this.ticks + 8;
         }
      }
   }

   public void launch(double[] motion) {
      if (this.phase != NmBody.Phase.DEAD) {
         this.L.nm_agent_task_stop(this.agent);
         this.L.nm_msg_send_text(this.agent, this.world, "stopAllBehaviours");
         this.nm.check(this.L.nm_agent_task_relax(this.agent, 2.0F, 0.75F), "loosen the launched body");
      }

      this.nm.check(this.L.nm_agent_add_velocity(this.agent, f(this.dirToNm(M.sub(motion, this.motionMc())))), "transfer the launch velocity");
   }

   public void followLaunchHeight(double hipsY, double speed) {
      double rise = hipsY - this.hipsMc()[1];
      double[] motion = this.motionMc();
      double[] change = new double[]{-motion[0] * 0.09, speed - motion[1], -motion[2] * 0.09};
      if (Math.abs(rise) > 1.0E-4 || M.dot(change, change) > 1.0E-4) {
         this.shiftBody(new double[]{0.0, 0.0, rise}, this.dirToNm(change), false);
      }
   }

   public void followNavigation(double[] targetHips, double[] targetMotion) {
      double[] offset = M.sub(targetHips, this.hipsMc());
      double[] change = M.sub(targetMotion, this.motionMc());
      this.shiftBody(this.dirToNm(offset), this.dirToNm(change), false);
   }

   private void shiftBody(double[] offset, double[] motionChange, boolean stopDescent) {
      int parts = 21;
      float[] transforms = new float[parts * 7];
      float[] states = new float[parts * 13];
      float[] angular = new float[3];
      this.nm.check(this.L.nm_agent_get_part_transforms(this.agent, transforms, parts), "body transforms");

      for (int i = 0; i < parts; i++) {
         int at = i * 13;
         System.arraycopy(transforms, i * 7, states, at, 7);
         this.nm.check(this.L.nm_agent_get_part_velocity(this.agent, i, this.velocity, angular), "part velocity");

         for (int axis = 0; axis < 3; axis++) {
            states[at + axis] = states[at + axis] + (float)offset[axis];
            states[at + 7 + axis] = this.velocity[axis] + (float)motionChange[axis];
         }

         if (stopDescent) {
            states[at + 9] = Math.max(0.0F, states[at + 9]);
         }

         System.arraycopy(angular, 0, states, at + 10, 3);
      }

      this.nm.check(this.L.nm_agent_set_part_states(this.agent, states, parts), "move physical body");
      this.readPose();
   }

   private void readPose() {
      this.L.nm_rig_pose(this.rig, this.agent, this.poseBuf);
      this.L.nm_agent_get_part_transforms(this.agent, this.pelvisBuf, 1);
      double[] pq = new double[]{this.pelvisBuf[3], this.pelvisBuf[4], this.pelvisBuf[5], this.pelvisBuf[6]};
      double[] hips = M.add(new double[]{this.pelvisBuf[0], this.pelvisBuf[1], this.pelvisBuf[2]}, M.rot(pq, this.hipsOffset));
      int hb = 72;
      this.poseBuf[hb] = (float)hips[0];
      this.poseBuf[hb + 1] = (float)hips[1];
      this.poseBuf[hb + 2] = (float)hips[2];
      this.bones = McRig.fromRigPose(this.poseBuf);
      if (this.ledgeCaught) {
         this.readGripParts();
      }
   }

   public double[] renderState() {
      if (!this.ledgeCaught) {
         return McRig.renderState(this.bones, this.origin);
      } else {
         double[][] visible = (double[][])this.bones.clone();
         this.alignGrippingArm(visible, 7, 8, this.leftGrip);
         this.alignGrippingArm(visible, 10, 11, this.rightGrip);
         return McRig.renderState(visible, this.origin);
      }
   }

   private void alignGrippingArm(double[][] visible, int forearm, int hand, double[] grip) {
      double[] physical = this.gripHand(hand);
      if (!(M.len(M.sub(physical, grip)) > 0.17)) {
         double[] offset = M.limit(M.sub(physical, this.boneMc(hand)), 0.44);
         visible[forearm] = (double[])this.bones[forearm].clone();
         double[] translation = this.dirToNm(offset);

         for (int axis = 0; axis < 3; axis++) {
            visible[forearm][axis] = visible[forearm][axis] + translation[axis];
         }
      }
   }

   public double[] hipsMc() {
      return this.toMc(new double[]{this.bones[0][0], this.bones[0][1], this.bones[0][2]});
   }

   public double[] headMc() {
      return this.toMc(new double[]{this.bones[5][0], this.bones[5][1], this.bones[5][2]});
   }

   public boolean finite() {
      for (double[] b : this.bones) {
         for (double v : b) {
            if (!Double.isFinite(v)) {
               return false;
            }
         }
      }

      return true;
   }

   public boolean acceptsBodyContacts() {
      return this.agent != null && this.phase != NmBody.Phase.GETUP && !this.navigationLanding();
   }

   public boolean hasPendingBodyContact() {
      return this.bodyContact;
   }

   BodyContacts.Part[] contactParts() {
      NmSystem.PartShape[] shapes = this.nm.contactShapes;
      float[] transforms = new float[shapes.length * 7];
      float[] linear = new float[3];
      float[] angular = new float[3];
      this.nm.check(this.L.nm_agent_get_part_transforms(this.agent, transforms, shapes.length), "contact transforms");
      BodyContacts.Part[] parts = new BodyContacts.Part[shapes.length];

      for (int i = 0; i < shapes.length; i++) {
         int offset = i * 7;
         NmSystem.PartShape shape = shapes[i];
         double[] center = this.toMc(new double[]{transforms[offset], transforms[offset + 1], transforms[offset + 2]});
         double[] rotation = new double[]{transforms[offset + 3], transforms[offset + 4], transforms[offset + 5], transforms[offset + 6]};
         double[] axis = this.dirToMc(M.rot(rotation, new double[]{0.0, shape.halfLength(), 0.0}));
         this.nm.check(this.L.nm_agent_get_part_velocity(this.agent, i, linear, angular), "contact velocity");
         parts[i] = new BodyContacts.Part(
            i, vec(center), vec(axis), new V3(linear[0], linear[2], -linear[1]), new V3(angular[0], angular[2], -angular[1]), shape
         );
      }

      return parts;
   }

   double inverseContactMass() {
      return this.nm.inverseBodyMass;
   }

   void applyBodyContact(int part, V3 point, V3 impulse) {
      double local = 0.72;
      double bulk = (1.0 - local) * this.nm.inverseBodyMass;
      this.nm
         .check(
            this.L
               .nm_agent_apply_impulse(
                  this.agent,
                  part,
                  f(this.toNm(new double[]{point.x, point.y, point.z})),
                  new float[]{(float)(impulse.x * local), (float)(-impulse.z * local), (float)(impulse.y * local)}
               ),
            "body contact impulse"
         );
      this.nm
         .check(
            this.L.nm_agent_add_velocity(this.agent, new float[]{(float)(impulse.x * bulk), (float)(-impulse.z * bulk), (float)(impulse.y * bulk)}),
            "body contact momentum"
         );
      this.bodyContact = true;
   }

   private static V3 vec(double[] v) {
      return new V3(v[0], v[1], v[2]);
   }

   public boolean settledStanding() {
      return this.L.nm_agent_is_settled(this.agent) == 1;
   }

   public boolean balancing() {
      return this.L.nm_agent_is_balancing(this.agent) == 1 && this.L.nm_agent_has_fallen(this.agent) == 0;
   }

   public boolean fallen() {
      return this.L.nm_agent_has_fallen(this.agent) == 1;
   }

   public boolean taskRunning() {
      return this.L.nm_agent_task_running(this.agent) == 1;
   }

   public boolean shouldGetUp(float after) {
      return this.phase == NmBody.Phase.ACTIVE && this.L.nm_agent_should_get_up(this.agent, after) == 1;
   }

   public boolean uprightAt(double floorY) {
      double hips = this.hipsMc()[1];
      return hips - floorY >= 0.52 && hips - floorY <= 0.95 && this.headMc()[1] - hips >= 0.58;
   }

   public boolean movingSlowly(double speed) {
      this.nm.check(this.L.nm_agent_get_com(this.agent, null, this.velocity), "body speed");
      return this.velocity[0] * this.velocity[0] + this.velocity[1] * this.velocity[1] + this.velocity[2] * this.velocity[2] <= speed * speed;
   }

   public double healthRatio() {
      return M.clamp(this.health / 200.0, 0.0, 1.0);
   }

   public void updateLivingHealth(double health) {
      this.health = health;
      if (this.phase != NmBody.Phase.DEAD && this.L.nm_agent_is_dead(this.agent) == 1) {
         this.nm.check(this.L.nm_agent_set_dead(this.agent, 0), "keep the living host awake");
      }
   }

   public boolean getUpDone() {
      return this.phase == NmBody.Phase.GETUP && this.getupElapsed >= this.getupDuration;
   }

   public String getUpName() {
      if (this.rise != null) {
         return this.rise.clip() == 0 ? "gta get_up" : "gta get_up_back";
      } else {
         return this.getupProne ? "own prone" : "own supine";
      }
   }

   private double getUpClipDuration() {
      return this.rise != null ? this.nm.clips.duration[this.rise.clip()] : 1.9;
   }

   private double[][] getUpFrame(double t) {
      double[][] frame = this.rise != null
         ? this.nm.clips.at(this.rise, t)
         : McRig.getUpPose(this.getupProne, Math.min(1.0, t / 1.9), this.getupHips, this.groundZ, this.getupYaw);
      if (this.getupStand == null) {
         return frame;
      } else {
         double blend = M.smoothstep(this.getUpClipDuration() - 0.4, this.getUpClipDuration(), t);
         return blend > 0.0 ? McRig.blend(frame, this.getupStand, blend) : frame;
      }
   }

   public float getUpMcYaw() {
      return this.getupStand == null ? (float)(-Math.toDegrees(this.getupYaw)) : this.getupStandYaw;
   }

   public String check() {
      byte[] buf = new byte[2048];
      this.L.nm_agent_check(this.agent, buf, buf.length);
      return NmSystem.cstr(buf);
   }

   public String feedback() {
      StringBuilder sb = new StringBuilder();
      byte[] buf = new byte[128];
      int[] slot = new int[1];
      float[] v = new float[1];
      int n = this.L.nm_agent_feedback_count(this.agent);

      for (int i = 0; i < n; i++) {
         this.L.nm_agent_feedback_get(this.agent, i, buf, buf.length, slot, v);
         sb.append(NmSystem.cstr(buf)).append(' ');
      }

      return sb.toString().trim();
   }

   public void setStrength(double strength) {
      this.strength = (float)strength;
      this.nm.check(this.L.nm_agent_set_strength(this.agent, this.strength), "body strength");
   }

   public void setBurning(boolean burning) {
      if (this.L.nm_agent_is_burning(this.agent) == 1) {
         this.nm.check(this.L.nm_agent_set_on_fire(this.agent, burning ? 1 : 0, (float)this.health), "update fire");
      } else if (burning) {
         this.nm.check(this.L.nm_agent_task_on_fire(this.agent, this.world, (float)this.health), "start fire");
      }
   }

   public void startHighFall() {
      this.L.nm_msg_send_text(this.agent, this.world, "bodyBalance start=false");
      this.nm.check(this.L.nm_agent_task_high_fall(this.agent, this.world, "*", 0), "high fall");
   }

   public void catchFall() {
      this.L.nm_msg_send_text(this.agent, this.world, "highFall start=false");
      this.nm.check(this.L.nm_agent_task_catch_fall(this.agent, "*"), "catch fall");
   }

   public double[] shoulderMc(boolean left) {
      return this.boneMc(left ? 6 : 9);
   }

   public boolean holdingLedge() {
      return this.ledgeCaught && (M.len(M.sub(this.gripHand(8), this.leftGrip)) <= 0.17 || M.len(M.sub(this.gripHand(11), this.rightGrip)) <= 0.17);
   }

   private void readGripParts() {
      this.nm.check(this.L.nm_agent_get_part_transforms(this.agent, this.gripParts, this.gripParts.length / 7), "read ledge contact");
   }

   private double[] gripHand(int hand) {
      int at = this.nm.map[hand] * 7;
      return this.toMc(new double[]{this.gripParts[at], this.gripParts[at + 1], this.gripParts[at + 2]});
   }

   double[][] bonePose() {
      return this.bones;
   }

   private double[] boneMc(int bone) {
      double[] b = this.bones[bone];
      return this.toMc(new double[]{b[0], b[1], b[2]});
   }

   public void braceHand(double[] point, double[] normal, boolean left) {
      String slot = left ? "pos2" : "pos1";
      String side = left ? "normalL" : "normalR";
      double[] palm = M.add(point, M.mul(normal, 0.04));
      double[] p = M.mul(this.toNm(palm), 1.0 / this.nm.scale);
      double[] n = this.dirToNm(normal);
      String message = "grab start=true justbrace=true useLeft="
         + left
         + " useRight="
         + !left
         + " grabDist=1.18 reachAngle=2.12 oneSideReachAngle=0.02 armStiffness=14 "
         + slot
         + "="
         + p[0]
         + ","
         + p[1]
         + ","
         + p[2]
         + " "
         + side
         + "="
         + n[0]
         + ","
         + n[1]
         + ","
         + n[2];
      this.nm.check(this.L.nm_msg_send_text(this.agent, this.world, message), "brace hand on block");
   }

   public void turnForLedge(double[] outward) {
      double[] goal = this.dirToNm(M.mul(outward, -1.0));
      double[] root = this.bones[0];
      double[] forward = M.rot(new double[]{root[3], root[4], root[5], root[6]}, new double[]{0.0, -1.0, 0.0});
      double angle = Math.atan2(M.cross(forward, goal)[2], M.dot(forward, goal));
      if (!(Math.abs(angle) < 0.22)) {
         double[] rotation = McRig.qz(M.clamp(angle, -0.76, 0.76));
         double[] centre = new double[]{root[0], root[1], root[2]};
         int parts = this.nm.contactShapes.length;
         float[] transforms = new float[parts * 7];
         float[] states = new float[parts * 13];
         float[] angular = new float[3];
         this.nm.check(this.L.nm_agent_get_part_transforms(this.agent, transforms, parts), "ledge turn pose");

         for (int i = 0; i < parts; i++) {
            int from = i * 7;
            int to = i * 13;
            double[] position = new double[]{transforms[from], transforms[from + 1], transforms[from + 2]};
            double[] pose = new double[]{transforms[from + 3], transforms[from + 4], transforms[from + 5], transforms[from + 6]};
            double[] moved = M.add(centre, M.rot(rotation, M.sub(position, centre)));
            double[] turned = M.qMul(rotation, pose);
            this.nm.check(this.L.nm_agent_get_part_velocity(this.agent, i, this.velocity, angular), "ledge turn velocity");

            for (int axis = 0; axis < 3; axis++) {
               states[to + axis] = (float)moved[axis];
               states[to + 7 + axis] = this.velocity[axis];
               states[to + 10 + axis] = angular[axis];
            }

            for (int axis = 0; axis < 4; axis++) {
               states[to + 3 + axis] = (float)turned[axis];
            }
         }

         this.nm.check(this.L.nm_agent_set_part_states(this.agent, states, parts), "turn towards a ledge");
         this.readPose();
      }
   }

   /** Turns the complete physical pose about its pelvis, retaining all relative joint rotations. */
   public void turnToYaw(float yaw) {
      double radians = Math.toRadians(yaw);
      turnWalkingPose(-Math.sin(radians), Math.cos(radians));
   }

   private void turnWalkingPose(double dx, double dz) {
      if (this.phase != Phase.ACTIVE || this.leftGrip != null || this.stairGait != null || this.landingFrom != null) return;
      double[] root = this.bones[0];
      double[] forward = M.rot(Arrays.copyOfRange(this.bones[McRig.SPINE1], 3, 7), new double[]{0, -1, 0});
      double[] goal = {dx, -dz, 0};
      double angle = Math.atan2(forward[0] * goal[1] - forward[1] * goal[0], forward[0] * goal[0] + forward[1] * goal[1]);
      if (Math.abs(angle) < 0.015) return;
      double turnLimit = this.navigationTurning ? 0.16 : 0.08;
      double[] rotation = McRig.qz(M.clamp(angle, -turnLimit, turnLimit));
      double[] centre = Arrays.copyOf(root, 3);
      float[] comVelocity = new float[3];
      this.nm.check(this.L.nm_agent_get_com(this.agent, null, comVelocity), "turning centre of mass velocity");
      double[] drift = {comVelocity[0], comVelocity[1], comVelocity[2]};
      int count = this.nm.contactShapes.length;
      float[] transforms = new float[count * 7], states = new float[count * 13], spin = new float[3];
      this.nm.check(this.L.nm_agent_get_part_transforms(this.agent, transforms, count), "walking turn pose");
      for (int i = 0; i < count; i++) {
         int from = i * 7, to = i * 13;
         double[] position = {transforms[from], transforms[from+1], transforms[from+2]};
         double[] q = {transforms[from+3], transforms[from+4], transforms[from+5], transforms[from+6]};
         double[] moved = M.add(centre, M.rot(rotation, M.sub(position, centre)));
         double[] turned = M.qMul(rotation, q);
         this.nm.check(this.L.nm_agent_get_part_velocity(this.agent, i, this.velocity, spin), "walking turn velocity");
         // Turn limb motion relative to the COM, retaining world-space momentum.
         double[] velocity = M.add(drift, M.rot(rotation, M.sub(new double[]{this.velocity[0], this.velocity[1], this.velocity[2]}, drift)));
         double[] angular = M.rot(rotation, new double[]{spin[0], spin[1], spin[2]});
         for (int a=0; a<3; a++) {
            states[to+a]=(float)moved[a]; states[to+7+a]=(float)velocity[a]; states[to+10+a]=(float)angular[a];
         }
         for (int a=0; a<4; a++) states[to+3+a]=(float)turned[a];
      }
      this.nm.check(this.L.nm_agent_set_part_states(this.agent, states, count), "coordinated walking turn");
      this.readPose();
   }

   public void approachLedge(double[] edge, double[] outward) {
      double[] motion = this.motionMc();
      double separation = M.dot(M.sub(this.hipsMc(), edge), outward);
      double normalSpeed = M.dot(motion, outward);
      double targetSpeed = M.clamp((0.43 - separation) * 5.0, -1.5, 0.15);
      double adjustment = M.clamp(targetSpeed - normalSpeed, -2.1, 0.0);
      double braking = M.clamp(-2.7 - motion[1], 0.0, 0.85);
      if (adjustment < 0.0 || braking > 0.0) {
         double[] correction = M.add(M.mul(outward, adjustment), new double[]{0.0, braking, 0.0});
         this.nm.check(this.L.nm_agent_add_velocity(this.agent, f(this.dirToNm(correction))), "reach towards a ledge");
      }
   }

   public void grab(double[] left, double[] right, double[] normal, float seconds) {
      this.L.nm_msg_send_text(this.agent, this.world, "highFall start=false");
      double braking = Math.max(0.0, -1.8 - this.verticalSpeed());
      if (braking > 0.0) {
         this.L.nm_agent_add_velocity(this.agent, new float[]{0.0F, 0.0F, (float)braking});
      }

      this.leftGrip = (double[])left.clone();
      this.rightGrip = (double[])right.clone();
      this.ledgeCaught = false;
      this.nm.check(this.L.nm_agent_task_grab(this.agent, this.world, this.holdPoint(left, normal), this.holdPoint(right, normal), seconds), "grab");
      this.nm
         .check(
            this.L.nm_msg_send_text(this.agent, this.world, "grab justbrace=false pullUpStrengthLeft=0.55 pullUpStrengthRight=0.55 pullUpTime=0.22"),
            "tune ledge hold"
         );
   }

   private float[] holdPoint(double[] point, double[] normal) {
      double[] p = this.toNm(point);
      double[] n = this.dirToNm(normal);
      return new float[]{(float)p[0], (float)p[1], (float)p[2], (float)n[0], (float)n[1], (float)n[2]};
   }

   public void supportHangingWeight(double edgeY) {
      double below = edgeY - this.hipsMc()[1];
      double desired = M.clamp((below - 1.04) * 7.0, -2.0, 1.4);
      double assist = M.clamp(desired - this.verticalSpeed(), 0.0, 1.0);
      if (assist > 0.0) {
         this.nm.check(this.L.nm_agent_add_velocity(this.agent, new float[]{0.0F, 0.0F, (float)assist}), "take the ledge load");
      }
   }

   public void releaseGrab() {
      this.ledgeCaught = false;
      this.leftGrip = this.rightGrip = null;
      this.L.nm_msg_send_text(this.agent, this.world, "grab start=false");
   }

   public boolean grabbed() {
      byte[] name = new byte[64];
      int[] slot = new int[1];
      int count = this.L.nm_agent_feedback_count(this.agent);

      for (int i = 0; i < count; i++) {
         this.L.nm_agent_feedback_get(this.agent, i, name, name.length, slot, null);
         if (slot[0] == 12 && NmSystem.cstr(name).contains("ArmGrab") && this.leftGrip != null) {
            this.ledgeCaught = true;
            this.readGripParts();
            return true;
         }
      }

      return false;
   }

   public double[] motionMc() {
      this.nm.check(this.L.nm_agent_get_part_velocity(this.agent, 0, this.velocity, null), "pelvis velocity");
      return new double[]{this.velocity[0], this.velocity[2], -this.velocity[1]};
   }

   public double verticalSpeed() {
      this.nm.check(this.L.nm_agent_get_part_velocity(this.agent, 0, this.velocity, null), "pelvis velocity");
      return this.velocity[2];
   }

   public void startBrace() {
      this.nm.check(this.L.nm_agent_task_brace(this.agent, this.world, "*"), "brace");
   }

   public void controlBrace(double[] center, double[] heading, double[] hit) {
      double[] p = this.toNm(center);
      double[] forward = this.dirToNm(heading);
      float x = (float)forward[0];
      float y = (float)forward[1];
      float[] matrix = new float[]{y, -x, 0.0F, x, y, 0.0F, 0.0F, 0.0F, 1.0F, (float)p[0], (float)p[1], (float)p[2]};
      this.nm.check(this.L.nm_agent_task_brace_control(this.agent, this.world, matrix, f(this.toNm(hit)), null), "brace control");
   }

   public void stopBrace() {
      this.L.nm_msg_send_text(this.agent, this.world, "braceForImpact start=false");
   }

   public double vehicleImpact(int agility) {
      float[] damage = new float[1];
      int[] box = new int[1];
      int hit = this.nm.check(this.L.nm_agent_car_hit(this.agent, this.world, (float)this.health, agility, 0, damage, box), "vehicle contact");
      return hit == 1 && box[0] == 0 ? damage[0] : 0.0;
   }

   public void startWalking() {
      this.L.nm_agent_task_balance(this.agent, this.world, "*", null);
   }

   private boolean walkingPosture;
   private boolean combatPosture;
   private int combatPostureTicks;

   public void setCombatPosture(boolean enabled) {
      if (!enabled && this.combatPosture) {
         this.combatPostureTicks=0;
         if(this.stairGait==null) {
            this.nm.check(this.L.nm_agent_hold(this.agent,"uk",0,0,0),"release combat spine support");
            this.nm.check(this.L.nm_agent_follow(this.agent,"uk",0),"release combat spine target");
            if(!this.walkingPosture && this.idleArmTicks==0)
               this.nm.check(this.L.nm_rig_incoming(this.rig,this.agent,null),"clear combat posture target");
         }
      }
      this.combatPosture=enabled;
   }
   private double walkingSpeed;
   private boolean navigationTurning;

   /** A deliberate turn is not a stalled walk: the host must wait for the feet to turn. */
   public boolean navigationTurning() { return this.navigationTurning; }

   private double navigationAlignment(double dx, double dz) {
      double[] forward = M.rot(Arrays.copyOfRange(this.bones[McRig.SPINE1], 3, 7), new double[]{0, -1, 0});
      return (forward[0] * dx - forward[1] * dz) / Math.max(1.0E-6, Math.hypot(forward[0], forward[1]));
   }

   public void walk(double dx, double dz, double speed) {
      this.walk(dx,dz,speed,dx,dz);
   }

   /** Travel and gaze are independent: ranged AI can backpedal without turning its back. */
   public void walk(double dx,double dz,double speed,double faceX,double faceZ) {
      double length = Math.hypot(dx, dz);
      double facingLength=Math.hypot(faceX,faceZ);
      if(facingLength<1e-6) {faceX=dx;faceZ=dz;facingLength=length;}
      if (length < 1.0E-6) {
         this.stopWalking();
      } else {
         // SDK playerctl uses NM forward (-sin(camera), cos(camera), 0); MC +Z maps to NM -Y.
         if (!this.walkingPosture) {
            this.nm.check(this.L.nm_agent_set_override(this.agent, "bodyBalance", "useBodyTurn", 0), "use coordinated navigation turning");
         }
         this.walkingPosture = true;
         faceX/=facingLength;faceZ/=facingLength;
         double beforeAlignment = navigationAlignment(faceX,faceZ);
         if (beforeAlignment < 0.7) this.navigationTurning = true;
         else if (beforeAlignment > 0.90) this.navigationTurning = false;
         this.turnWalkingPose(faceX,faceZ);
         // SDK forward is (-sin(camera), cos(camera)) in NM XY; MC (x,z) becomes (x,-z).
         float heading = (float)Math.atan2(-faceX, -faceZ);
         double alignment = navigationAlignment(faceX,faceZ);
         double effort = this.navigationTurning ? 0 : M.clamp((alignment - 0.7) / 0.3, 0, 1);
         double lateral=(-dx*faceZ+dz*faceX)/length;
         double forward=(dx*faceX+dz*faceZ)/length;
         // The balance controller cannot safely sprint backwards or sideways.
         // Preserve direction and gaze while limiting those gaits, not forward running.
         double gaitLimit=1.6+1.6*Math.max(0,forward)*Math.max(0,forward);
         speed=Math.min(speed,gaitLimit);
         double targetSpeed = speed * effort;
         this.walkingSpeed += M.clamp(targetSpeed - this.walkingSpeed, -0.16, 0.10);
         speed = this.navigationTurning ? 0 : this.walkingSpeed;
         this.nm.check(this.L.nm_agent_set_stick(this.agent, effort > 0.05 ? 1 : 0, (float)(lateral*effort), (float)(forward*effort), heading), "walking input");
         this.nm.check(this.L.nm_agent_get_com(this.agent, null, this.velocity), "walking velocity");
         double x = (speed * dx / length - this.velocity[0]) * 0.12;
         double y = (-speed * dz / length - this.velocity[1]) * 0.12;
         double scale = 0.12 / Math.max(0.12, Math.hypot(x, y));
         this.nm.check(this.L.nm_agent_add_velocity(this.agent, new float[]{(float)(x * scale), (float)(y * scale), 0.0F}), "walking acceleration");
      }
   }

   public void stopWalking() {
      this.walkingSpeed = 0;
      this.navigationTurning = false;
      if (this.walkingPosture) {
         this.walkingPosture = false;
         this.nm.check(this.L.nm_agent_set_override(this.agent, "bodyBalance", "useBodyTurn", 1), "restore reactive balance turning");
         this.nm.check(this.L.nm_agent_hold(this.agent, "ua", 0, 0, 0), "release walking arms");
         this.nm.check(this.L.nm_agent_follow(this.agent, "ua", 0), "release walking arm targets");
         this.nm.check(this.L.nm_agent_hold(this.agent, "un", 0, 0, 0), "release walking neck support");
         this.nm.check(this.L.nm_agent_follow(this.agent, "un", 0), "release walking neck posture");
         this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, null), "release walking posture target");
      }
      this.nm.check(this.L.nm_agent_set_stick(this.agent, 0, 0.0F, 0.0F, 0.0F), "stop walking input");
   }

   public int aim(double[] fromMc, double[] dirMc, double[] pointMcOut) {
      float[] p = new float[3];
      int part = this.L.nm_agent_aim_hit(this.agent, f(this.toNm(fromMc)), f(this.dirToNm(M.norm(dirMc))), p);
      double[] mc = this.toMc(new double[]{p[0], p[1], p[2]});
      System.arraycopy(mc, 0, pointMcOut, 0, 3);
      this.lastHit = (double[])mc.clone();
      return part;
   }

   public void attackSwing(double[] target, double[] direction, boolean lunge, boolean left) {
      this.releaseIdleArms();
      double[] aim = M.mul(this.toNm(target), 1.0 / this.nm.scale);
      this.nm
         .check(
            this.L
               .nm_msg_send_text(
                  this.agent,
                  this.world,
                  "pointArm start=true useLeftArm="
                     + left
                     + " armStiffness=12 armDamping=0.90 armStraightness=0.85 pointSwingLimit=1.3 target="
                     + aim[0]
                     + ","
                     + aim[1]
                     + ","
                     + aim[2]
               ),
            "swing the attacking arm"
         );
      if (lunge) {
         double[] right = new double[]{-direction[2], 0.0, direction[0]};
         double[] point = M.add(this.chestMc(), M.mul(right, left ? -0.14 : 0.14));
         double[] impulse = M.mul(direction, this.imp(10.0));
         this.nm.check(this.L.nm_agent_apply_push(this.agent, f(this.toNm(point)), f(this.dirToNm(impulse))), "shift weight into the strike");
      }
   }

   public void stopAttackSwing() {
      this.nm.check(this.L.nm_msg_send_text(this.agent, this.world, "pointArm start=false"), "release the attacking arm");
   }

   public int melee(double[] eyeMc, double[] lookMc, double impulseNs) {
      double[] at = new double[3];
      int part = this.aim(eyeMc, lookMc, at);
      double[] imp = M.mul(M.norm(lookMc), this.imp(impulseNs));
      this.L.nm_agent_task_melee_hit(this.agent, this.world, f(this.toNm(at)), f(this.dirToNm(imp)), f(this.toNm(eyeMc)), 0);
      return part;
   }

   public int shot(double[] fromMc, double[] velMc, double health, double pushNs) {
      return this.shot(fromMc, velMc, health, pushNs, false);
   }

   public boolean nearMiss(double[] fromMc, double[] directionMc) {
      if (this.phase == NmBody.Phase.DEAD || this.fallen()) {
         return false;
      }
      return this.L.nm_agent_near_miss(this.agent, this.world, f(this.toNm(fromMc)), f(this.dirToNm(M.norm(directionMc)))) == 1;
   }

   public int shot(double[] fromMc, double[] velMc, double health, double pushNs, boolean livingHost) {
      double[] at = new double[3];
      int part = this.aim(fromMc, velMc, at);
      double[] dir = M.norm(velMc);
      this.health = health;
      double minimumHealth = livingHost && !this.fallen() && this.headMc()[1] - this.hipsMc()[1] > 0.55 ? 150.0 : 50.0;
      float reactionHealth = (float)(this.phase != NmBody.Phase.DEAD && health > 0.0 ? Math.max(minimumHealth, health) : health);
      if (this.phase != NmBody.Phase.DEAD) {
         String set = this.isHeadOrNeck(part) ? "NO_NECK_REACH" : "*";
         this.L.nm_agent_task_shot(this.agent, this.world, set, part, f(this.toNm(at)), f(this.dirToNm(dir)), reactionHealth);
      }

      this.L.nm_agent_apply_push(this.agent, f(this.toNm(at)), f(this.dirToNm(M.mul(dir, this.imp(pushNs)))));
      return part;
   }

   private boolean isHeadOrNeck(int part) {
      return part == this.nm.map[McRig.HEAD_B] || part == this.nm.map[McRig.NECK];
   }

   private float reactionHealth(double health, boolean livingHost, double minimumStanding) {
      if (this.phase != NmBody.Phase.DEAD && !(health <= 0.0)) {
         boolean standing = !this.fallen() && this.headMc()[1] - this.hipsMc()[1] > 0.55;
         return (float)Math.max(livingHost && standing ? minimumStanding : 50.0, health);
      } else {
         return (float)Math.max(0.0, health);
      }
   }

   public int gunShot(double[] fromMc, double[] dirMc, double health, double pushNs, String set, double force, boolean livingHost) {
      double[] at = new double[3];
      int part = this.aim(fromMc, dirMc, at);
      double[] dir = M.norm(dirMc);
      this.health = health;
      if (this.phase != NmBody.Phase.DEAD) {
         float h = this.reactionHealth(health, livingHost, 120.0);
         String reactionSet = this.isHeadOrNeck(part) ? "NO_NECK_REACH" : set;
         float[] nAt = f(this.toNm(at));
         float[] nDir = f(this.dirToNm(dir));
         if (!shotForceMissing) {
            try {
               this.L.nm_agent_task_shot_force(this.agent, this.world, reactionSet, part, nAt, nDir, h, (float)Math.max(1.0, force));
            } catch (UnsatisfiedLinkError var18) {
               shotForceMissing = true;
            }
         }

         if (shotForceMissing) {
            this.L.nm_agent_task_shot(this.agent, this.world, reactionSet, part, nAt, nDir, h);
         }
      }

      this.L.nm_agent_apply_push(this.agent, f(this.toNm(at)), f(this.dirToNm(M.mul(dir, this.imp(pushNs)))));
      return part;
   }

   public int gunShotgun(List<double[]> pellets, double health, double pushNsPerPellet, String set, double force, boolean livingHost) {
      if (pellets.isEmpty()) {
         return 0;
      } else if (pellets.size() != 1 && !shotgunMissing && this.phase != NmBody.Phase.DEAD) {
         this.health = health;
         float[] hits = new float[pellets.size() * 7];
         double[] at = new double[3];
         boolean headOrNeckHit = false;

         for (int i = 0; i < pellets.size(); i++) {
            double[] p = pellets.get(i);
            double[] from = new double[]{p[0], p[1], p[2]};
            double[] dir = M.norm(new double[]{p[3], p[4], p[5]});
            int part = this.aim(from, dir, at);
            headOrNeckHit |= this.isHeadOrNeck(part);
            double[] nAt = this.toNm(at);
            double[] nDir = this.dirToNm(dir);
            int o = i * 7;
            hits[o] = part;

            for (int k = 0; k < 3; k++) {
               hits[o + 1 + k] = (float)nAt[k];
               hits[o + 4 + k] = (float)nDir[k];
            }
         }

         float h = this.reactionHealth(health, livingHost, 120.0);
         String reactionSet = headOrNeckHit ? "NO_NECK_REACH" : set;

         try {
            this.nm.check(this.L.nm_agent_task_shotgun(this.agent, this.world, reactionSet, hits, pellets.size(), h, (float)Math.max(1.0, force)), "shotgun blast");
         } catch (UnsatisfiedLinkError var21) {
            shotgunMissing = true;
            return this.gunShotgun(pellets, health, pushNsPerPellet, set, force, livingHost);
         }

         for (int i = 0; i < pellets.size(); i++) {
            int o = i * 7;
            float[] nAt = new float[]{hits[o + 1], hits[o + 2], hits[o + 3]};
            double[] dir = this.dirToMc(new double[]{hits[o + 4], hits[o + 5], hits[o + 6]});
            this.L.nm_agent_apply_push(this.agent, nAt, f(this.dirToNm(M.mul(dir, this.imp(pushNsPerPellet)))));
         }

         return pellets.size();
      } else {
         for (double[] p : pellets) {
            double[] from = new double[]{p[0], p[1], p[2]};
            double[] dir = new double[]{p[3], p[4], p[5]};
            if (this.phase != NmBody.Phase.DEAD && pellets.size() != 1) {
               double[] at = new double[3];
               this.aim(from, dir, at);
               this.L.nm_agent_apply_push(this.agent, f(this.toNm(at)), f(this.dirToNm(M.mul(M.norm(dir), this.imp(pushNsPerPellet)))));
            } else {
               this.gunShot(from, dir, health, pushNsPerPellet, set, force, livingHost);
            }
         }

         if (this.phase != NmBody.Phase.DEAD && pellets.size() > 1) {
            double[] px = pellets.get(pellets.size() - 1);
            this.gunShot(new double[]{px[0], px[1], px[2]}, new double[]{px[3], px[4], px[5]}, health, 0.0, set, force, livingHost);
         }

         return pellets.size();
      }
   }

   public void shove(double[] atMc, double[] impulseMc, double[] lookAtMc) {
      double[] at = atMc != null ? atMc : this.chestMc();
      this.L.nm_agent_apply_push(this.agent, f(this.toNm(at)), f(this.dirToNm(this.imp(impulseMc))));
      this.L.nm_agent_task_balance(this.agent, this.world, this.health < 140.0 ? "WEAK" : "*", lookAtMc != null ? f(this.toNm(lookAtMc)) : null);
   }

   public void explosion(double[] atMc, double radius, double speed) {
      this.L.nm_agent_task_explosion(this.agent, this.world, f(this.toNm(atMc)), (float)radius, (float)speed);
   }

   public double[] chestMc() {
      return this.toMc(new double[]{this.bones[3][0], this.bones[3][1], this.bones[3][2]});
   }

   public void die() {
      this.releaseIdleArms();
      if (this.leftGrip != null) {
         this.releaseGrab();
      }

      this.cancelNavigationLanding();
      this.cancelGetUp();
      this.health = 0.0;
      this.L.nm_agent_task_stop(this.agent);
      this.L.nm_msg_send_text(this.agent, this.world, "stopAllBehaviours");
      this.L.nm_agent_set_dead(this.agent, 1);
      this.L.nm_agent_task_relax(this.agent, -1.0F, -1.0F);
      this.phase = NmBody.Phase.DEAD;
   }

   public void startGetUp() {
      this.startGetUp(null, Float.NaN);
   }

   public void startGetUp(double[] feetMc) {
      this.startGetUp(feetMc, Float.NaN);
   }

   public void startGetUp(double[] feetMc, float facing) {
      this.releaseIdleArms();
      float[] head = new float[3];
      int[] faceUp = new int[1];
      this.L.nm_agent_get_lying(this.agent, head, faceUp);
      this.getupProne = faceUp[0] == 0;
      double fx = this.getupProne ? head[0] : -head[0];
      double fy = this.getupProne ? head[1] : -head[1];
      if (Math.hypot(fx, fy) < 0.001) {
         fx = 0.0;
         fy = -1.0;
      }

      this.getupYaw = Math.atan2(fx, -fy);
      this.getupHips = new double[]{this.bones[0][0], this.bones[0][1]};
      double low = 1.0E9;

      for (int j = 0; j < 18; j++) {
         low = Math.min(low, this.bones[j][2] - McRig.THICK[j]);
      }

      double[] feet = feetMc != null ? this.toNm(feetMc) : null;
      this.groundZ = feet != null ? feet[2] : low;
      this.rise = this.nm.clips != null ? this.nm.clips.start(this.bones, this.groundZ) : null;
      if (this.rise != null) {
         this.getupYaw = this.rise.yaw();
      }

      this.getupStandYaw = Float.isFinite(facing) ? facing : (float)(-Math.toDegrees(this.getupYaw));
      this.getupStand = feet != null ? McRig.bipedPose(new double[]{feet[0], feet[1], this.groundZ + 0.75}, this.getupStandYaw, 0.0, 0.0, 0.0) : null;
      this.getupFrom = this.bones;
      this.getupDuration = feetMc != null ? M.lerp(2.1, 1.8, this.healthRatio()) : this.getUpClipDuration();
      this.getupElapsed = 0.0;
      this.phase = NmBody.Phase.GETUP;
      this.L.nm_agent_task_stop(this.agent);
      this.L.nm_msg_send_text(this.agent, this.world, "stopAllBehaviours");
      this.L.nm_agent_keyframe(this.agent, "fb", 1);
   }

   public void cancelGetUp() {
      if (this.phase == NmBody.Phase.GETUP) {
         this.nm.check(this.L.nm_agent_keyframe(this.agent, "fb", 0), "release the get-up pose");
         this.nm.check(this.L.nm_rig_incoming(this.rig, this.agent, null), "clear the get-up target");
         this.phase = NmBody.Phase.ACTIVE;
         this.getupFrom = null;
         this.getupStand = null;
      }
   }

   public void finishGetUpAndBalance() {
      this.rebuildAndBalance(this.getUpFrame(this.getUpClipDuration()), null);
      this.phase = NmBody.Phase.ACTIVE;
      this.getupFrom = null;
      this.getupStand = null;
   }

   public void resumeWalking() {
      if (this.fallen()) {
         double[][] previous = new double[this.bones.length][];
         double[] movement = this.dirToNm(M.mul(this.motionMc(), 0.05F));

         for (int i = 0; i < this.bones.length; i++) {
            previous[i] = (double[])this.bones[i].clone();

            for (int axis = 0; axis < 3; axis++) {
               previous[i][axis] = previous[i][axis] - movement[axis];
            }
         }

         this.rebuildAndBalance(this.bones, previous);
      } else if (!this.balancing()) {
         this.startWalking();
      }
   }

   private void rebuildAndBalance(double[][] pose, double[][] previous) {
      this.L.nm_rig_destroy(this.rig);
      this.rig = null;
      this.L.nm_agent_destroy(this.agent);
      this.agent = null;
      this.createAgent(pose, previous);
      this.setStrength(this.strength);
      this.L.nm_agent_task_balance(this.agent, this.world, this.health < 140.0 ? "WEAK" : "*", null);
   }

   public void destroy() {
      if (this.rig != null) {
         this.L.nm_rig_destroy(this.rig);
         this.rig = null;
      }

      if (this.agent != null) {
         this.L.nm_agent_destroy(this.agent);
         this.agent = null;
      }

      if (this.world != null) {
         this.L.nm_world_destroy(this.world);
         this.world = null;
      }
   }

   public static enum Phase {
      ACTIVE,
      GETUP,
      DEAD;
   }
}

