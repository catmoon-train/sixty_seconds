package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.island.IslandEncounters;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.*;
import java.util.EnumSet;

/** 固定瞄准点、有限弹药和共用工作预算；海盗武器只在服务端结算一次。 */
public final class PirateCombat {
    private PirateCombat() {}
    public static final class RangedGoal extends Goal {
        private final SixtySecondsNpcEntity npc;
        public RangedGoal(SixtySecondsNpcEntity npc) { this.npc=npc; setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK)); }
        @Override public boolean canUse() {
            return npc.pirateRole().ranged() && npc.getPersistentData().getInt("60sPirateAmmo")>0 && npc.getTarget()!=null;
        }
        @Override public void tick() {
            var target=npc.getTarget(); if(target==null) return;
            npc.getLookControl().setLookAt(target,20,20);
            if(npc.isPassenger()) return;
            if(npc.distanceToSqr(target)>npc.pirateRole().range*npc.pirateRole().range*.6
                    && npc.level() instanceof ServerLevel level) AiWorkBudget.navigate(level,npc,target.position(),1);
            else npc.getNavigation().stop();
        }
    }
    public static void tick(ServerLevel level,SixtySecondsNpcEntity npc) {
        PirateRole role=npc.pirateRole(); var tag=npc.getPersistentData(); long now=level.getGameTime();
        if(npc.getVehicle() instanceof OceanEventVesselEntity boat && !boat.raider()) {npc.setTarget(null);npc.setAiming(false);return;}
        if(!role.ranged() && npc.getVehicle() instanceof OceanEventVesselEntity && npc.getTarget() instanceof ServerPlayer p
                && SixtySecondsMonsterEntity.isValidPrey(p) && npc.distanceToSqr(p)<16 && npc.hasLineOfSight(p)
                && !IslandEncounters.protectedWater(level,p.blockPosition()) && !SixtySecondsAreaLevels.isSafeZone(level,p.blockPosition())
                && now>=tag.getLong("60sNextMelee")) {
            tag.putLong("60sNextMelee",now+40);npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            SixtySecondsHealthSystem.applyInjury(p,null,role.injury);
        }
        if(!role.ranged() || tag.getInt("60sPirateAmmo")<=0) { npc.setAiming(false); return; }
        if(!(npc.getTarget() instanceof ServerPlayer target) || !SixtySecondsMonsterEntity.isValidPrey(target)
                || npc.distanceToSqr(target)>role.range*role.range || !npc.hasLineOfSight(target)
                || IslandEncounters.protectedWater(level,target.blockPosition())
                || SixtySecondsAreaLevels.isSafeZone(level,target.blockPosition())) {
            npc.setAiming(false); tag.remove("60sAimAt"); return;
        }
        long release=tag.getLong("60sAimAt");
        if(release==0) {
            if(now<tag.getLong("60sNextShot") || (npc.tickCount+npc.getId())%10!=0
                    || !AiWorkBudget.take(level,TickWorkBudget.Work.CAST_START)) return;
            Vec3 aim=target.getBoundingBox().getCenter();
            tag.putDouble("60sAimX",aim.x); tag.putDouble("60sAimY",aim.y); tag.putDouble("60sAimZ",aim.z);
            tag.putLong("60sAimAt",now+(role==PirateRole.GRENADIER?40:24)); npc.setAiming(true);
            if(role==PirateRole.GRENADIER) target.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sixty_seconds.sea.grenade_warning"),true);
            return;
        }
        if(now<release) {
            if(role==PirateRole.GRENADIER && now%5==0 && AiWorkBudget.take(level,TickWorkBudget.Work.PARTICLE_PACKET))
                level.sendParticles(ParticleTypes.FLAME,tag.getDouble("60sAimX"),tag.getDouble("60sAimY")-.5,tag.getDouble("60sAimZ"),4,.8,.05,.8,0);
            return;
        }
        if(!AiWorkBudget.take(level,TickWorkBudget.Work.CAST_RELEASE)) return;
        npc.setAiming(false); tag.remove("60sAimAt"); tag.putLong("60sNextShot",now+role.cooldown);
        tag.putInt("60sPirateAmmo",tag.getInt("60sPirateAmmo")-1);
        Vec3 start=npc.getEyePosition(), end=new Vec3(tag.getDouble("60sAimX"),tag.getDouble("60sAimY"),tag.getDouble("60sAimZ"));
        var wall=level.clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,npc));
        if(wall.getType()!=HitResult.Type.MISS) end=wall.getLocation();
        level.playSound(null,npc.blockPosition(),role==PirateRole.CROSSBOWMAN?SoundEvents.CROSSBOW_SHOOT:SoundEvents.FIREWORK_ROCKET_BLAST,SoundSource.HOSTILE,.6F,1.3F);
        if(role==PirateRole.GRENADIER) {
            if(AiWorkBudget.take(level,TickWorkBudget.Work.PARTICLE_PACKET)) level.sendParticles(ParticleTypes.EXPLOSION,end.x,end.y,end.z,1,0,0,0,0);
            for(var player:level.players()) if(player.distanceToSqr(end)<9 && SixtySecondsMonsterEntity.isValidPrey(player)
                    && !IslandEncounters.protectedWater(level,player.blockPosition()) && !SixtySecondsAreaLevels.isSafeZone(level,player.blockPosition())
                    && npc.hasLineOfSight(player)) SixtySecondsHealthSystem.applyInjury(player,null,role.injury);
        } else {
            // 近处 NPC/船员挡住射线时不开穿透枪；不沿整条弹道重复查询。
            double closest=Double.MAX_VALUE; net.minecraft.world.entity.LivingEntity hit=null;
            for(var mob:level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(start,end).inflate(.35),e->e!=npc && e.isAlive())) {
                var point=mob.getBoundingBox().inflate(.18).clip(start,end);
                if(point.isPresent() && start.distanceToSqr(point.get())<closest) { closest=start.distanceToSqr(point.get()); hit=mob; }
            }
            if(hit==target && level.getRandom().nextFloat()<.80F) SixtySecondsHealthSystem.applyInjury(target,null,role.injury);
            Vec3 delta=end.subtract(start);
            for(int i=1;i<=6;i++) {
                if(!AiWorkBudget.take(level,TickWorkBudget.Work.PARTICLE_PACKET)) break;
                Vec3 p=start.add(delta.scale(i/6.0));level.sendParticles(ParticleTypes.CRIT,p.x,p.y,p.z,1,0,0,0,0);
            }
        }
    }
}
