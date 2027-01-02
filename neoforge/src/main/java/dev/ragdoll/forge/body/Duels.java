package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static dev.ragdoll.forge.body.BladeMotion.*;

/** Server-thread melee timeline. Vanilla owns target choice, cooldowns and damage effects. */
@net.neoforged.fml.common.EventBusSubscriber(modid="activeragdoll")
public final class Duels {
    private Duels() {}
    private static final Map<Mob,Turn> turns = new WeakHashMap<>();
    private static final class Turn {
        final int opponent;
        final Item weapon;
        final long start;
        final DuelPose.Path path;
        final boolean pursuing;
        boolean spent, riposte, braced, counter;
        Vec3 previous;
        Turn(Mob a, LivingEntity b, DuelPose.Path path) {
            opponent=b.getId();
            weapon=a.getMainHandItem().getItem();
            start=a.level().getGameTime();
            pursuing=HundredYearsWar.target(a)==b;
            previous=a.position();
            this.path=path;
        }
        Net.Blade packet(Mob a) { return new Net.Blade(a.getId(),start,path); }
    }

    // Valid only during the synchronous vanilla hit. Never reuse a contact for thorns or another victim.
    record Contact(Mob attacker, LivingEntity victim, BladeMotion motion, DuelPose.Blade blade,
                   Vec3 velocity, Wounds.Entry entry, double phase, double[] rotation) {}
    private static Contact resolving;
    static Contact contact(Entity a, Entity b) {
        return resolving!=null && resolving.attacker==a && resolving.victim==b ? resolving : null;
    }
    public static boolean applying(Mob a, Entity b) { return contact(a,b)!=null; }

    /** The physical hit has already displaced the upper body. Only suppress the second,
     * upward vanilla impulse during that same braced hit. */
    static void braced(Contact hit) {
        Turn turn=turns.get(hit.attacker());
        if (turn!=null && hit==resolving) turn.braced=true;
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void keepFooting(net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent event) {
        if (event.getEntity().level().isClientSide || resolving==null || resolving.victim()!=event.getEntity()
                || !event.getEntity().onGround() || event.getStrength()>.41f) return;
        Turn turn=turns.get(resolving.attacker());
        if (turn!=null && turn.braced) event.setCanceled(true);
    }

    public static boolean closeMelee(Mob mob,LivingEntity target) {
        return !mob.level().isClientSide && target!=null && target.isAlive() && mob.distanceToSqr(target)<=9
                && !mob.isPassenger() && BladeContact.armed(mob) && BodyManager.isHost(mob);
    }

    private static boolean capable(Mob mob) {
        return mob.isAlive() && BodyManager.isHost(mob) && BladeContact.armed(mob)
                && !BladeContact.staggered(mob)
                && !mob.isSleeping() && !mob.isInWater() && !mob.onClimbable()
                // Shield infantry often keep the offhand raised while swinging.
                && (!mob.isUsingItem() || (mob.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND
                    && mob.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.BLOCK))
                && !BodyManager.isRecoveringFromHit(mob) && !LimbInjuries.blocksMelee(mob)
                && mob.getPersistentData().getInt(Dismemberment.KEY)==0;
    }

    static boolean continuing(Mob attacker, Mob target, long started) {
        Turn turn=turns.get(attacker);
        return turn!=null && turn.spent && turn.start==started && turn.opponent==target.getId();
    }

    static DuelPose.Frame embedded(Mob attacker, BladeHit hit, Vec3 anchor) {
        Turn turn=turns.get(attacker);
        return turn.path.embedded(attacker.position(),HostTypes.size(attacker),
                attacker.level().getGameTime()-turn.start,hit,anchor);
    }

    static BladeMotion current(Mob mob) {
        Turn turn=turns.get(mob);
        return turn==null ? BladeMotion.STOP : turn.path.move();
    }

    static void begin(Mob a, LivingEntity b, BladeMotion move) {
        begin(a,b,move,1);
    }

    private static void begin(Mob a,LivingEntity b,BladeMotion move,float loadRatio) {
        Vec3 toward=b.position().subtract(a.position());
        double scale=HostTypes.size(a).body;
        double height=b.getY()+b.getBbHeight()*.62-a.getY()-1.19*scale;
        float slope=(float)Math.max(-.95,Math.min(.65,height/Math.max(.7,toward.horizontalDistance())));
        float yaw=(float)Math.atan2(-toward.x,-toward.z);
        var weapon=DuelWeapon.of(a.getMainHandItem().getItem());
        boolean support=weapon.longGrip && a.getOffhandItem().isEmpty()
                && !LimbInjuries.blocksHandUse(a,net.minecraft.world.InteractionHand.OFF_HAND);
        var path=new DuelPose.Path(move,yaw,slope,(float)(weapon.length*scale),a.getMainArm()==HumanoidArm.LEFT,support,loadRatio);
        Turn turn=new Turn(a,b,path);
        turns.put(a,turn);
        Net.toTracking(a,turn.packet(a));
    }

    /** Return true when the original call must not apply damage now. */
    public static boolean request(Mob a, Entity target) {
        if (a.level().isClientSide || !AnimationOptions.meleeContact() || applying(a,target)) return false;
        if (turns.containsKey(a)) return true;
        if (!(target instanceof LivingEntity b) || !BodyManager.isHost(a) || !BladeContact.armed(a)) return false;
        if (!capable(a)) return BladeContact.staggered(a) || BodyManager.isRecoveringFromHit(a) || LimbInjuries.blocksMelee(a);
        if (!b.isAlive() || b.isSpectator() || !a.hasLineOfSight(b)) return true;
        BladeMotion move=DuelWeapon.of(a.getMainHandItem().getItem()).attack(false);
        // If the opposing blow is already ahead, raising the weapon is faster than
        // starting another wind-up. Let simultaneous cuts collide on their own.
        Turn incoming=turns.get(b);
        if (incoming!=null && incoming.opponent==a.getId() && incoming.path.move().attacks()
                && !incoming.spent && !incoming.counter && canGuard(a,b)) {
            long until=incoming.start+incoming.path.move().windup-a.level().getGameTime();
            // Do not flash a new wind-up into a descending blade. A miss
            // still gives this fighter the normal opportunity to counter.
            if (until<=0 && until>=incoming.path.move().windup-incoming.path.move().end) return true;
            if (until>0 && until<move.windup-1) move=guardFor(incoming.path.move());
        }
        begin(a,b,move);
        return true;
    }

    static BladeMotion guardFor(BladeMotion attack) {
        return switch (attack) {
            case SWING, RIPOSTE, CHOP -> HIGH_GUARD;
            case SLASH -> SIDE_GUARD;
            default -> GUARD;
        };
    }

    private static boolean canGuard(Mob guard,LivingEntity attacker) {
        return HundredYearsWar.target(guard)==attacker && !guard.isNoAi() && guard.onGround()
                && guard.getLookAngle().dot(attacker.position().subtract(guard.position()).normalize())>.25
                && capable(guard) && guard.hasLineOfSight(attacker);
    }

    static void leave(Mob a) { turns.remove(a); }
    static void interrupt(Mob a) {
        Turn old=turns.remove(a);
        if (old!=null && !a.isRemoved())
            Net.toTracking(a,new Net.Blade(a.getId(),a.level().getGameTime(),new DuelPose.Path(STOP,0,0,0,false)));
    }
    static void track(Mob a, net.minecraft.server.level.ServerPlayer viewer) {
        if (!AnimationOptions.meleeContact()) return;
        Turn turn=turns.get(a);
        if (turn!=null) Net.toPlayer(viewer,turn.packet(a));
    }

    private static boolean valid(Mob a, LivingEntity b, Turn t) {
        return capable(a) && b.isAlive() && !b.isSpectator() && !a.isAlliedTo(b)
                && (!t.pursuing || HundredYearsWar.target(a)==b) && a.getMainHandItem().getItem()==t.weapon
                && a.distanceToSqr(b)<25 && a.position().distanceToSqr(t.previous)<4;
    }

    /** Called once, outside the parallel native step. Replacements (parry, counter) start next tick. */
    static void tick(ServerLevel level) {
        if (!AnimationOptions.meleeContact()) {
            // One server setting covers every dimension. Cancel pending hits as well as
            // visible wind-ups, so toggling off and back on cannot resume an old duel.
            if (!turns.isEmpty()) {
                for (Mob mob : List.copyOf(turns.keySet())) interrupt(mob);
            }
            BladeContact.clearAll();
            return;
        }
        long now=level.getGameTime();
        for (Mob a : List.copyOf(turns.keySet())) {
            if (a.level()!=level) continue;
            Turn turn=turns.get(a);
            if (turn==null || turn.start>=now) continue;
            if (!(level.getEntity(turn.opponent) instanceof LivingEntity b) || !valid(a,b,turn)
                    || !level.isPositionEntityTicking(a.blockPosition())) {
                interrupt(a);
                continue;
            }
            int age=(int)(now-turn.start);
            BladeMotion move=turn.path.move();
            if (age>=move.total) {
                leave(a);
                continue;
            }
            // Give an idle opponent two ticks to read the wind-up. A counter
            // already earned through a bind or miss gets a clean opening.
            if (age==2 && move.attacks() && !turn.counter && b instanceof Mob guard
                    && !turns.containsKey(guard) && canGuard(guard,a)
                    && guard.getRandom().nextFloat()<.70f)
                begin(guard,a,guardFor(move));
            if (move.attacks() && !turn.spent && age>move.windup && age<=move.end)
                sweep(level,a,b,turn,age);
            if (turns.get(a)!=turn) continue;
            turn.previous=a.position();
            if (turn.riposte && age==3) counter(a,b);
        }
    }

    private static boolean opening(Mob a, LivingEntity b) {
        Turn other=turns.get(b);
        return other!=null && other.opponent==a.getId() && other.path.move().attacks() && !other.spent
                && a.level().getGameTime()-other.start>other.path.move().end;
    }

    private static void counter(Mob a, LivingEntity b) {
        if (!a.isNoAi() && HundredYearsWar.target(a)==b && capable(a) && a.hasLineOfSight(b)
                && a.distanceToSqr(b)<4.84 && a.canAttack(b)) {
            begin(a,b,DuelWeapon.of(a.getMainHandItem().getItem()).attack(true));
            turns.get(a).counter=true;
        }
    }

    private static Vec3 clearEnd(LivingEntity a, Vec3 start, Vec3 end) {
        var clip=a.level().clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,a));
        return clip.getType()==HitResult.Type.MISS ? end : clip.getLocation();
    }

    private static void sweep(ServerLevel level,Mob a,LivingEntity b,Turn turn,int age) {
        if (!a.hasLineOfSight(b)) return;
        Turn other=turns.get(b);
        if (other!=null && (!(b instanceof Mob defender) || !valid(defender,a,other) || other.opponent!=a.getId())) other=null;
        BipedSize size=HostTypes.size(a), targetSize=HostTypes.size(b);
        double[] base=BodyManager.bloodPose(b);
        if (b instanceof Mob mob) base=BladeContact.reactingPose(mob,base);
        Vec3 start=turn.previous;
        var last=turn.path.sample(start,size,age-1).blade();
        // Subdivide the *elapsed* tick, never a future portion of the swing.
        final int samples=10;
        for (int i=1;i<=samples;i++) {
            double t=i/(double)samples;
            Vec3 feet=start.lerp(a.position(),t);
            var weapon=turn.path.sample(feet,size,age-1+t).blade();
            Vec3 from=weapon.hand(), to=clearEnd(a,from,weapon.tip());
            if (clearEnd(a,feet.add(0,1.18*size.body,0),from).distanceToSqr(from)>1e-6) {
                last=weapon;
                continue;
            }
            double[] boxes=base;
            Vec3 clash=null;
            if (other!=null) {
                double phase=level.getGameTime()-other.start-1+t;
                Vec3 root=b.getPosition((float)t);
                var pose=other.path.sample(root,targetSize,phase);
                if (pose.weight()>.5) boxes=new DuelPose(other.path,pose,targetSize,root).state();
                var defense=other.path.move();
                // A raised axe can catch a faster sword before its own damage
                // window opens. Require actual contact with the sampled haft.
                boolean raised=defense==CHOP && phase>=defense.windup-2 && phase<defense.windup;
                if (!other.spent && (raised || (defense.guards() || defense.attacks()) && defense.active(phase))) {
                    var guard=pose.blade();
                    clash=BladeContact.crossing(from,to,guard.hand(),clearEnd(b,guard.hand(),guard.tip()));
                }
            }
            if (b instanceof Player player && player.swinging && player.swingTime<=3 && !player.isUsingItem()
                    && player.swingingArm==net.minecraft.world.InteractionHand.MAIN_HAND && BladeContact.armed(player)
                    && player.getLookAngle().dot(turn.path.forward())<-.45) {
                var guard=BladeContact.playerBlade(player,(player.swingTime+t-2)*.4);
                clash=BladeContact.crossing(from,to,guard.hand(),clearEnd(player,guard.hand(),guard.tip()));
            }
            Wounds.Entry entry=boxes==null ? null : Wounds.entry(boxes,from,to,targetSize);
            Vec3 point=boxes==null ? boxHit(b.getBoundingBox(),from,to)
                    : entry==null ? null : HostEnvironment.vector(entry.world());
            if (clash!=null && (point==null || from.distanceTo(clash)<=from.distanceTo(point)+.06)) {
                parry(level,a,b,other!=null && other.path.move().guards(),clash);
                return;
            }
            if (point!=null) {
                double fraction=from.distanceTo(point)/turn.path.length();
                Vec3 velocity=weapon.at(fraction).subtract(last.at(fraction)).scale(20*samples);
                turn.spent=true;
                Contact previous=resolving;
                int offset=entry==null ? 0 : entry.part()*7+3;
                double[] rotation=entry==null ? null : java.util.Arrays.copyOfRange(boxes,offset,offset+4);
                resolving=new Contact(a,b,turn.path.move(),weapon,velocity,entry,age-1+t,rotation);
                try {
                    a.doHurtTarget(b);
                } finally {
                    resolving=previous;
                }
                return;
            }
            last=weapon;
        }
    }

    private static Vec3 boxHit(AABB box, Vec3 from, Vec3 to) {
        return box.contains(from) ? from : box.clip(from,to).orElse(null);
    }

    static boolean blocksPlayer(ServerLevel level, Player player, Mob defender) {
        Turn other=turns.get(defender);
        if (other==null || other.opponent!=player.getId() || other.spent || !valid(defender,player,other)
                || !player.hasLineOfSight(defender)) return false;
        long age=level.getGameTime()-other.start;
        BladeMotion move=other.path.move();
        if (!(move.guards() || move.attacks()) || !move.active(age)) return false;
        var guard=other.path.sample(defender.position(),HostTypes.size(defender),age).blade();
        var blade=BladeContact.playerBlade(player,0);
        Vec3 point=BladeContact.crossing(blade.hand(),clearEnd(player,blade.hand(),blade.tip()),
                guard.hand(),clearEnd(defender,guard.hand(),guard.tip()));
        if (point==null) return false;
        parry(level,player,defender,move.guards(),point);
        return true;
    }

    private static double pressure(LivingEntity actor,Vec3 at) {
        var weapon=DuelWeapon.of(actor.getMainHandItem().getItem());
        Turn turn=turns.get(actor);
        if (turn==null) return weapon.inertia;
        double age=actor.level().getGameTime()-turn.start;
        var size=HostTypes.size(actor);
        var blade=turn.path.sample(actor.position(),size,age).blade();
        var before=turn.path.sample(turn.previous,size,age-.5).blade();
        double fraction=Math.min(1,at.distanceTo(blade.hand())/turn.path.length());
        double speed=blade.at(fraction).distanceTo(before.at(fraction))*40;
        return weapon.inertia*(.65+Math.min(.95,speed/14))*(turn.path.support()?1.12:1);
    }

    private static void recoil(Mob mob,LivingEntity opponent,Vec3 away,double load,boolean answer) {
        float ratio=(float)Math.max(.55,Math.min(1.45,load*(answer?.76:1.08)));
        begin(mob,opponent,PARRY,ratio);
        BodyManager.handImpulse(mob,away.scale(3.8*ratio).add(0,-1.4*ratio,0),.46*ratio);
    }

    private static void parry(ServerLevel level,LivingEntity a,LivingEntity b,boolean guarded,Vec3 at) {
        level.sendParticles(ParticleTypes.CRIT,at.x,at.y,at.z,9,.08,.06,.08,.14);
        level.playSound(null,at.x,at.y,at.z,SoundEvents.ANVIL_LAND,SoundSource.PLAYERS,.32f,1.85f);
        Vec3 axis=b.position().subtract(a.position()).multiply(1,0,1).normalize();
        // Break the symmetry of simultaneous cuts. Only one fighter can take the opening.
        boolean bind=!guarded && a instanceof Mob && b instanceof Mob;
        double loadA=pressure(a,at), loadB=pressure(b,at);
        double strengthA=DuelWeapon.of(a.getMainHandItem().getItem()).inertia;
        double strengthB=DuelWeapon.of(b.getMainHandItem().getItem()).inertia;
        boolean answerA=bind && a.getRandom().nextDouble()<loadA/(loadA+loadB);
        boolean answerB=guarded || (bind && !answerA);
        // For mobs PARRY already absorbs the blow through the arms and knees.
        if (a instanceof Player) a.knockback(.16,axis.x,axis.z);
        if (b instanceof Player) b.knockback(.16,-axis.x,-axis.z);
        if (a instanceof Mob attacker) {
            recoil(attacker,b,axis.scale(-1),loadB/strengthA,answerA);
            turns.get(attacker).riposte=answerA;
        } else if (a instanceof Player player) BladeContact.interrupt(player);
        if (b instanceof Mob defender) {
            recoil(defender,a,axis,loadA/strengthB,answerB);
            turns.get(defender).riposte=answerB;
        } else if (b instanceof Player player) BladeContact.interrupt(player);
    }

    /** Only steer within weapon range, leaving pathfinding and target acquisition to vanilla. */
    public static void steer(Mob mob) {
        if (!BladeContact.armed(mob)) return;
        LivingEntity target=HundredYearsWar.target(mob);
        if (target==null || !target.isAlive() || mob.isNoAi() || !mob.onGround() || !capable(mob)) return;
        Turn turn=turns.get(mob);
        Vec3 delta=target.position().subtract(mob.position()).multiply(1,0,1);
        double distance=delta.length();
        double scale=HostTypes.size(mob).body;
        double reach=DuelWeapon.of(mob.getMainHandItem().getItem()).length;
        double stance=(1.38+Math.max(0,reach-1.12)*.72)*scale;
        if (distance<.01 || distance>Math.max(3,stance+1.6) || !mob.hasLineOfSight(target)) return;
        Vec3 ahead=delta.normalize();
        // Brake the remaining forward momentum before the two grips overlap.
        // Leave sideways motion, knockback and the airborne velocity untouched.
        if (target instanceof Mob other && HundredYearsWar.target(other)==mob
                && BladeContact.armed(other) && mob.hurtTime==0 && distance<stance) {
            Vec3 velocity=mob.getDeltaMovement();
            double forward=velocity.dot(ahead);
            // If both arms already overlap, separate the grips gradually on
            // solid ground. Do not push an actor off a ledge or damp a recoil.
            double overlap=.98*scale-distance;
            double limit=overlap>0 && safe(mob,ahead.scale(-1)) ? -Math.min(.035,overlap*.18) : 0;
            if (forward>limit) mob.setDeltaMovement(velocity.subtract(ahead.scale(forward-limit)));
        }
        Vec3 step=Vec3.ZERO;
        if (turn==null) {
            if (distance<2.2 && opening(mob,target)) {
                counter(mob,target);
                return;
            }
            if (!BladeContact.armed(target)) return;
            if (target instanceof Player player && distance<2 && player.getAttackStrengthScale(0)>.85
                    && player.getLookAngle().dot(ahead)<-.7 && (mob.tickCount+mob.getId())%31==0) {
                begin(mob,player,GUARD);
                return;
            }
            // Hold the line between blows. Only impact impulses move a fighter backwards.
            if (distance>Math.min(1.38,stance)) return;
        } else {
            BladeMotion move=turn.path.move();
            long age=mob.level().getGameTime()-turn.start;
            // Close the gap during the wind-up. Stop feeding movement once the blade lands.
            double gap=distance-stance;
            if (!turn.spent && move.attacks() && age<=move.windup+1 && gap>0
                    && turn.path.forward().dot(ahead)>.8)
                step=turn.path.forward().scale(Math.min(.78,gap*1.4));
        }
        mob.getNavigation().stop();
        mob.getLookControl().setLookAt(target,35,30);
        mob.setXxa(0);
        mob.setZza(0);
        if (step.lengthSqr()<.001 || !safe(mob,step)) return;
        double yaw=Math.toRadians(mob.getYRot());
        mob.setSpeed((float)mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
        mob.setXxa((float)(step.x*Math.cos(yaw)+step.z*Math.sin(yaw)));
        mob.setZza((float)(-step.x*Math.sin(yaw)+step.z*Math.cos(yaw)));
    }

    private static boolean safe(Mob mob, Vec3 step) {
        Vec3 probe=step.normalize().scale(.57);
        AABB next=mob.getBoundingBox().move(probe);
        var level=mob.level();
        BlockPos floor=BlockPos.containing(mob.position().add(probe).add(0,-.1,0));
        return level.noCollision(mob,next) && !level.containsAnyLiquid(next)
                && level.getBlockState(floor).isFaceSturdy(level,floor,net.minecraft.core.Direction.UP)
                && !level.getBlockState(floor).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK);
    }
}
