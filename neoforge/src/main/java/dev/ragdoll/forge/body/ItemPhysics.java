package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CorpseEquipmentOptions;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import dev.ragdoll.forge.net.Net;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keeps the collectible entity and renderer attached to the host solver's rigid pose. */
public final class ItemPhysics {
    private ItemPhysics() {}

    public interface Access {
        State activeragdoll$itemPhysics();
    }

    // Parts are expressed as fractions of the model envelope: center, full width and edge radius.
    public record Part(float x, float y, float z, float width, float length, float depth, float radius) {}

    public record Shape(float x, float y, float z, float mass, List<Part> parts) {
        Shape scaled(float scale) {
            return new Shape(x * scale, y * scale, z * scale, mass * scale * scale * scale, parts);
        }

        float[] nativeParts() {
            float[] result = new float[parts.size() * 7];
            int i = 0;
            for (Part part : parts) {
                result[i++] = x * part.x;
                result[i++] = y * part.y;
                result[i++] = z * part.z;
                result[i++] = x * part.width * .5f;
                result[i++] = y * part.length * .5f;
                result[i++] = z * part.depth * .5f;
                result[i++] = part.radius < 0 ? -1 : part.radius * Math.min(x, Math.min(y, z));
            }
            return result;
        }
    }

    private static final List<Part> BOX = List.of(new Part(0, 0, 0, 1, 1, 1, .05f));
    private static final Shape CUBE = new Shape(.375f, .375f, .375f, .65f, BOX);
    private static final Shape FLAT = new Shape(.49f, .49f, .06f, .18f, BOX);
    private static final Shape TOOL = new Shape(.38f, .84f, .08f, 1.0f, List.of(
            new Part(0, -.05f, 0, .24f, .88f, .85f, .06f),
            new Part(.12f, .28f, 0, .65f, .24f, 1f, .06f)));
    private static final Shape SWORD = new Shape(.38f, .84f, .08f, 1.2f, List.of(
            new Part(0, .12f, 0, .24f, .70f, .70f, .06f),
            new Part(0, -.21f, .004f, 1f, .09f, 1f, .06f),
            new Part(0, -.36f, 0, .24f, .26f, .85f, -1)));
    private static final Shape SHIELD = new Shape(.75f, 1.15f, .14f, 3.5f, List.of(
            new Part(0, 0, -.08f, 1f, 1f, .55f, .05f),
            new Part(0, 0, .25f, .22f, .36f, .45f, .06f)));
    // Canonical gun frame: X = width, Y = barrel(-)/stock(+), Z = grip(-)/scope(+).
    // Receiver, stock and grip share flat side faces so rifles come to rest cleanly without rocking.
    private static final List<Part> RIFLE_PARTS = List.of(
            new Part(0, -.24f, .06f, .42f, .52f, .36f, -1),
            new Part(0, .04f, .04f, .55f, .34f, .45f, .05f),
            new Part(0, .34f, -.12f, .55f, .32f, .68f, .05f),
            new Part(0, -.04f, -.24f, .48f, .22f, .52f, .05f),
            new Part(0, .06f, .32f, .46f, .24f, .28f, .05f));
    private static final Shape GUN = new Shape(.29f, 1.02f, .24f, 3.4f, RIFLE_PARTS);
    private static final Shape PISTOL = new Shape(.24f, .51f, .26f, .95f, List.of(
            new Part(0, -.08f, .18f, .72f, .84f, .52f, .06f),
            new Part(0, .24f, -.22f, .74f, .38f, .56f, .06f)));
    private static final Shape SMG = new Shape(.27f, .79f, .22f, 2.5f, RIFLE_PARTS);
    private static final Shape LONG_GUN = new Shape(.32f, 1.23f, .26f, 5.0f, RIFLE_PARTS);
    private static final ResourceLocation TACZ_GUN = ResourceLocation.fromNamespaceAndPath("tacz", "modern_kinetic_gun");

    // Only the integrated server and its own renderer share this bounded cache.
    // Dedicated servers use canonical shapes regardless of connected players' resource packs.
    private static final int MAX_PROFILES = 256;
    private static final Map<String, Shape> PROFILES = Collections.synchronizedMap(new LinkedHashMap<>(64, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Shape> eldest) {
            return size() > MAX_PROFILES;
        }
    });

    public static void clearProfiles() {
        PROFILES.clear();
    }

    public static boolean enabled(ItemEntity item) {
        return item instanceof DroppedWeaponEntity
                || CorpseEquipmentOptions.physicalDrops() == CorpseEquipmentOptions.PhysicalDrops.ALL;
    }

    public static State state(ItemEntity item) {
        return ((Access) item).activeragdoll$itemPhysics();
    }

    public static String shapeKey(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String base = id == null ? "unknown" : id.toString();
        if (isTaczGun(stack)) {
            // Use persistent custom data. Component type / registry holder hashes differ across JVMs.
            var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (data != null) base += "#" + Integer.toHexString(data.copyTag().hashCode());
        }
        return base.length() <= 160 ? base : base.substring(0, 160);
    }

    public static boolean hasLocalProfile(String key) {
        return PROFILES.get(key) != null;
    }

    public static void registerLocalProfile(String key, float x, float y, float z, List<Part> parts) {
        if (key == null || key.isEmpty() || key.length() > 160 || parts == null || parts.isEmpty() || parts.size() > 10) return;
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        float cx = Mth.clamp(x, .04f, 1.8f);
        float cy = Mth.clamp(y, .04f, 1.8f);
        float cz = Mth.clamp(z, .04f, 1.8f);
        List<Part> clean = new ArrayList<>(parts.size());
        for (Part p : parts) {
            if (p == null || !Float.isFinite(p.x()) || !Float.isFinite(p.y()) || !Float.isFinite(p.z())
                    || !Float.isFinite(p.width()) || !Float.isFinite(p.length()) || !Float.isFinite(p.depth())
                    || !Float.isFinite(p.radius())) return;
            float w = Mth.clamp(p.width(), .05f, 1f);
            float l = Mth.clamp(p.length(), .05f, 1f);
            float d = Mth.clamp(p.depth(), .05f, 1f);
            float px = Mth.clamp(p.x(), -.5f + w * .5f, .5f - w * .5f);
            float py = Mth.clamp(p.y(), -.5f + l * .5f, .5f - l * .5f);
            float pz = Mth.clamp(p.z(), -.5f + d * .5f, .5f - d * .5f);
            float r = p.radius() < 0 ? -1f : Mth.clamp(p.radius(), .01f, .25f);
            clean.add(new Part(px, py, pz, w, l, d, r));
        }
        PROFILES.put(key, new Shape(cx, cy, cz, 1f, List.copyOf(clean)));
    }

    private static Shape defaultShape(ItemStack stack) {
        if (isTaczGun(stack)) {
            return switch (Tacz.itemGunType(stack)) {
                case "pistol" -> PISTOL;
                case "smg" -> SMG;
                case "sniper", "shotgun", "rpg" -> LONG_GUN;
                default -> GUN;
            };
        }
        if (stack.is(Items.SHIELD) || stack.getItem() instanceof ShieldItem) return SHIELD;
        if (stack.getItem() instanceof BlockItem) return CUBE;
        if (stack.getItem() instanceof SwordItem) return SWORD;
        if (stack.getItem() instanceof TieredItem || stack.getItem() instanceof BowItem
                || stack.getItem() instanceof CrossbowItem || stack.getItem() instanceof FishingRodItem
                || LimbInjuries.needsBothHands(stack) || stack.is(Items.TRIDENT)) return TOOL;
        return FLAT;
    }

    static Shape shape(ItemEntity item) {
        var stack = item.getItem();
        Shape fallback = defaultShape(stack);
        boolean dedicated = item.level() instanceof ServerLevel level && level.getServer().isDedicatedServer();
        Shape profile = dedicated || PROFILES.isEmpty() ? null : PROFILES.get(shapeKey(stack));
        Shape base = profile == null ? fallback : new Shape(profile.x(), profile.y(), profile.z(), fallback.mass(), profile.parts());
        return item instanceof DroppedWeaponEntity drop ? base.scaled(drop.handScale()) : base;
    }

    public static boolean isTaczGun(ItemStack stack) {
        return TACZ_GUN.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public static boolean hasActiveClientPose(ItemEntity item) {
        State state = state(item);
        return state != null && state.active();
    }

    public static void sendTo(ItemEntity item, ServerPlayer player) {
        State state = state(item);
        if (state != null && state.world != null && state.current != null
                && player.connection != null && player.connection.getConnection().channel() != null
                && player.connection.hasChannel(Net.ItemPose.TYPE)) {
            Net.toPlayer(player, new Net.ItemPose(item.getId(), state.current.position, state.current.rotation,
                    state.velocity, state.spin, state.sleeping));
        }
    }

    record Pose(Vec3 position, Quaternionf rotation) {}

    public record PoseSnapshot(Vec3 position, Quaternionf rotation, Vec3 velocity, Vector3f angular, boolean sleeping) {}

    public static final class State {
        private static final String SAVE_KEY = "ActiveRagdollItemRotation";
        private static final String SPIN_KEY = "ActiveRagdollItemSpin";
        private Shape shape;
        private Pose current, previous;
        private final ArrayDeque<PoseSnapshot> queue = new ArrayDeque<>(4);
        private Quaternionf initialRotation;
        private Vector3f spin = new Vector3f();
        private Vec3 velocity = Vec3.ZERO, beforeVanilla = Vec3.ZERO, stepPrevVelocity = Vec3.ZERO;
        private boolean sleeping, sentSleeping, initializedClient, stepExternalImpulse, wasSubmerged;
        private float stepSubmerged, stepBuoyancy;
        private int publishedTicks, extrapolatedTicks, lastImpactSoundTick = -10, bounceSounds, ignoreMoverTicks;
        private UUID ignoreMoverPlayer;
        DropWorld world;

        boolean ignoringMovers() { return ignoreMoverPlayer != null && ignoreMoverTicks > 0; }
        UUID ignoredMoverPlayer() { return ignoreMoverPlayer; }

        boolean updateMoverIgnore(ServerLevel level, AABB itemBounds) {
            if (ignoreMoverPlayer == null || ignoreMoverTicks <= 0) {
                ignoreMoverPlayer = null;
                return false;
            }
            ignoreMoverTicks--;
            var entity = level.getEntity(ignoreMoverPlayer);
            if (!(entity instanceof ServerPlayer player) || !player.isAlive()
                    || !player.getBoundingBox().inflate(0.18).intersects(itemBounds)) {
                ignoreMoverPlayer = null;
                ignoreMoverTicks = 0;
                return false;
            }
            return true;
        }

        void prepareStepTelemetry(Vec3 prevVel, boolean externalImpulse, float submerged, float buoyancy) {
            stepPrevVelocity = prevVel;
            stepExternalImpulse = externalImpulse;
            stepSubmerged = submerged;
            stepBuoyancy = buoyancy;
        }

        void emitStepSounds(ServerLevel level, ItemEntity item, Vec3 center, Vec3 newLinear, boolean resting) {
            Vec3 prevMs = stepPrevVelocity.scale(20);
            Vec3 newMs = newLinear.scale(20);
            if (!wasSubmerged && stepSubmerged > 0.15f && prevMs.y < -1.1) {
                PhysicsSounds.itemSplash(level, center, -prevMs.y);
            }
            wasSubmerged = stepSubmerged > 0.15f;
            if (stepExternalImpulse) return;
            double gravityY = -9.81 * Mth.clamp(1.0 - stepBuoyancy, -2.0, 2.0);
            Vec3 expectedMs = prevMs.add(0, gravityY * 0.05, 0);
            Vec3 dv = newMs.subtract(expectedMs);
            double impactSpeed = dv.length();
            if (stepSubmerged <= 0.05f && Math.abs(newMs.y) > 1.4 && impactSpeed < 0.7) {
                bounceSounds = 0;
            }
            if (resting || impactSpeed < 1.35) return;
            int tick = item.tickCount;
            if (tick - lastImpactSoundTick < 4) return;
            if (bounceSounds >= 3 && impactSpeed < 3.8) return;
            PhysicsSounds.itemImpact(level, item, shape, center, dv, impactSpeed);
            lastImpactSoundTick = tick;
            bounceSounds = impactSpeed >= 3.8 ? 1 : bounceSounds + 1;
        }

        public Shape shape() { return shape; }
        boolean sleeping() { return sleeping; }
        Vec3 velocity() { return velocity; }
        public boolean active() { return world != null || current != null; }
        public Quaternionf orientation(float delta) { return previous.rotation.slerp(current.rotation, delta, new Quaternionf()); }
        public Vec3 center(float delta) { return previous.position.lerp(current.position, delta); }

        double rayTime(ItemEntity item, Vec3 from, Vec3 to) {
            if (world != null) return world.rayTime(item, from, to);
            if (current == null) return Double.POSITIVE_INFINITY;
            return ItemVolume.rayTime(shape, current.position, current.rotation, from, to);
        }

        public void initializePose(Quaternionf orientation, Vector3f angularVelocity) {
            if (orientation != null && orientation.isFinite() && orientation.lengthSquared() > 0.5f) {
                initialRotation = new Quaternionf(orientation).normalize();
            }
            if (angularVelocity != null && angularVelocity.isFinite()) {
                spin.set(angularVelocity);
            }
        }

        public void receiveSnapshot(ItemEntity item, Vec3 center, Quaternionf rotation, Vec3 movement, Vector3f angular, boolean rest) {
            if (!Double.isFinite(center.x + center.y + center.z) || !rotation.isFinite() || rotation.lengthSquared() < 0.5f) return;
            if (shape == null && item != null) shape = ItemPhysics.shape(item);
            Quaternionf cleanRot = new Quaternionf(rotation).normalize();
            Vec3 cleanVel = Double.isFinite(movement.x + movement.y + movement.z) ? movement : Vec3.ZERO;
            Vector3f cleanSpin = angular.isFinite() ? new Vector3f(angular) : new Vector3f();
            if (!initializedClient && current == null) {
                current = previous = new Pose(center, cleanRot);
                velocity = cleanVel;
                spin.set(cleanSpin);
                sleeping = rest;
                initializedClient = true;
                extrapolatedTicks = 0;
                queue.clear();
                return;
            }
            initializedClient = true;
            if (queue.size() >= 3) queue.removeFirst();
            queue.addLast(new PoseSnapshot(center, cleanRot, cleanVel, cleanSpin, rest));
        }

        public void ensureProvisionalClientPose(ItemEntity item) {
            if (!item.level().isClientSide() || current != null) return;
            if (shape == null) shape = ItemPhysics.shape(item);
            var buffered = dev.ragdoll.forge.client.ClientNet.consumePendingItemPose(item.getId());
            if (buffered != null) {
                receiveSnapshot(item, buffered.center(), buffered.orientation(), buffered.velocity(),
                        buffered.angular(), buffered.sleeping());
                return;
            }
            Quaternionf init = item instanceof DroppedWeaponEntity drop ? drop.initialOrientation() : null;
            if (init == null) init = initialRotation;
            if (init == null) init = throwOrientation(item, item.getDeltaMovement(), shape);
            Vec3 pos = item.position();
            current = previous = new Pose(pos, init);
        }

        private static Quaternionf throwOrientation(ItemEntity item, Vec3 motion, Shape s) {
            Vec3 horizontal = new Vec3(motion.x, 0, motion.z);
            float yaw = horizontal.lengthSqr() < .0001 ? item.getYRot() * Mth.DEG_TO_RAD
                    : (float) Math.atan2(horizontal.x, horizontal.z);
            return new Quaternionf().rotationY(yaw).rotateX(s == CUBE ? 0 : 1.10f);
        }

        public void prepare(ItemEntity item) {
            if (!enabled(item)) {
                if (world != null) world.remove(item, this);
                if (current != null) {
                    current = previous = null;
                    queue.clear();
                    initializedClient = false;
                    shape = null;
                    item.refreshDimensions();
                }
                return;
            }
            if (item.level().isClientSide()) {
                if (shape == null) shape = ItemPhysics.shape(item);
                if (!initializedClient) {
                    var buffered = dev.ragdoll.forge.client.ClientNet.consumePendingItemPose(item.getId());
                    if (buffered != null) {
                        receiveSnapshot(item, buffered.center(), buffered.orientation(), buffered.velocity(),
                                buffered.angular(), buffered.sleeping());
                    }
                }
                return;
            }
            if (item.level() instanceof ServerLevel level) {
                beforeVanilla = item.getDeltaMovement();
                if (world != null) return;
                DropWorld nativeWorld = DropWorld.get(level, item.position());
                if (nativeWorld == null || item.getItem().isEmpty()) return;
                shape = ItemPhysics.shape(item);
                Quaternionf rotation = initialRotation;
                if (rotation == null && item instanceof DroppedWeaponEntity drop) {
                    rotation = drop.initialOrientation();
                }
                Vec3 launchVel = beforeVanilla;
                Vec3 spawnPos = item.position();
                ServerPlayer thrower = !(item instanceof DroppedWeaponEntity)
                        ? DropWorld.findThrower(level, item, ItemVolume.bounds(shape, spawnPos,
                        rotation != null ? rotation : new Quaternionf()))
                        : null;
                if (thrower != null) {
                    if (launchVel.lengthSqr() < 0.01 && item.getOwner() == thrower) {
                        launchVel = thrower.getLookAngle().scale(0.32).add(0, 0.10, 0);
                    } else if (item.getOwner() == thrower) {
                        launchVel = launchVel.scale(1.15);
                    }
                    Vec3 playerVel = BodyManager.velocity(thrower);
                    double pSpeed = playerVel.length();
                    if (pSpeed > 1e-4) {
                        launchVel = launchVel.add(playerVel.scale(Math.min(0.65, 0.45 / pSpeed)));
                    }
                    spawnPos = DropWorld.releaseThrowCenter(level, thrower, shape, spawnPos, launchVel);
                    ignoreMoverPlayer = thrower.getUUID();
                    ignoreMoverTicks = 40;
                }
                if (rotation == null) {
                    rotation = throwOrientation(item, launchVel, shape);
                    Vec3 horiz = new Vec3(launchVel.x, 0, launchVel.z);
                    double hSpeed = horiz.length();
                    if (hSpeed > 0.02) {
                        float rate = (float) Mth.clamp(hSpeed * 18.0, 3.0, 7.5);
                        spin.set((float) (horiz.z / hSpeed) * rate, 0, (float) (-horiz.x / hSpeed) * rate);
                    } else {
                        spin.set((float) launchVel.z * 9, 0, (float) -launchVel.x * 9);
                    }
                }
                // A perfectly upright, motionless long item can balance forever on its narrow end.
                // Give an otherwise spinless release a small angular impulse, without snapping its pose.
                if (shape.y() > 2 * Math.max(shape.x(), shape.z()) && spin.lengthSquared() < 1e-6f
                        && Math.abs(new Vector3f(0, 1, 0).rotate(rotation).y) > .95f) {
                    spin.set(1.5f, 0, .7f);
                }
                Vec3 center = DropWorld.resolveSpawnCenter(level, shape, spawnPos, rotation);
                if (thrower != null) {
                    item.setPos(center);
                    item.setDeltaMovement(launchVel);
                    beforeVanilla = launchVel;
                }
                current = previous = new Pose(center, rotation);
                velocity = launchVel;
                if (nativeWorld.add(item, this, current, velocity, spin)) world = nativeWorld;
                else current = previous = null;
            }
        }

        void initializeOrientation(Quaternionf orientation) { initialRotation = new Quaternionf(orientation); }

        public void finish(ItemEntity item) {
            if (item.isRemoved()) return;
            if (item.level().isClientSide()) {
                stepClient(item);
                return;
            }
            if (world != null && current != null) item.setDeltaMovement(beforeVanilla);
        }

        void stepClient(ItemEntity item) {
            if (current == null && queue.isEmpty()) return;
            previous = current;
            PoseSnapshot next = queue.pollFirst();
            if (next != null) {
                while (queue.size() > 1) next = queue.pollFirst();
                current = new Pose(next.position, next.rotation);
                velocity = next.velocity;
                spin.set(next.angular);
                sleeping = next.sleeping;
                extrapolatedTicks = 0;
            } else if (!sleeping && extrapolatedTicks < 2 && current != null) {
                extrapolatedTicks++;
                Vec3 pos = current.position.add(velocity);
                Quaternionf rot = new Quaternionf(current.rotation);
                float angSpeed = spin.length();
                if (angSpeed > 1e-4f) {
                    float angle = Math.min(0.6f, angSpeed * 0.05f);
                    Quaternionf dq = new Quaternionf().fromAxisAngleRad(
                            spin.x / angSpeed, spin.y / angSpeed, spin.z / angSpeed, angle);
                    rot = dq.mul(rot).normalize();
                }
                velocity = velocity.scale(0.95);
                spin.mul(0.95f);
                current = new Pose(pos, rot);
            }
            if (current != null && previous != null) {
                if (item != null) {
                    item.xo = item.xOld = previous.position.x;
                    item.yo = item.yOld = previous.position.y;
                    item.zo = item.zOld = previous.position.z;
                    item.setPosRaw(current.position.x, current.position.y, current.position.z);
                    item.setDeltaMovement(Vec3.ZERO);
                    if (shape != null) item.setBoundingBox(ItemVolume.bounds(shape, current.position, current.rotation));
                }
            }
        }

        Vec3 externalVelocity(ItemEntity item) { return item.getDeltaMovement().subtract(velocity); }

        void publish(ItemEntity item, Vec3 center, Quaternionf rotation, Vec3 movement, Vector3f angular,
                     AABB bounds, boolean rest) {
            previous = current;
            current = new Pose(center, rotation);
            velocity = movement;
            spin = angular;
            sleeping = rest;
            item.setPos(center);
            item.setDeltaMovement(velocity);
            item.setOnGround(rest);
            item.setBoundingBox(bounds.inflate(.01));
            if (++publishedTicks <= 2 || !rest || sentSleeping != rest) {
                Net.toTracking(item, new Net.ItemPose(item.getId(), center, rotation, velocity, angular, rest));
            }
            sentSleeping = rest;
        }

        public void save(CompoundTag tag) {
            if (current == null) return;
            var q = current.rotation;
            tag.putIntArray(SAVE_KEY, new int[]{Float.floatToIntBits(q.x), Float.floatToIntBits(q.y),
                    Float.floatToIntBits(q.z), Float.floatToIntBits(q.w)});
            tag.putIntArray(SPIN_KEY, new int[]{Float.floatToIntBits(spin.x), Float.floatToIntBits(spin.y), Float.floatToIntBits(spin.z)});
        }

        public void load(CompoundTag tag) {
            int[] q = tag.getIntArray(SAVE_KEY);
            int[] w = tag.getIntArray(SPIN_KEY);
            if (q.length == 4) {
                Quaternionf value = new Quaternionf(Float.intBitsToFloat(q[0]), Float.intBitsToFloat(q[1]),
                        Float.intBitsToFloat(q[2]), Float.intBitsToFloat(q[3]));
                if (value.isFinite() && value.lengthSquared() > .5f) initialRotation = value.normalize();
            }
            if (w.length == 3) {
                spin.set(Float.intBitsToFloat(w[0]), Float.intBitsToFloat(w[1]), Float.intBitsToFloat(w[2]));
                if (!spin.isFinite()) spin.zero();
            }
        }
    }
}
