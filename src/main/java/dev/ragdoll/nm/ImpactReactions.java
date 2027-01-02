package dev.ragdoll.nm;

import dev.ragdoll.pose.M;

/** Short reactions to an impulse already resolved by the physics solver. */
public enum ImpactReactions {
    STUMBLE(8), WALL(7), LOW_WALL(9);

    public final int ticks;

    ImpactReactions(int ticks) {
        this.ticks = ticks;
    }

    public static ImpactReactions stumble(NmBody body) {
        // Let the arms brace and the hips brake the spin. The host owns head tracking
        // and stops this before the SDK's stagger timeout would force a catchFall.
        return STUMBLE.start(body, "stumble start=true useHeadLook=false leanTowards=0"
                + " dampPelvis=0.2 staggerTime=1.5 dropVal=0.48 different=true");
    }

    /** Both coordinates are in the host world. The SDK text interface expects unscaled local metres. */
    public static ImpactReactions wall(NmBody body, NmBody.StaticImpact hit, double top) {
        double[] point = hit.point().clone();
        double[] normal = M.norm(new double[]{hit.normal()[0], 0, hit.normal()[2]});
        double[] hips = body.hipsMc();
        double scale = body.impactScale();
        if (top - hips[1] <= .50 * scale && hit.approachSpeed() >= 4.5) {
            point[1] = top;
            if (M.len(M.sub(hips, point)) < .90 * scale) {
                double[] edge = body.dirToNm(new double[]{-normal[2], 0, normal[0]});
                // The collision supplies the momentum. Only pose the limbs around the edge.
                return LOW_WALL.start(body, "fallOverWall start=true useSpecifiedPoint=true"
                        + " fallOverPoint=" + vector(M.mul(body.toNm(point), 1 / scale))
                        + " fallOverEdge=" + vector(edge)
                        + " maxDistanceFromPelToHitPoint=0.95 magOfForce=0 bodyTwist=0");
            }
            point[1] = hit.point()[1];
        }
        double[] at = M.mul(body.toNm(point), 1 / scale);
        // A zero position tells the SDK to invent a hip-high wall and push towards it.
        if (M.len(at) < 1e-5) return null;
        return WALL.start(body, "balancerCollisionsReaction start=true objectBehindVictimPos=" + vector(at)
                + " objectBehindVictimNormal=" + vector(body.dirToNm(normal))
                + " impactExagTime=0 glanceSpinMag=0.06 impactLegStiffReduction=0.12 reactTime=0.12");
    }

    private static String vector(double[] v) {
        return v[0] + "," + v[1] + "," + v[2];
    }

    private ImpactReactions start(NmBody body, String message) {
        body.stopPartial();
        body.impactMessage(message);
        // Permit adaptive arm windmilling only during this contact. Automatic
        // wall grabs and ledge detection would compete with explicit hand targets.
        body.impactReactions(NmLib.NM_XR_WINDMILL);
        return this;
    }

    /** Must run before handing the arms to another action. */
    public void stop(NmBody body) {
        body.impactReactions(0);
        if (body.phase != NmBody.Phase.ACTIVE || body.partialActive() || body.taskRunning()) return;
        // fallOverWall has no standalone stop. Stopping balancerCollisionsReaction alone
        // may queue catchFall on the next step. Clear that queue while we own the body.
        if (body.fallen()) {
            body.impactMessage("stopAllBehaviours");
            body.catchFall();
        } else {
            body.startWalking();
        }
    }
}
