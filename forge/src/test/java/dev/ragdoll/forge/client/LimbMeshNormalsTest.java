package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LimbMeshNormalsTest {
   private static final class Capture implements VertexConsumer {
      final List<float[]> normals = new ArrayList<>();
      final List<float[]> positions = new ArrayList<>();
      final List<float[]> uvs = new ArrayList<>();

      @Override public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v,
                                   int overlay, int light, float nx, float ny, float nz) {
         positions.add(new float[]{x, y, z});
         normals.add(new float[]{nx, ny, nz});
         uvs.add(new float[]{u, v});
      }
      @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
      @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
      @Override public VertexConsumer uv(float u, float v) { return this; }
      @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
      @Override public VertexConsumer uv2(int u, int v) { return this; }
      @Override public VertexConsumer normal(float x, float y, float z) { return this; }
      @Override public void endVertex() {}
      @Override public void defaultColor(int r, int g, int b, int a) {}
      @Override public void unsetDefaultColor() {}
   }

   private static PoseSource pose(double bend) {
      return (part, delta, position, rotation) -> {
         double[] q = {0, 1, 0, 0};
         double[] t = {0, 1.5, 0};
         if (part == Skeleton.R_LARM || part == Skeleton.L_LARM || part == Skeleton.R_SHIN || part == Skeleton.L_SHIN) {
            double[] joint = part == Skeleton.R_SHIN ? new double[]{-1.9, 18, 0}
               : part == Skeleton.L_SHIN ? new double[]{1.9, 18, 0}
               : part == Skeleton.R_LARM ? new double[]{-6, 6, 0} : new double[]{6, 6, 0};
            double[] local = {-joint[0] / 16, -joint[1] / 16, joint[2] / 16};
            double[] rotated = M.qMul(q, M.qAxisAngle(new double[]{1, 0, 0}, -bend));
            t = M.sub(M.add(t, M.rot(q, local)), M.rot(rotated, local));
            q = rotated;
         }
         System.arraycopy(t, 0, position, 0, 3);
         rotation.set((float)q[0], (float)q[1], (float)q[2], (float)q[3]);
      };
   }

   @Test
   void indexedLayersFollowDecalSkinningAcrossPosesAndSizes() {
      // An unbent adult has a known inverse transform from world space to model pixels.
      // Compare every emitted corner to the independent point sampler used by wound decals.
      Capture rest = layers(pose(0));
      int vertices = 42 * 4;
      assertEquals(12 * vertices, rest.positions.size());
      for (double angle : new double[]{.01, 1.5, 2.95, .62}) {
         for (var size : BipedSize.values()) {
            var bent = PoseSource.sized(pose(angle), size);
            Capture frame = layers(bent);
            assertEquals(rest.positions.size(), frame.positions.size());
            for (int i = 0; i < frame.positions.size(); i++) {
               var p = rest.positions.get(i);
               var ref = LimbMesh.skinPoint(bent, i / vertices % 4, p[0] * 16, (1.5 - p[1]) * 16, -p[2] * 16);
               assertArrayEquals(rest.uvs.get(i), frame.uvs.get(i));
               for (int axis = 0; axis < 3; axis++)
                  assertEquals(ref[axis], frame.positions.get(i)[axis], 2e-6);
            }
         }
      }
   }

   private static Capture layers(PoseSource pose) {
      var stack = new PoseStack();
      var out = new Capture();
      LimbMesh.draw(pose, 0, 0, 0, 0, stack, out, 0, 0);
      LimbMesh.drawOuter(pose, 0, 0, 0, 0, stack, out, 0, 0, false);
      LimbMesh.drawArmor(pose, 0, 0, 0, 0, stack, out, 0, 0, true, false, 1, 1, 1);
      LimbMesh.drawArmor(pose, 0, 0, 0, 0, stack, out, 0, 0, false, true, 1, 1, 1);
      return out;
   }

   @Test
   void piglinUsesSeparateLeftLimbTextureRegions() {
      Capture capture = new Capture();
      LimbMesh.drawAsymmetric(pose(0), 0, 0, 0, 0, new PoseStack(), capture, 0, 0);
      boolean leftArm=false, leftLeg=false;
      for (float[] uv : capture.uvs) {
         if (uv[1] > 0.75f && uv[0] >= 0.5f) leftArm=true;
         if (uv[1] > 0.75f && uv[0] >= 0.25f && uv[0] < 0.5f) leftLeg=true;
         if (uv[0]<0 || uv[0]>1 || uv[1]<0 || uv[1]>1) throw new AssertionError("piglin UV outside texture");
      }
      if (!leftArm || !leftLeg) throw new AssertionError("piglin left limbs duplicate right-hand texture");
   }

   @Test
   void skeletonUsesTwoPixelLimbsAnd32PixelTextureHeight() {
      Capture capture = new Capture();
      LimbMesh.draw(pose(0), 0, 0, 0, 0, new PoseStack(), capture, 0, 0,true);
      float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
      float minV = Float.POSITIVE_INFINITY, maxV = Float.NEGATIVE_INFINITY, maxU = 0;
      for (float[] p : capture.positions) { minZ=Math.min(minZ,p[2]); maxZ=Math.max(maxZ,p[2]); }
      for (float[] uv : capture.uvs) { minV=Math.min(minV,uv[1]); maxV=Math.max(maxV,uv[1]); maxU=Math.max(maxU,uv[0]); }
      if (Math.abs(maxZ-minZ-2f/16)>1e-6) throw new AssertionError("skeleton limb is not two pixels deep");
      if (Math.abs(minV-16f/32)>1e-6 || Math.abs(maxV-30f/32)>1e-6 || Math.abs(maxU-48f/64)>1e-6)
         throw new AssertionError("skeleton limb UVs use the wrong texture layout");
   }

   @Test
   void bentSkinNormalsChangeContinuously() {
      List<float[]> previous = null;
      for (int step = 0; step <= 30; step++) {
         Capture capture = new Capture();
         LimbMesh.draw(pose(step * Math.PI / 30), 0, 0, 0, 0, new PoseStack(), capture, 0, 0);
         if (previous != null && previous.size() != capture.normals.size()) {
            throw new AssertionError("mesh topology changed while bending");
         }
         for (int i = 0; i < capture.normals.size(); i++) {
            float[] n = capture.normals.get(i);
            double length = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (!Double.isFinite(length) || Math.abs(length - 1) > 0.01) {
               throw new AssertionError("invalid skin normal at bend step " + step);
            }
            if (previous != null) {
               float[] before = previous.get(i);
               double dot = n[0] * before[0] + n[1] * before[1] + n[2] * before[2];
               if (dot < 0.8) throw new AssertionError("skin normal flipped at bend step " + step);
            }
         }
         previous = capture.normals;
      }
   }

   @Test
   void skinOuterUsesTheVanillaSecondLayerUvRegion() {
      Capture capture = new Capture();
      LimbMesh.drawOuter(pose(0), 0, 0, 0, 0, new PoseStack(), capture, 0, 0,false);
      if (capture.uvs.isEmpty()) throw new AssertionError("skin outer mesh emitted no vertices");
      float minU = Float.POSITIVE_INFINITY, maxU = Float.NEGATIVE_INFINITY;
      float minV = Float.POSITIVE_INFINITY, maxV = Float.NEGATIVE_INFINITY;
      for (float[] uv : capture.uvs) {
         minU = Math.min(minU, uv[0]);
         maxU = Math.max(maxU, uv[0]);
         minV = Math.min(minV, uv[1]);
         maxV = Math.max(maxV, uv[1]);
      }
      if (Math.abs(minU) > 1.0e-6 || Math.abs(maxU - 56.0 / 64.0) > 1.0e-6
         || Math.abs(minV - 0.5) > 1.0e-6 || Math.abs(maxV - 0.75) > 1.0e-6) {
         throw new AssertionError("skin outer UVs do not address the vanilla outer-layer limb regions: "
            + minU + ".." + maxU + ", " + minV + ".." + maxV);
      }
      if (capture.uvs.size() <= 4 * 6 * 4) {
         throw new AssertionError("outer sleeves and trouser legs were not divided into bendable rings");
      }
   }
}
