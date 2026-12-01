package dev.ragdoll.forge.body;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BabyHitGeometryTest {
    @Test void headAndLimbsUseTheirOwnScaledBounds() {
        double[] state=new double[70];
        for(int part=0;part<10;part++) { state[part*7]=part*10; state[part*7+6]=1; }
        for(int part=0;part<10;part++) {
            double scale=BipedSize.BABY.part(part);
            double[] min=Skeleton.LMIN[part], max=Skeleton.LMAX[part];
            double y=(min[1]+max[1])*0.5*scale, z=(min[2]+max[2])*0.5*scale;
            var hit=Wounds.entry(state,new double[]{part*10+min[0]*scale-1,y,z},new double[]{1,0,0},2,BipedSize.BABY);
            assertNotNull(hit); assertEquals(part,hit.part());
            assertEquals(part*10+min[0]*scale,hit.world()[0],1e-6);
            double outside=max[2]*scale+0.01;
            assertNull(Wounds.entry(state,new double[]{part*10+min[0]*scale-1,y,outside},new double[]{1,0,0},2,BipedSize.BABY));
        }
        var bounds=BodyIO.bounds(state,BipedSize.BABY);
        for(int part=0;part<10;part++) for(double[] vertex:Skeleton.BIND[part]) {
            double scale=BipedSize.BABY.part(part);
            assertTrue(vertex[1]*scale>=bounds.minY-1e-9 && vertex[1]*scale<=bounds.maxY+1e-9);
        }
    }
}
