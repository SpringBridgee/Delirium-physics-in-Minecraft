package dev.ragdoll.forge.client;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GravityGunModelTest {
    @Test void copperProngsPointForwardInBothHands() throws Exception {
        try (var stream = getClass().getResourceAsStream("/assets/activeragdoll/models/item/gravity_gun.json")) {
            assertNotNull(stream);
            var model = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var display = model.getAsJsonObject("display");
            for (String view : new String[]{"firstperson", "thirdperson"}) {
                for (boolean left : new boolean[]{false, true}) {
                    var key = view + (left ? "_lefthand" : "_righthand");
                    var rotation = display.getAsJsonObject(key).getAsJsonArray("rotation");
                    // The fork is at +X, the grip at -X. ItemTransform mirrors yaw and roll on the left.
                    float rad = (float) Math.PI / 180;
                    float mirror = left ? -rad : rad;
                    var q = new Quaternionf().rotationXYZ(rotation.get(0).getAsFloat() * rad,
                            rotation.get(1).getAsFloat() * mirror, rotation.get(2).getAsFloat() * mirror);
                    var muzzle = new Vector3f(1, 0, 0).rotate(q);
                    assertTrue(muzzle.z < -.85f, key + " points back at the holder");
                    if (view.equals("firstperson")) assertTrue(left ? muzzle.x > 0 : muzzle.x < 0, key);
                }
            }
        }
    }
}
