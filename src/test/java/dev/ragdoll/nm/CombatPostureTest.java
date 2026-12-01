package dev.ragdoll.nm;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CombatPostureTest {
 @Test void ordinaryPhysicalWalkingKeepsHeadAboveHips() {
  NmBody body=NmBodyTest.stand(0);
  try {NmBodyTest.run(body,25,0);body.startWalking();
   for(int i=0;i<40;i++){body.walk(0,1,1.35);body.tick(false);assertTrue(body.finite());assertFalse(body.fallen());}
   assertTrue(body.headMc()[1]-body.hipsMc()[1]>.55);
  }finally{body.destroy();}
 }
}
