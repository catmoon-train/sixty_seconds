package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.*;
import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import java.util.*;

/** Finite water interceptions. No deferred land spawn queue, no shelter-door damage. */
public final class OceanNightRaid {
    public static final String TAG="60sOceanNightRaid";
    private OceanNightRaid() {}
    public static int crewLimit(int day) {return day<=3?2:day<8?4:6;}
    public static boolean expired(ServerLevel level,net.minecraft.world.entity.Entity entity) {
        return !SixtySeconds.isOcean(level) || !EncounterState.playing(level)
                || !SixtySecondsDayCycle.isNight(EncounterState.data(level),level.getGameTime())
                || !EncounterState.current(entity,EncounterState.book(level))
                || entity.getPersistentData().getInt(EncounterState.DAY)!=EncounterState.data(level).dayNumber;
    }
    private static CompoundTag book(ServerLevel level) {
        var root=EncounterState.book(level);if(!root.contains(TAG)) root.put(TAG,new CompoundTag());return root.getCompound(TAG);
    }
    public static void tick(ServerLevel level) {
        if(!SixtySeconds.isOcean(level) || level.getGameTime()%40!=0) return;
        var rules=EncounterState.rules(level);var data=EncounterState.data(level);
        if(!EncounterState.playing(level) || !rules.pve() || rules.config()==null || !rules.config().rvEnabled) return;
        var root=book(level);long now=level.getGameTime();
        for(var team:data.teams.values()) {
            String key="t"+team.teamId;
            if(!root.contains(key)) root.put(key,new CompoundTag());var state=root.getCompound(key);
            var entities=state.getCompound("entities");
            if(!state.contains("entities")) state.put("entities",entities);
            if(!SixtySecondsDayCycle.isNight(data,now) || state.getInt("day")!=data.dayNumber) {
                for(String slot:List.copyOf(entities.getAllKeys())) {var e=level.getEntity(entities.getUUID(slot));if(e!=null && e.getTags().contains(TAG)) e.discard();}
                entities.getAllKeys().clear();state.putInt("day",data.dayNumber);state.putInt("spawned",0);state.remove("next");
                continue;
            }
            var rv=SixtySecondsRvSystem.getTeamRv(level,team);if(rv==null || !rv.isRescueBoat()) continue;
            var members=level.players().stream().filter(p->team.members.contains(p.getUUID()) && SixtySecondsMonsterEntity.isValidPrey(p) && p.distanceToSqr(rv)<96*96).toList();
            if(members.isEmpty()) continue;
            int alive=0;
            for(String slot:List.copyOf(entities.getAllKeys())) {
                var e=level.getEntity(entities.getUUID(slot));
                if(e==null) {alive++;continue;} // Unloaded participants still own their finite slot.
                if(!e.isAlive()) {entities.remove(slot);continue;}
                if(e instanceof SixtySecondsNpcEntity npc) {alive++;if(npc.distanceToSqr(rv)>128*128) {npc.discard();entities.remove(slot);}}
                if(e instanceof Boat boat && boat.getFirstPassenger() instanceof SixtySecondsNpcEntity) {
                    double distance=boat.distanceToSqr(rv);
                    if(distance<=25) {
                        boat.setDeltaMovement(0,boat.getDeltaMovement().y,0);rv.damageMarineBase(4);
                        if(now%200==0) for(var p:members) p.displayClientMessage(Component.translatable("sea.boat.under_attack",rv.hatchHealth(),rv.vehicleHealth()),true);
                    } else {
                        var direction=rv.position().subtract(boat.position()).multiply(1,0,1).normalize();
                        var ahead=boat.blockPosition().offset((int)Math.signum(direction.x)*3,0,(int)Math.signum(direction.z)*3);
                        if(level.hasChunkAt(ahead) && level.getFluidState(ahead.below()).is(FluidTags.WATER)) boat.setDeltaMovement(direction.scale(.17).add(0,boat.getDeltaMovement().y,0));
                    }
                }
            }
            if(SixtySecondsDayCycle.isSleepWindow(data,now) || alive>=crewLimit(data.dayNumber)
                    || state.getInt("spawned")>=crewLimit(data.dayNumber) || now<state.getLong("next")) continue;
            state.putLong("next",now+1200);
            if(level.getRandom().nextDouble()>.65) continue;
            BlockPos spot=waterSpot(level,rv.blockPosition());if(spot==null) continue;
            Boat boat=EntityType.BOAT.create(level);if(boat==null) continue;
            boat.setPos(spot.getX()+.5,spot.getY(),spot.getZ()+.5);boat.addTag(TAG);EncounterState.mark(level,boat);
            if(!level.addFreshEntity(boat)) continue;
            int spawned=state.getInt("spawned");int crew=Math.min(2,crewLimit(data.dayNumber)-spawned);
            for(int i=0;i<crew;i++) {
                var npc=SixtySecondsNpcSpawner.spawnAt(level,spot.above(),SixtySecondsNpcEntity.Variant.PIRATE,0,"default",0,-1);
                if(npc==null) continue;
                npc.addTag(TAG);npc.addTag(SixtySecondsDefenseSystem.ASSAULT_TAG);EncounterState.mark(level,npc);
                npc.setPirateRole(data.dayNumber<=3?PirateRole.SCAVENGER:i==0?PirateRole.CROSSBOWMAN:PirateRole.BOARDER,data.dayNumber);
                if(!npc.startRiding(boat,true)) {npc.discard();continue;}
                entities.putUUID("crew/"+(spawned++),npc.getUUID());
            }
            if(boat.getPassengers().isEmpty()) boat.discard();
            else {entities.putUUID("boat/"+boat.getUUID(),boat.getUUID());for(var p:members) p.displayClientMessage(Component.translatable("sea.boat.pirates_incoming"),false);}
            state.putInt("spawned",spawned);
        }
    }
    private static BlockPos waterSpot(ServerLevel level,BlockPos center) {
        for(int i=0;i<12;i++) {
            double angle=level.random.nextDouble()*Math.PI*2;int radius=28+level.random.nextInt(12);
            var at=BlockPos.containing(center.getX()+Math.cos(angle)*radius,center.getY(),center.getZ()+Math.sin(angle)*radius);
            if(!level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)) continue;
            for(int dy=-3;dy<=3;dy++) {var p=at.above(dy);
                if(level.getFluidState(p.below()).is(FluidTags.WATER) && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) return p;
            }
        }
        return null;
    }
}
