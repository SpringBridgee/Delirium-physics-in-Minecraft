package dev.ragdoll.forge.body;

/** Deterministic, entity-independent combat clips. Angles are in model-space radians. */
public final class CombatMotion {
   public enum Action { SWORD, AXE, UNARMED, ZOMBIE_UNARMED, BOW, CROSSBOW_CHARGE, CROSSBOW_HOLD, RELEASE, BOW_RELEASE, READY, ZOMBIE_READY, CARRY, RANGED_CARRY, ADMIRE }
   public record Arm(float pitch, float yaw, float roll, float elbow) {}
   public record Frame(Arm main, Arm support) {}
   private CombatMotion() {}
   public static float meleeTicks(Action action) { return action==Action.AXE?12:(action==Action.UNARMED || action==Action.ZOMBIE_UNARMED)?8:10; }
   public static final float SHOT_TICKS=10;
   private static float ease(float t) { t=Math.max(0,Math.min(1,t)); return t*t*(3-2*t); }
   private static float lerp(float a,float b,float t) { return a+(b-a)*t; }
   private static Arm mix(Arm a,Arm b,float t) {
      t=ease(t); return new Arm(lerp(a.pitch,b.pitch,t),lerp(a.yaw,b.yaw,t),lerp(a.roll,b.roll,t),lerp(a.elbow,b.elbow,t));
   }
   public static Frame blend(Frame from,Frame to,float weight) {
      if (weight<=0) return from;
      if (weight>=1) return to;
      return new Frame(mix(from.main,to.main,weight),mix(from.support,to.support,weight));
   }

   public static Frame sample(Action action,float progress,float aimPitch,float aimYaw) {
      float t=Math.max(0,Math.min(1,progress));
      Arm rest=new Arm(-0.03f,0,0.02f,-0.08f), guard=rest;
      Arm ready=new Arm(-0.85f,0.10f,0.10f,-0.65f);
      Arm zombieReady=new Arm(-1.25f,0.08f,0.03f,-0.18f);
      return switch(action) {
         case READY -> new Frame(ready,rest);
         case ZOMBIE_READY -> new Frame(zombieReady,zombieReady);
         case CARRY -> new Frame(new Arm(-0.10f,-0.04f,0.03f,-0.14f),rest);
         case RANGED_CARRY -> new Frame(new Arm(-0.18f,-0.08f,0.03f,-0.24f),rest);
         case ADMIRE -> new Frame(rest,new Arm(-0.95f,0.35f,-0.1f,-0.55f));
         case ZOMBIE_UNARMED -> {
            // Both hands reach forward without crossing at the chest. Enter and
            // leave the matching two-handed pursuit pose.
            Arm wind=new Arm(-1.05f,0.10f,0.04f,-0.70f);
            Arm strike=new Arm(-1.50f,0.05f,0.02f,-0.08f);
            Arm follow=new Arm(-1.25f,0.08f,0.03f,-0.18f);
            Arm main=t<0.32f?mix(zombieReady,wind,t/0.32f):t<0.48f?mix(wind,strike,(t-0.32f)/0.16f)
               :t<0.62f?mix(strike,follow,(t-0.48f)/0.14f):mix(follow,zombieReady,(t-0.62f)/0.38f);
            Arm support=t<0.32f?mix(zombieReady,wind,t/0.32f):t<0.48f?mix(wind,strike,(t-0.32f)/0.16f)
               :t<0.62f?mix(strike,follow,(t-0.48f)/0.14f):mix(follow,zombieReady,(t-0.62f)/0.38f);
            yield new Frame(main,support);
         }
         case SWORD, AXE, UNARMED -> {
            boolean axe=action==Action.AXE, fist=action==Action.UNARMED;
            Arm wind=new Arm(fist?-1.1f:axe?-2.35f:-2.05f,fist?-0.38f:0.48f,fist?0:0.38f,fist?-1.4f:axe?-0.85f:-0.6f);
            Arm strike=new Arm(fist?-1.45f:-0.50f,fist?0.24f:-0.65f,fist?-0.12f:-0.28f,-0.08f);
            // Readable anticipation, quick contact, then a longer return to the same guard.
            Arm follow=new Arm(fist?-0.8f:-0.18f,fist?0.05f:-0.45f,-0.12f,-0.22f);
            Arm main=t<0.32f?mix(ready,wind,t/0.32f):t<0.48f?mix(wind,strike,(t-0.32f)/0.16f)
               :t<0.62f?mix(strike,follow,(t-0.48f)/0.14f):mix(follow,ready,(t-0.62f)/0.38f);
            Arm brace=new Arm(-0.28f,-0.12f,-0.05f,-0.4f);
            yield new Frame(main,t<0.32f?mix(guard,brace,t/0.32f):mix(brace,guard,(t-0.32f)/0.68f));
         }
         case BOW -> {
            float draw=ease(t);
            // The item hand holds the bow forward. The other hand draws the string
            // back toward the cheek rather than raising two nearly straight arms.
            // Shoulder lowers as the elbow folds: the wrist stays at aiming height.
            yield new Frame(new Arm(-1.5f+aimPitch,-0.45f+aimYaw,0,-0.04f),
               new Arm(lerp(-1.35f,-0.55f,draw)+aimPitch,-0.85f-aimYaw,0,lerp(-0.15f,-2.05f,draw)));
         }
         case CROSSBOW_CHARGE -> {
            // Keep the crossbow close and level while the free hand draws inward.
            // Opposing shoulder/elbow motion avoids sweeping the hand over the face.
            Arm grip=new Arm(-1.08f,-0.4f,0,-0.3f);
            Arm cradle=new Arm(-1.05f,-0.85f,0,-0.5f);
            Arm reach=new Arm(-1.3f,-1.05f,0,-0.12f);
            Arm pull=new Arm(-0.72f,-0.95f,0,-1.3f);
            Arm support=t<0.18f?mix(cradle,reach,t/0.18f)
               :t<0.66f?mix(reach,pull,(t-0.18f)/0.48f)
               :t<0.82f?pull:mix(pull,cradle,(t-0.82f)/0.18f);
            Frame loading=new Frame(grip,support);
            // Finish in exactly the aimed hold, including pitch/yaw: no last-frame
            // shoulder jump or offhand snap when the charged item changes state.
            Frame hold=sample(Action.CROSSBOW_HOLD,1,aimPitch,aimYaw);
            yield t<=0.82f?loading:blend(loading,hold,(t-0.82f)/0.18f);
         }
         case CROSSBOW_HOLD -> new Frame(new Arm(-1.38f+aimPitch,-0.24f+aimYaw,0,-0.2f),
            new Arm(-1.3f+aimPitch,-0.55f-aimYaw,0,-0.35f));
         case RELEASE, BOW_RELEASE -> {
            float recoil=t<0.18f?ease(t/0.18f):1-ease((t-0.18f)/0.82f);
            Frame hold=sample(action==Action.BOW_RELEASE?Action.BOW:Action.CROSSBOW_HOLD,1,aimPitch,aimYaw);
            boolean bow=action==Action.BOW_RELEASE;
            yield new Frame(new Arm(hold.main.pitch-recoil*(bow?0.1f:0.22f),hold.main.yaw,0,hold.main.elbow-recoil*(bow?0.08f:0.25f)),
               new Arm(hold.support.pitch-recoil*0.06f,hold.support.yaw+recoil*(bow?-0.12f:0),0,hold.support.elbow+recoil*(bow?0.28f:-0.12f)));
         }
      };
   }
}
