package dev.ragdoll.entity;

import org.joml.Quaternionf;

public interface PoseSource {
   void lerpPart(int var1, float var2, double[] var3, Quaternionf var4);
}
