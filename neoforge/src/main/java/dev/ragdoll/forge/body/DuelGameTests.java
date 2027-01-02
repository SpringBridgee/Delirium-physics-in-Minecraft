package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.DismembermentOptions;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.server.level.ServerLevel;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_duel")
@PrefixGameTestTemplate(false)
public final class DuelGameTests {
    // Scope the experimental setting to these fixtures. Other suites use the normal server default.
    private static boolean previous;
    private static void enable() {
        previous = AnimationOptions.MELEE_CONTACT.get();
        AnimationOptions.MELEE_CONTACT.set(true);
    }
    private static void restore() { AnimationOptions.MELEE_CONTACT.set(previous); }

    @BeforeBatch(batch="axeBind") public static void startAxeBind(ServerLevel level) { enable(); }
    @AfterBatch(batch="axeBind") public static void endAxeBind(ServerLevel level) { restore(); }
    @BeforeBatch(batch="axeReply") public static void startAxeReply(ServerLevel level) { enable(); }
    @AfterBatch(batch="axeReply") public static void endAxeReply(ServerLevel level) { restore(); }
    @BeforeBatch(batch="bladeResistance") public static void startBladeResistance(ServerLevel level) { enable(); }
    @AfterBatch(batch="bladeResistance") public static void endBladeResistance(ServerLevel level) { restore(); }
    @BeforeBatch(batch="bladeSeparation") public static void startBladeSeparation(ServerLevel level) { enable(); }
    @AfterBatch(batch="bladeSeparation") public static void endBladeSeparation(ServerLevel level) { restore(); }
    @BeforeBatch(batch="combatBalance") public static void startCombatBalance(ServerLevel level) { enable(); }
    @AfterBatch(batch="combatBalance") public static void endCombatBalance(ServerLevel level) { restore(); }
    @BeforeBatch(batch="duelGuard") public static void startDuelGuard(ServerLevel level) { enable(); }
    @AfterBatch(batch="duelGuard") public static void endDuelGuard(ServerLevel level) { restore(); }
    @BeforeBatch(batch="duelMoves") public static void startDuelMoves(ServerLevel level) { enable(); }
    @AfterBatch(batch="duelMoves") public static void endDuelMoves(ServerLevel level) { restore(); }
    @BeforeBatch(batch="exchange") public static void startExchange(ServerLevel level) { enable(); }
    @AfterBatch(batch="exchange") public static void endExchange(ServerLevel level) { restore(); }
    @BeforeBatch(batch="jointRecovery") public static void startJointRecovery(ServerLevel level) { enable(); }
    @AfterBatch(batch="jointRecovery") public static void endJointRecovery(ServerLevel level) { restore(); }
    @BeforeBatch(batch="weapons") public static void startWeapons(ServerLevel level) { enable(); }
    @AfterBatch(batch="weapons") public static void endWeapons(ServerLevel level) { restore(); }

    @GameTest(template="empty5x5", timeoutTicks=30, batch="duelOff")
    public static void disabledKeepsImmediateAttack(GameTestHelper h) {
        h.assertTrue(!AnimationOptions.MELEE_CONTACT.getDefault(), "contact must be opt-in");
        boolean saved = AnimationOptions.meleeContact();
        try {
            AnimationOptions.MELEE_CONTACT.set(false);
            Zombie a = fighter(h, 1), b = fighter(h, 2);
            float health = b.getHealth();
            h.assertTrue(!Duels.closeMelee(a, b), "disabled mode changed soldier AI");
            h.assertTrue(a.doHurtTarget(b) && b.getHealth() < health, "disabled mode delayed damage");
            h.assertTrue(Duels.current(a) == BladeMotion.STOP && !BladeContact.embedded(b)
                    && !BladeContact.staggered(b), "contact state created while disabled");
        } finally {
            AnimationOptions.MELEE_CONTACT.set(saved);
        }
        h.succeed();
    }

    @BeforeBatch(batch="cancelDuel") public static void startCancel(ServerLevel level) { enable(); }
    @AfterBatch(batch="cancelDuel") public static void endCancel(ServerLevel level) { restore(); }
    @GameTest(template="empty5x5", timeoutTicks=35, batch="cancelDuel")
    public static void disablingMidSwingCancelsPendingDamage(GameTestHelper h) {
        Zombie a = fighter(h, 1), b = fighter(h, 3);
        float health = b.getHealth();
        h.runAfterDelay(3, () -> {
            a.doHurtTarget(b);
            h.assertTrue(Duels.current(a).attacks(), "no wind-up to cancel");
            AnimationOptions.MELEE_CONTACT.set(false);
        });
        h.runAfterDelay(5, () -> {
            h.assertTrue(Duels.current(a) == BladeMotion.STOP, "wind-up survived disabling");
            AnimationOptions.MELEE_CONTACT.set(true);
        });
        h.runAfterDelay(18, () -> {
            h.assertTrue(b.getHealth() == health, "cancelled hit resumed after re-enabling");
            h.succeed();
        });
    }

    private static Zombie fighter(GameTestHelper h, int z) {
        for(int x=0;x<5;x++) for(int k=0;k<5;k++) h.setBlock(new BlockPos(x,0,k),Blocks.STONE);
        Zombie a=h.spawn(EntityType.ZOMBIE,new BlockPos(2,1,z));
        a.setBaby(false);
        // Keep AI fixtures from acquiring targets in neighbouring GameTest structures.
        a.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(4);
        a.setNoAi(true);
        a.setOnGround(true);
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        a.setYRot(z==1 ? 0 : 180);
        a.yBodyRot=a.yBodyRotO=a.getYRot();
        return a;
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelMoves")
    public static void contactOccursAfterWindup(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        float initial=b.getHealth();
        h.runAfterDelay(3,()->{
            a.doHurtTarget(b);
            h.assertTrue(b.getHealth()==initial,"immediate vanilla hit");
        });
        h.runAfterDelay(6,()->h.assertTrue(b.getHealth()==initial,"damage during windup"));
        h.runAfterDelay(13,()->{
            h.assertTrue(b.getHealth()<initial,"blade never connected");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelMoves")
    public static void retreatAvoidsCommittedSwing(GameTestHelper h) {
        Zombie a=fighter(h,1);
        // A mooshroom has the cow's dimensions but no physical controller to undo the sidestep.
        var b=h.spawn(EntityType.MOOSHROOM,new BlockPos(2,1,3));
        b.setNoAi(true);
        float initial=b.getHealth();
        double side=b.getX()+1.55;
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->b.setPos(side,b.getY(),b.getZ()));
        h.runAfterDelay(9,()->h.assertTrue(Math.abs(b.getX()-side)<.05,"target did not hold sidestep"));
        h.runAfterDelay(18,()->{
            h.assertTrue(b.getHealth()==initial,"committed swing tracked a sidestep");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelMoves")
    public static void simultaneousThrustsBind(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        h.runAfterDelay(3,()->{
            Duels.begin(a,b,BladeMotion.THRUST);
            Duels.begin(b,a,BladeMotion.THRUST);
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"clash dealt damage");
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,"missing recoil");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelGuard")
    public static void guardCreatesCounterWindow(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.25);
        h.runAfterDelay(3,()->{
            b.setNoAi(false);
            b.setTarget(a);
            Duels.begin(b,a,BladeMotion.HIGH_GUARD);
            Duels.begin(a,b,BladeMotion.SWING);
        });
        h.succeedWhen(()->{
            h.assertTrue(b.getHealth()==b.getMaxHealth(),"guard failed");
            h.assertTrue(Duels.current(b)==BladeMotion.RIPOSTE,"guard did not counter, target="+b.getTarget()+" distance="+a.distanceTo(b));
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="axeBind")
    public static void risingAxeCatchesFasterSword(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.5);
        b.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        h.runAfterDelay(3,()->{
            a.doHurtTarget(b);
            b.doHurtTarget(a);
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,
                    "sword passed through raised axe");
            h.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"early axe damage");
            for (var fighter:new Zombie[]{a,b}) {
                var body=BodyManager.ensure(fighter,h.getLevel()).body;
                int hand=fighter.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT?Skeleton.L_LARM:Skeleton.R_LARM;
                h.assertTrue(body.jointGive(hand)>.05 && body.finite(),"bind did not reach both wrists");
            }
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="axeReply")
    public static void lateAxeRaisesGuardAndAnswersSword(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.45);
        b.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        b.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->{
            b.setNoAi(false);
            b.setTarget(a);
            b.setYRot(180);
            b.setYHeadRot(180);
            b.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
            b.doHurtTarget(a);
            h.assertTrue(Duels.current(b)==BladeMotion.HIGH_GUARD,"late axe ignored the incoming sword");
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,
                    "weapons did not bind");
            h.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"bind did damage");
        });
        h.runAfterDelay(15,()->{
            h.assertTrue(Duels.current(b)==BladeMotion.CHOP,"axe did not take the opening");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelMoves")
    public static void losingWeaponCancelsAttack(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->a.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY));
        h.runAfterDelay(12,()->{
            h.assertTrue(b.getHealth()==b.getMaxHealth(),"disarmed strike still landed");
            h.assertTrue(Duels.current(a)==BladeMotion.STOP,"stale turn after disarm");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelMoves")
    public static void wallClipsCommittedStrike(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->h.setBlock(new BlockPos(2,2,2),Blocks.STONE));
        h.runAfterDelay(13,()->{
            h.assertTrue(b.getHealth()==b.getMaxHealth(),"strike passed through a new wall");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelGuard")
    public static void opposingCutsBindWithoutDodging(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.45);
        double start=b.getX();
        h.runAfterDelay(3,()->{
            b.setNoAi(false);
            b.setTarget(a);
            Duels.begin(b,a,BladeMotion.SWING);
            Duels.begin(a,b,BladeMotion.SWING);
        });
        h.succeedWhen(()->{
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,
                    "opposing swings never made blade contact");
            h.assertTrue(Math.abs(b.getX()-start)<.05,"defender strafed out of the exchange");
            h.assertTrue(b.getHealth()==b.getMaxHealth() && a.getHealth()==a.getMaxHealth(),"bind dealt damage");
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelGuard")
    public static void closeFightersHoldTheirLine(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,2);
        double x=b.getX(), z=b.getZ();
        h.runAfterDelay(3,()->{
            b.setNoAi(false);
            b.setTarget(a);
            Duels.steer(b);
            h.assertTrue(b.xxa==0 && b.zza==0,"idle fighter circled or retreated");
            Duels.begin(b,a,BladeMotion.SLASH);
        });
        h.runAfterDelay(14,()->{
            h.assertTrue(Math.abs(b.getX()-x)<.05 && b.getZ()-z<.06,"attacker dodged during recovery");
            h.assertTrue(a.getHealth()<a.getMaxHealth(),"close swing missed");
            var marks=BloodMarks.data(a).getList("Marks",10);
            var wounds=a.getPersistentData().getList(Bleeding.KEY,10);
            h.assertTrue(!marks.isEmpty() && !wounds.isEmpty(),"cut left no bleeding wound");
            var mark=marks.getCompound(0);
            var wound=wounds.getCompound(0);
            h.assertTrue(mark.getString("Kind").equals("slash") && mark.contains("CutX"),"missing oriented cut");
            h.assertTrue(mark.getInt("Part")==wound.getInt("Part")
                    && Math.abs(mark.getDouble("X")+16*wound.getDouble("X"))<1e-5
                    && Math.abs(mark.getDouble("Y")+16*wound.getDouble("Y"))<1e-5
                    && Math.abs(mark.getDouble("Z")-16*wound.getDouble("Z"))<1e-5,"blood source moved off the cut");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelMoves")
    public static void delayedStrikeReachesNativeBody(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        // Exercise the explicit puncture clip independently of the sword AI's cut selection.
        h.runAfterDelay(3,()->Duels.begin(a,b,BladeMotion.THRUST));
        h.runAfterDelay(13,()->{
            h.assertTrue(b.getHealth()<b.getMaxHealth(),"host never received delayed damage");
            h.assertTrue(BodyManager.hasBody(b),"no native reaction");
            var marks=BloodMarks.data(b).getList("Marks",10);
            h.assertTrue(!marks.isEmpty() && marks.getCompound(0).getString("Kind").equals("stab"),"missing puncture");
            h.assertTrue(!b.getPersistentData().getList(Bleeding.KEY,10).isEmpty(),"puncture did not bleed");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=70,batch="combatBalance")
    public static void ordinaryBladeHitKeepsFooting(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
        b.setPos(b.getX(),b.getY(),b.getZ()-.48);
        double floor=b.getY();
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        for (int tick=4;tick<=20;tick++) h.runAfterDelay(tick,()->{
            h.assertTrue(b.getY()<floor+.08,"grounded defender jumped after an ordinary cut");
            h.assertTrue(b.getDeltaMovement().y<.1,"ordinary cut added upward knockback");
        });
        h.runAfterDelay(14,()->h.assertTrue(b.getHealth()<b.getMaxHealth(),"test missed the defender"));
        for (int i=13;i<=41;i++) h.runAfterDelay(i,()->{
            h.assertTrue(!BodyManager.isRecoveringFromHit(b),"ordinary sword strike disabled locomotion at "+b.tickCount);
            h.assertTrue(BodyManager.drawnChest(b).y>b.getY()+.75,"defender collapsed");
        });
        h.runAfterDelay(43,h::succeed);
    }

    @GameTest(template="empty5x5",timeoutTicks=110,batch="exchange")
    public static void swordsCloseFromRangeAndTradeCuts(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        a.setPos(a.getX(),a.getY(),a.getZ()-.25);
        b.setPos(b.getX(),b.getY(),b.getZ()+.25);
        double floor=a.getY();
        int[] cuts={0,0};
        BladeMotion[] last={BladeMotion.STOP,BladeMotion.STOP};
        Zombie[] fighters={a,b};
        for(Zombie mob:fighters) {
            mob.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
            mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
            mob.setHealth(100);
        }
        h.runAfterDelay(3,()->{
            a.setNoAi(false);
            b.setNoAi(false);
            a.setTarget(b);
            b.setTarget(a);
            a.doHurtTarget(b);
            h.assertTrue(Duels.current(a).cuts(),"sword thrust from outside cutting distance");
        });
        for(int tick=4;tick<=84;tick++) h.runAfterDelay(tick,()->{
            for(int i=0;i<2;i++) {
                Zombie mob=fighters[i];
                var move=Duels.current(mob);
                h.assertTrue(!move.attacks() || move==BladeMotion.SWING || move==BladeMotion.RIPOSTE,
                        "sword switched away from overhead cuts");
                if (move.cuts() && move!=last[i]) cuts[i]++;
                last[i]=move;
                h.assertTrue(mob.getY()<floor+.12,"fighter hopped during exchange at "+mob.tickCount);
            }
        });
        h.runAfterDelay(85,()->{
            h.assertTrue(cuts[0]>=2 && cuts[1]>=2,"missing exchanges: "+cuts[0]+"/"+cuts[1]);
            h.assertTrue(a.getHealth()<100 || b.getHealth()<100,"neither sword connected");
            h.assertTrue(a.distanceTo(b)<2,"fighters drifted out of range");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="weapons")
    public static void drownedDrivesTridentFromRange(GameTestHelper h) {
        checkWeapon(h,EntityType.DROWNED,Items.TRIDENT,1.80,BladeMotion.SPEAR);
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="weapons")
    public static void vindicatorChopsAtCloseRange(GameTestHelper h) {
        checkWeapon(h,EntityType.VINDICATOR,Items.IRON_AXE,1.30,BladeMotion.CHOP);
    }

    private static void checkWeapon(GameTestHelper h,EntityType<? extends net.minecraft.world.entity.Mob> type,
                                    net.minecraft.world.item.Item item,double distance,BladeMotion expected) {
        var target=fighter(h,3);
        var attacker=h.spawn(type,new BlockPos(2,1,1));
        attacker.setNoAi(true);
        attacker.setOnGround(true);
        attacker.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(item));
        target.setPos(target.getX(),target.getY(),attacker.getZ()+distance);
        h.runAfterDelay(4,()->{
            attacker.doHurtTarget(target);
            h.assertTrue(Duels.current(attacker)==expected,"incorrect attack for "+item);
        });
        h.runAfterDelay(19,()->{
            h.assertTrue(target.getHealth()<target.getMaxHealth(),item+" did not connect");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=35,batch="bladeSeparation")
    public static void severedArmKeepsItsIncisionAndReleasesWeapon(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        h.runAfterDelay(4,()->{
            var option=DismembermentOptions.setting(DismembermentOptions.Trigger.BLADE);
            var previous=option.get();
            try {
                option.set(DismembermentOptions.Override.ON);
                var body=BodyManager.ensure(b,h.getLevel()).body;
                int upper=b.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT ? Skeleton.R_UARM : Skeleton.L_UARM;
                int arm=upper+1;
                double[] local={upper==Skeleton.R_UARM?.375:-.375,-.45,-.125};
                var point=Bleeding.world(body.renderState(),arm,local);
                var wound=new Wounds.Entry(arm,point,local,new double[]{0,0,1});
                Bleeding.blade(b,body,arm,local,10,new net.minecraft.world.phys.Vec3(3,0,0));
                Duels.begin(b,a,BladeMotion.SWING);
                int cut=BladeContact.cutPart(arm,local[1],.11,12,.9,10);
                h.assertTrue(Dismemberment.cut(b,cut,b.damageSources().mobAttack(a),wound),"arm stayed attached");
                h.assertTrue((body.severedMask()&(1<<arm))!=0 && b.getMainHandItem().isEmpty(),"grip stayed attached");
                h.assertTrue(Duels.current(b)==BladeMotion.STOP && !BladeContact.embedded(b),"action survived separation");
                var wounds=b.getPersistentData().getList(Bleeding.KEY,10);
                h.assertTrue(wounds.size()==2,"duplicate detached wound "+wounds.size());
                var entry=wounds.getCompound(0);
                h.assertTrue(entry.getBoolean("Cut") && entry.getInt("Part")==arm
                        && Math.abs(entry.getDouble("Y")-local[1])<1e-6,"incision left the detached limb");
                h.succeed();
            } finally { option.set(previous); }
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="jointRecovery")
    public static void nativeLoadAccumulatesAndRelaxesLocally(GameTestHelper h) {
        Zombie b=fighter(h,2);
        h.runAfterDelay(4,()->{
            var body=BodyManager.ensure(b,h.getLevel()).body;
            var at=body.shoulderMc(false);
            body.weaponImpulse(Skeleton.R_UARM,at,new double[]{0,-3,2},.8);
            h.assertTrue(body.jointGive(Skeleton.R_UARM)>.7 && body.jointGive(Skeleton.R_LARM)>.4
                    && body.jointGive(Skeleton.L_UARM)==0,"arm control spread to other side");
            double first=body.recordStrike(.45), second=body.recordStrike(.45), third=body.recordStrike(.45);
            h.assertTrue(second>first && third>=1.1,"successive blows did not accumulate");
        });
        h.runAfterDelay(23,()->{
            var body=BodyManager.ensure(b,h.getLevel()).body;
            h.assertTrue(body.finite() && body.jointGive(Skeleton.R_UARM)==0,"arm stayed limp");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=55,batch="bladeResistance")
    public static void axeChecksThenWithdrawsFromOneWound(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        b.setPos(b.getX(),b.getY(),b.getZ()-.58);
        b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(80);
        b.setHealth(80);
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(14,()->{
            h.assertTrue(BladeContact.embedded(b),"axe did not catch");
            var wounds=b.getPersistentData().getList(Bleeding.KEY,10);
            h.assertTrue(wounds.size()==1,"wrong entry wound count");
            int part=wounds.getCompound(0).getInt("Part");
            var body=BodyManager.ensure(b,h.getLevel()).body;
            h.assertTrue(body.jointGive(part)>.1,"impact did not unload struck joint");
            h.assertTrue(body.jointGive(Skeleton.L_SHIN)==0,"unrelated leg lost control");
        });
        h.runAfterDelay(21,()->{
            h.assertTrue(!BladeContact.embedded(b),"axe remained pinned after extraction");
            var wounds=b.getPersistentData().getList(Bleeding.KEY,10);
            h.assertTrue(wounds.size()==1 && wounds.getCompound(0).getInt("Reopened")>0,"blade did not reopen same incision "+wounds);
        });
        h.runAfterDelay(27,()->{
            var body=BodyManager.ensure(b,h.getLevel()).body;
            h.assertTrue(body.finite() && body.jointGive(Skeleton.HEAD)==0,"joint never recovered");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="arrowFooting")
    public static void arrowKeepsSwordsmanGrounded(GameTestHelper h) {
        checkArrowFooting(h, true, 0);
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="arrowFooting")
    public static void arrowKeepsUnarmedMobGrounded(GameTestHelper h) {
        checkArrowFooting(h, false, 0);
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="arrowFooting")
    public static void punchAddsOnlyHorizontalKnockback(GameTestHelper h) {
        checkArrowFooting(h, true, 1);
    }

    private static void checkArrowFooting(GameTestHelper h, boolean armed, int punch) {
        Zombie target = fighter(h, 2);
        if (!armed) target.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        // Align the head too. Otherwise vanilla turns the torso and the arrow can hit an arm instead.
        target.setYHeadRot(180);
        target.yHeadRotO = 180;
        // Keep vanilla movement and gravity running. A NoAI target hides the vertical impulse.
        target.goalSelector.removeAllGoals(goal -> true);
        target.targetSelector.removeAllGoals(goal -> true);
        target.setNoAi(false);
        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        var shooter = h.spawn(EntityType.SKELETON, new BlockPos(2, 1, 0));
        shooter.setNoAi(true);
        h.startSequence().thenExecuteAfter(5, () -> {
            double floor = target.getY(), previousY = target.getDeltaMovement().y, startZ = target.getZ();
            var chest = BodyManager.drawnChest(target);
            var bow = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW);
            if (punch > 0) bow.enchant(h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.PUNCH), punch);
            var arrow = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), shooter, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), bow);
            arrow.setPos(chest.x, chest.y, chest.z - 1.6);
            arrow.setDeltaMovement(0, 0, 2.5);
            h.getLevel().addFreshEntity(arrow);
            arrow.tick();
            h.assertTrue(target.isAlive() && target.getHealth() < target.getMaxHealth()
                    && BodyManager.hasBody(target) && Wounds.has(target), "missing physical arrow hit");
            var velocity = target.getDeltaMovement();
            h.assertTrue(Math.abs(velocity.y - previousY) < 1e-5, "arrow lifted target " + velocity);
            h.assertTrue(velocity.z > .35 + .55 * punch, "lost horizontal knockback " + velocity);
            var host = BodyManager.ensure(target, h.getLevel());
            var body = host.body;
            double hips = body.hipsMc()[1];
            var entry = Wounds.entry(body.renderState(), chest.add(0, 0, -1.6), chest, body.size());
            h.assertTrue(entry != null && entry.part() == Skeleton.BODY, "arrow missed the chest");
            for (int i = 1; i <= 12; i++) {
                int tick = i;
                h.runAfterDelay(tick, () -> {
                    h.assertTrue(Math.abs(target.getY() - floor) < .01, "feet moved vertically at " + tick);
                    h.assertTrue(BodyManager.hasBody(target) && BodyManager.ensure(target, h.getLevel()) == host,
                            "arrow target lost its physical body at " + tick);
                    double rise = body.hipsMc()[1] - hips;
                    h.assertTrue(rise < .08 && rise > -.28, "pelvis jumped by " + rise + " at " + tick);
                    if (tick == 12) {
                        double retreat = Math.min(target.getZ(), body.hipsMc()[2]) - startZ;
                        h.assertTrue(retreat > .75 + .5 * punch, "arrow did not drive a backstep " + retreat);
                        double gap = handToWound(body.renderState(), entry);
                        h.assertTrue(gap < .30, "no reach toward the moving arrow entry, hand distance " + gap);
                    }
                });
            }
            h.runAfterDelay(30, () -> {
                var pose = BodyManager.bloodPose(target);
                h.assertTrue(pose != null && !host.reachingForWound() && handToWound(pose, entry) > .35,
                        "hand stayed locked to the arrow wound");
                h.succeed();
            });
        });
    }

    /** Adult fixture. Measure the centres of the last three pixels of each forearm. */
    private static double handToWound(double[] pose, Wounds.Entry entry) {
        var wound = HostEnvironment.vector(Bleeding.world(pose, entry.part(), entry.local()));
        var left = HostEnvironment.vector(Bleeding.world(pose, Skeleton.L_LARM, new double[]{-6.0 / 16, -10.5 / 16, 0}));
        var right = HostEnvironment.vector(Bleeding.world(pose, Skeleton.R_LARM, new double[]{6.0 / 16, -10.5 / 16, 0}));
        return Math.min(left.distanceTo(wound), right.distanceTo(wound));
    }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="combatBalance")
    public static void crossbowStrafeCanReverseWhileShooting(GameTestHelper h) {
        strafe(h,false);
    }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="combatBalance")
    public static void crossbowCanFinishStepWhenTargetChanges(GameTestHelper h) {
        strafe(h,true);
    }

    private static void strafe(GameTestHelper h, boolean dropTarget) {
        Zombie archer=fighter(h,1);
        var target=h.spawn(EntityType.COW,new BlockPos(2,1,4));
        target.setNoAi(true);
        archer.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.CROSSBOW));
        target.setInvulnerable(dropTarget);
        archer.setTarget(target);
        archer.setAggressive(true);
        double start=archer.getX();
        for(int i=4;i<90;i++) {
            int tick=i;
            h.runAfterDelay(i,()->{
                archer.setOnGround(true);
                archer.setPos(archer.getX()+(tick%20<10?.11:-.11),archer.getY(),archer.getZ());
                if(dropTarget && tick==74) archer.setTarget(null);
                if((!dropTarget || tick<74) && tick%20==6) {
                    var arrow=new net.minecraft.world.entity.projectile.Arrow(h.getLevel(),archer, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CROSSBOW));
                    arrow.setDeltaMovement(0,.02,3);
                    h.getLevel().addFreshEntity(arrow);
                }
                h.assertTrue(!BodyManager.isRecoveringFromHit(archer),"shooter fell on tick "+tick);
                h.assertTrue(BodyManager.drawnChest(archer).y>archer.getY()+.75,"shooter collapsed");
            });
        }
        h.runAfterDelay(90,()->{
            h.assertTrue(Math.abs(archer.getX()-start)<3,"uncontrolled strafe drift");
            h.succeed();
        });
    }
}
