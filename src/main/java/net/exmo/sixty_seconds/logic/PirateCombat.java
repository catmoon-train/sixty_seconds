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
    public static int magazine(PirateRole role) {
        return switch(role) {case CROSSBOWMAN,GRENADIER->1;case SHOTGUNNER->2;case RIFLEMAN->5;default->6;};
    }
    public static int reloadTicks(PirateRole role) {return role==PirateRole.SHOTGUNNER?80:role==PirateRole.CROSSBOWMAN?60:50;}
    public static boolean consumeRound(net.minecraft.nbt.CompoundTag state) {
        int ammo=state.getInt("60sPirateAmmo"),clip=state.getInt("60sPirateClip");
        if(ammo<=0 || clip<=0) return false;
        state.putInt("60sPirateAmmo",ammo-1);state.putInt("60sPirateClip",clip-1);return true;
    }
    public static void reload(net.minecraft.nbt.CompoundTag state,PirateRole role) {
        state.putInt("60sPirateClip",Math.max(0,Math.min(magazine(role),state.getInt("60sPirateAmmo"))));
    }
    public static final class RangedGoal extends Goal {
        private final SixtySecondsNpcEntity npc;
        public RangedGoal(SixtySecondsNpcEntity npc) { this.npc=npc; setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK)); }
        @Override public boolean canUse() {
            return npc.pirateRole().ranged() && !npc.getPersistentData().getBoolean("60sMeleeFallback")
                    && npc.getPersistentData().getInt("60sPirateAmmo")>0 && npc.getTarget()!=null;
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
        if(OceanPirateTactics.tick(level,npc)) {npc.setAiming(false);return;}
        if(role.ranged() && tag.getInt("60sPirateAmmo")<=0) {
            if(!tag.getBoolean("60sMeleeFallback")) {
                tag.putBoolean("60sMeleeFallback",true);npc.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            }
            npc.setAiming(false);npc.setWeaponState(5);return;
        }
        if(role.ranged() && !tag.contains("60sPirateClip")) tag.putInt("60sPirateClip",magazine(role));
        if(role.ranged() && tag.getInt("60sPirateClip")<=0) {
            npc.setAiming(false);npc.setWeaponState(2);tag.remove("60sAimAt");
            if(!tag.contains("60sReloadAt")) tag.putLong("60sReloadAt",now+reloadTicks(role));
            if(now<tag.getLong("60sReloadAt")) return;
            reload(tag,role);tag.remove("60sReloadAt");npc.setWeaponState(0);
        }
        if(npc.getVehicle() instanceof OceanEventVesselEntity boat && !boat.raider()) {npc.setTarget(null);npc.setAiming(false);return;}
        if(!role.ranged() && npc.getVehicle() instanceof OceanEventVesselEntity && npc.getTarget() instanceof ServerPlayer p
                && SixtySecondsMonsterEntity.isValidPrey(p) && npc.distanceToSqr(p)<16 && npc.hasLineOfSight(p)
                && !IslandEncounters.protectedWater(level,p.blockPosition()) && !SixtySecondsAreaLevels.isSafeZone(level,p.blockPosition())
                && now>=tag.getLong("60sNextMelee")) {
            tag.putLong("60sNextMelee",now+40);npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            SixtySecondsHealthSystem.applyNpcInjury(p,role.injury);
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
            npc.setWeaponState(1);
            if(role==PirateRole.GRENADIER) target.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sixty_seconds.sea.grenade_warning"),true);
            return;
        }
        if(now<release) {
            if(role==PirateRole.GRENADIER && now%5==0 && AiWorkBudget.take(level,TickWorkBudget.Work.PARTICLE_PACKET))
                level.sendParticles(ParticleTypes.FLAME,tag.getDouble("60sAimX"),tag.getDouble("60sAimY")-.5,tag.getDouble("60sAimZ"),4,.8,.05,.8,0);
            return;
        }
        if(!AiWorkBudget.take(level,TickWorkBudget.Work.CAST_RELEASE)) return;
        if(role==PirateRole.GRENADIER && !AiWorkBudget.take(level,TickWorkBudget.Work.PROJECTILE)) return;
        if(!consumeRound(tag)) return;
        npc.setAiming(false); tag.remove("60sAimAt"); tag.putLong("60sNextShot",now+role.cooldown);
        npc.setWeaponState(0);
        Vec3 start=npc.getEyePosition(), end=new Vec3(tag.getDouble("60sAimX"),tag.getDouble("60sAimY"),tag.getDouble("60sAimZ"));
        var wall=level.clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,npc));
        if(wall.getType()!=HitResult.Type.MISS) end=wall.getLocation();
        level.playSound(null,npc.blockPosition(),role==PirateRole.CROSSBOWMAN?SoundEvents.CROSSBOW_SHOOT:SoundEvents.FIREWORK_ROCKET_BLAST,SoundSource.HOSTILE,.6F,1.3F);
        if(role==PirateRole.GRENADIER) {
            var grenade=net.exmo.sixty_seconds.registry.ModEntities.SIXTY_SECONDS_GRENADE.create(level);
            if(grenade==null) return;
            grenade.setOwner(npc);grenade.setPos(start.x,start.y,start.z);
            grenade.setItem(new net.minecraft.world.item.ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_PIPE_BOMB));
            grenade.getPersistentData().putBoolean("60sNpcGrenade",true);grenade.getPersistentData().putInt("60sNpcInjury",role.injury);
            if(tag.hasUUID(OceanEventDirector.EVENT)) grenade.getPersistentData().putUUID(OceanEventDirector.EVENT,tag.getUUID(OceanEventDirector.EVENT));
            Vec3 delta=end.subtract(start);double time=Math.max(10,Math.min(25,delta.length()*1.3));
            grenade.setDeltaMovement(delta.scale(1/time).add(0,.015*(time-1),0));
            if(level.addFreshEntity(grenade) && tag.hasUUID(OceanEventDirector.EVENT)) OceanEventDirector.record(level,tag.getUUID(OceanEventDirector.EVENT)).getCompound("entities").putUUID("projectile/"+grenade.getUUID(),grenade.getUUID());
        } else {
            // 近处 NPC/船员挡住射线时不开穿透枪；不沿整条弹道重复查询。
            double closest=Double.MAX_VALUE; net.minecraft.world.entity.LivingEntity hit=null;
            for(var mob:level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(start,end).inflate(.35),e->e!=npc && e.isAlive())) {
                var point=mob.getBoundingBox().inflate(.18).clip(start,end);
                if(point.isPresent() && start.distanceToSqr(point.get())<closest) { closest=start.distanceToSqr(point.get()); hit=mob; }
            }
            double falloff=role==PirateRole.SHOTGUNNER?Math.max(.15,1-npc.distanceTo(target)/16.0):Math.max(.35,1-npc.distanceTo(target)/(role.range*2.0));
            if(hit==target && level.getRandom().nextDouble()<.8*falloff) SixtySecondsHealthSystem.applyNpcInjury(target,Math.max(1,(int)(role.injury*falloff)));
            Vec3 delta=end.subtract(start);
            for(int i=1;i<=6;i++) {
                if(!AiWorkBudget.take(level,TickWorkBudget.Work.PARTICLE_PACKET)) break;
                Vec3 p=start.add(delta.scale(i/6.0));level.sendParticles(ParticleTypes.CRIT,p.x,p.y,p.z,1,0,0,0,0);
            }
        }
    }
}
