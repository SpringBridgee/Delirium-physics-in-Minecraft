package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.nm.NmBody;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Material-aware collision, splash, hit, and dismemberment sounds for physical drops and ragdolls. */
public final class PhysicsSounds {
    private PhysicsSounds() {}

    public enum ItemMaterial {
        GUN_HEAVY, GUN_LIGHT, METAL, WOOD, STONE, SHIELD, GLASS, BLOCK, SOFT
    }

    public static ItemMaterial classifyItem(ItemStack stack, ItemPhysics.Shape shape) {
        if (ItemPhysics.isTaczGun(stack)) {
            return shape != null && shape.mass() >= 2.8f ? ItemMaterial.GUN_HEAVY : ItemMaterial.GUN_LIGHT;
        }
        Item item = stack.getItem();
        if (item instanceof ShieldItem) return ItemMaterial.SHIELD;
        if (item instanceof BlockItem) return ItemMaterial.BLOCK;
        if (item instanceof TridentItem) return ItemMaterial.METAL;
        if (item instanceof TieredItem tiered) {
            if (tiered.getTier() == Tiers.WOOD) return ItemMaterial.WOOD;
            if (tiered.getTier() == Tiers.STONE) return ItemMaterial.STONE;
            return ItemMaterial.METAL;
        }
        if (item instanceof SwordItem) return ItemMaterial.METAL;
        if (item instanceof ArmorItem armor) {
            return armor.getMaterial() == ArmorMaterials.LEATHER ? ItemMaterial.SOFT : ItemMaterial.METAL;
        }
        if (item instanceof BowItem || item instanceof CrossbowItem || item instanceof FishingRodItem) {
            return ItemMaterial.WOOD;
        }
        if (item instanceof PotionItem || item == Items.GLASS_BOTTLE || item == Items.EXPERIENCE_BOTTLE
                || item == Items.ENDER_PEARL || item == Items.ENDER_EYE || item == Items.SPYGLASS) {
            return ItemMaterial.GLASS;
        }
        if (item == Items.IRON_INGOT || item == Items.GOLD_INGOT || item == Items.NETHERITE_INGOT
                || item == Items.COPPER_INGOT || item == Items.BUCKET || item == Items.SHEARS
                || item == Items.FLINT_AND_STEEL || item == Items.COMPASS || item == Items.CLOCK) {
            return ItemMaterial.METAL;
        }
        return ItemMaterial.SOFT;
    }

    public static float impactVolume(double impactSpeed, double minSpeed, double span, float minVol, float maxVol) {
        float t = Mth.clamp((float) ((impactSpeed - minSpeed) / span), 0f, 1f);
        return minVol + (maxVol - minVol) * t;
    }

    public static void itemImpact(ServerLevel level, net.minecraft.world.entity.item.ItemEntity item,
                                  ItemPhysics.Shape shape, Vec3 pos, Vec3 dv, double impactSpeed) {
        if (impactSpeed < 1.35) return;
        float vol = impactVolume(impactSpeed, 1.35, 7.5, 0.22f, 0.80f);
        float jitter = (level.random.nextFloat() - 0.5f) * 0.14f;
        Vec3 dir = dv.lengthSqr() > 1e-6 ? dv.normalize() : new Vec3(0, 1, 0);
        BlockState surface = sampleSurface(level, pos.subtract(dir.scale(0.16)), pos.add(0, -0.18, 0));
        ItemStack stack = item.getItem();
        ItemMaterial mat = classifyItem(stack, shape);
        switch (mat) {
            case GUN_HEAVY -> {
                play(level, pos, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.NEUTRAL, vol * 0.92f, 0.90f + jitter);
                play(level, pos, SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, vol * 0.45f, 1.25f + jitter);
            }
            case GUN_LIGHT -> {
                play(level, pos, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.NEUTRAL, vol * 0.78f, 1.22f + jitter);
                play(level, pos, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, vol * 0.48f, 1.48f + jitter);
            }
            case METAL -> {
                play(level, pos, SoundEvents.ANVIL_STEP, SoundSource.NEUTRAL, vol * 0.50f, 1.55f + jitter);
                play(level, pos, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, vol * 0.52f, 1.35f + jitter);
            }
            case SHIELD -> {
                play(level, pos, SoundEvents.SHIELD_BLOCK, SoundSource.NEUTRAL, vol * 0.52f, 0.95f + jitter);
                play(level, pos, SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, vol * 0.55f, 0.92f + jitter);
            }
            case WOOD -> play(level, pos, SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, vol * 0.82f, 1.22f + jitter);
            case STONE -> play(level, pos, Blocks.STONE.defaultBlockState().getSoundType().getHitSound(),
                    SoundSource.NEUTRAL, vol * 0.80f, 1.20f + jitter);
            case GLASS -> play(level, pos, SoundEvents.GLASS_HIT, SoundSource.NEUTRAL, vol * 0.72f, 1.35f + jitter);
            case BLOCK -> {
                SoundType st = ((BlockItem) stack.getItem()).getBlock().defaultBlockState().getSoundType();
                play(level, pos, st.getFallSound(), SoundSource.NEUTRAL, vol * 0.85f, st.getPitch() * 1.12f + jitter);
            }
            case SOFT -> {
                SoundType st = surface != null ? surface.getSoundType() : Blocks.DIRT.defaultBlockState().getSoundType();
                play(level, pos, st.getStepSound(), SoundSource.NEUTRAL, vol * 0.72f, st.getPitch() * 1.22f + jitter);
            }
        }
        if (impactSpeed >= 3.2 && surface != null && mat != ItemMaterial.SOFT) {
            SoundType st = surface.getSoundType();
            play(level, pos, st.getStepSound(), SoundSource.NEUTRAL, vol * 0.36f, st.getPitch() * 0.95f + jitter);
        }
    }

    public static void itemSplash(ServerLevel level, Vec3 pos, double entrySpeed) {
        if (entrySpeed < 1.0) return;
        float vol = impactVolume(entrySpeed, 1.0, 6.0, 0.22f, 0.72f);
        float jitter = (level.random.nextFloat() - 0.5f) * 0.16f;
        play(level, pos, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, vol, 1.25f + jitter);
    }

    public static void ragdollImpact(ServerLevel level, Entity owner, Vec3 pos, Vec3 normal, double approachSpeed) {
        if (approachSpeed < 2.2) return;
        float vol = impactVolume(approachSpeed, 2.2, 8.0, 0.34f, 0.95f);
        float jitter = (level.random.nextFloat() - 0.5f) * 0.14f;
        Vec3 n = normal != null && normal.lengthSqr() > 1e-4 ? normal.normalize() : new Vec3(0, 1, 0);
        BlockState surface = sampleSurface(level, pos.subtract(n.scale(0.12)), pos.add(0, -0.22, 0));
        if (surface != null) {
            SoundType st = surface.getSoundType();
            play(level, pos, st.getFallSound(), SoundSource.NEUTRAL, vol * 0.78f, st.getPitch() * 0.86f + jitter);
        }
        SoundEvent thud = approachSpeed >= 5.5 ? SoundEvents.PLAYER_BIG_FALL : SoundEvents.PLAYER_SMALL_FALL;
        play(level, pos, thud, SoundSource.NEUTRAL, vol * 0.82f, 0.86f + jitter);
        if (isSkeleton(owner)) {
            play(level, pos, SoundEvents.BONE_BLOCK_FALL, SoundSource.NEUTRAL, vol * 0.85f, 1.05f + jitter);
        }
        SoundEvent armor = armorSound(owner);
        if (armor != null) {
            play(level, pos, armor, SoundSource.NEUTRAL, vol * 0.48f, 0.94f + jitter);
        }
    }

    public static void ragdollStaticImpact(ServerLevel level, Entity owner, NmBody.StaticImpact impact) {
        if (impact == null) return;
        ragdollImpact(level, owner, HostEnvironment.vector(impact.point()),
                HostEnvironment.vector(impact.normal()), impact.approachSpeed());
    }

    public static void ragdollHit(ServerLevel level, RagdollEntity corpse, DamageSource source, float amount) {
        Vec3 pos = corpse.position();
        float vol = Mth.clamp(0.42f + amount * 0.05f, 0.42f, 0.90f);
        float jitter = (level.random.nextFloat() - 0.5f) * 0.14f;
        if (isSkeleton(corpse)) {
            play(level, pos, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, vol, 1.02f + jitter);
        } else {
            SoundEvent hit = amount >= 4f ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK;
            play(level, pos, hit, SoundSource.NEUTRAL, vol * 0.78f, 0.88f + jitter);
        }
        SoundEvent armor = armorSound(corpse);
        if (armor != null) {
            play(level, pos, armor, SoundSource.NEUTRAL, vol * 0.45f, 1.02f + jitter);
        }
    }

    public static void ragdollSplash(ServerLevel level, Vec3 pos, double speed) {
        float vol = impactVolume(speed, 0.8, 7.0, 0.35f, 0.95f);
        float jitter = (level.random.nextFloat() - 0.5f) * 0.14f;
        SoundEvent splash = speed >= 4.5 ? SoundEvents.PLAYER_SPLASH_HIGH_SPEED : SoundEvents.PLAYER_SPLASH;
        play(level, pos, splash, SoundSource.NEUTRAL, vol, 0.95f + jitter);
    }

    public static void dismember(ServerLevel level, Vec3 pos) {
        float jitter = (level.random.nextFloat() - 0.5f) * 0.12f;
        play(level, pos, SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.82f, 0.72f + jitter);
        play(level, pos, SoundEvents.BONE_BLOCK_BREAK, SoundSource.NEUTRAL, 0.92f, 0.85f + jitter);
    }

    public static void corpseLoot(ServerLevel level, Player player, EquipmentSlot slot, ItemStack stack) {
        Vec3 pos = player.position();
        float jitter = (level.random.nextFloat() - 0.5f) * 0.12f;
        if (stack.getItem() instanceof ArmorItem armor) {
            play(level, pos, armor.getEquipSound().value(), SoundSource.PLAYERS, 0.65f, 1.0f + jitter);
        } else {
            play(level, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.32f, 1.25f + jitter);
        }
    }

    private static BlockState sampleSurface(ServerLevel level, Vec3 primary, Vec3 fallback) {
        BlockState state = level.getBlockState(BlockPos.containing(primary));
        if (!state.isAir() && state.getFluidState().isEmpty()) return state;
        BlockState second = level.getBlockState(BlockPos.containing(fallback));
        return !second.isAir() && second.getFluidState().isEmpty() ? second : null;
    }

    private static boolean isSkeleton(Entity owner) {
        return ImpactMaterial.skeletonModel(owner);
    }

    private static SoundEvent armorSound(Entity owner) {
        boolean metal = false, chain = false, leather = false;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.FEET}) {
            ItemStack stack = owner instanceof RagdollEntity corpse ? corpse.equipment(slot)
                    : owner instanceof LivingEntity living ? living.getItemBySlot(slot) : ItemStack.EMPTY;
            if (stack.getItem() instanceof ArmorItem armor) {
                if (armor.getMaterial() == ArmorMaterials.CHAIN) chain = true;
                else if (armor.getMaterial() == ArmorMaterials.LEATHER) leather = true;
                else metal = true;
            }
        }
        if (metal) return SoundEvents.ARMOR_EQUIP_IRON.value();
        if (chain) return SoundEvents.ARMOR_EQUIP_CHAIN.value();
        if (leather) return SoundEvents.ARMOR_EQUIP_LEATHER.value();
        return null;
    }

    private static void play(ServerLevel level, Vec3 pos, SoundEvent sound, SoundSource source, float volume, float pitch) {
        if (sound == null || volume <= 0.01f) return;
        level.playSound(null, pos.x, pos.y, pos.z, sound, source, volume, Mth.clamp(pitch, 0.5f, 2.0f));
    }
}
