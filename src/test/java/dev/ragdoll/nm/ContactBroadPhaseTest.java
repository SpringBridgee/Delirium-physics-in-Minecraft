package dev.ragdoll.nm;

import dev.ragdoll.pose.V3;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContactBroadPhaseTest {
   @Test void aggregateBoundsNeverRejectAnySweptLimbOverlap() {
      Random random=new Random(427);
      for(int trial=0;trial<500;trial++) {
         BodyContacts.Part[][] sets=new BodyContacts.Part[2][10];
         for(var set:sets) for(int i=0;i<set.length;i++) {
            set[i]=new BodyContacts.Part(i,
               new V3(random.nextDouble()*5,random.nextDouble()*3,random.nextDouble()*5),
               new V3(random.nextDouble()-.5,random.nextDouble()-.5,random.nextDouble()-.5),
               new V3(random.nextDouble()*40-20,random.nextDouble()*40-20,random.nextDouble()*40-20),
               new V3(random.nextDouble()*10,random.nextDouble()*10,random.nextDouble()*10),
               new NmSystem.PartShape(.12,.3,1,1));
         }
         boolean aggregate=BodyContacts.sweptBounds(sets[0]).intersects(BodyContacts.sweptBounds(sets[1]));
         for(var a:sets[0]) for(var b:sets[1]) if(a.bounds.intersects(b.bounds))
            assertTrue(aggregate,"broad phase discarded a possible fast-moving limb contact");
      }
   }
}
