package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import java.util.*;

/** Event-specific tactics share the same crew budget and persisted wave ledger. */
public final class OceanPirateTactics {
    private OceanPirateTactics() {}
    public static void interrupted(SixtySecondsNpcEntity npc) {
        var t=npc.getPersistentData();
        t.putLong("60sInterrupted",npc.level().getGameTime());
        t.remove("60sRepairAt");
        if(t.contains("60sSignalAt") && npc.level() instanceof ServerLevel l && t.hasUUID(OceanEventDirector.EVENT)) {
            var r=OceanEventDirector.record(l,t.getUUID(OceanEventDirector.EVENT));
            r.putInt("waves",r.getInt("wave"));r.putBoolean("signalBroken",true);t.remove("60sSignalAt");
        }
    }
    public static boolean canDisembark(ServerLevel l,SixtySecondsNpcEntity npc,ServerPlayer target) {
        if(!npc.hasLineOfSight(target) || npc.distanceToSqr(target)>16) return false;
        Vec3 side=npc.position().add(target.position().subtract(npc.position()).normalize().scale(.7));
        var at=net.minecraft.core.BlockPos.containing(side);
        if(!l.hasChunkAt(at) || !l.getWorldBorder().isWithinBounds(at)) return false;
        // Never teleport onto a moving deck. A swimmer or an unobstructed solid landing may be approached.
        return l.noCollision(npc,npc.getBoundingBox().move(side.subtract(npc.position())))
                && (target.isInWater() || !l.getBlockState(at.below()).getCollisionShape(l,at.below()).isEmpty());
    }
    public static boolean tick(ServerLevel l,SixtySecondsNpcEntity npc) {
        var t=npc.getPersistentData();
        if(!t.hasUUID(OceanEventDirector.EVENT)) return false;
        var r=OceanEventDirector.record(l,t.getUUID(OceanEventDirector.EVENT));long now=l.getGameTime();
        if(r.getBoolean("peace") || r.getBoolean("escaped")) {npc.setTarget(null);return true;}
        if(npc.pirateRole()==PirateRole.HELMSMAN && npc.getVehicle() instanceof OceanEventVesselEntity boat
                && boat.engineHealth()>0 && boat.engineHealth()<65 && t.getInt("60sRepairs")<2) {
            if(!t.contains("60sRepairAt") && now-t.getLong("60sInterrupted")>=60) {t.putLong("60sRepairAt",now+80);npc.setWeaponState(4);}
            else if(t.contains("60sRepairAt") && now>=t.getLong("60sRepairAt")) {boat.repairEngine(12);t.putInt("60sRepairs",t.getInt("60sRepairs")+1);t.remove("60sRepairAt");npc.setWeaponState(0);}
        }
        if(npc.pirateRole()==PirateRole.CAPTAIN && r.getInt("wave")<r.getInt("waves") && !r.getBoolean("signalBroken")) {
            if(!t.getBoolean("60sSignaled") && !t.contains("60sSignalAt") && npc.tickCount>80) {
                t.putLong("60sSignalAt",now+100);npc.setWeaponState(3);
                for(var p:l.players()) if(p.distanceToSqr(npc)<64*64) p.displayClientMessage(net.minecraft.network.chat.Component.translatable("sea.play.captain_signal"),true);
            } else if(t.contains("60sSignalAt") && now>=t.getLong("60sSignalAt")) {
                t.remove("60sSignalAt");t.putBoolean("60sSignaled",true);r.putBoolean("captainSignal",true);r.putLong("nextWave",Math.min(r.getLong("nextWave"),OceanEventDirector.clock(l)+160));npc.setWeaponState(0);
            }
        }
        if(r.getInt("type")==47 && !r.getBoolean("rivalryEnded")) {
            SixtySecondsNpcEntity rival=null;
            for(String key:r.getCompound("entities").getAllKeys()) if(key.startsWith("enemy/")) {
                var e=l.getEntity(r.getCompound("entities").getUUID(key));
                if(e instanceof SixtySecondsNpcEntity other && other.isAlive() && other!=npc
                        && other.getPersistentData().getInt("60sFaction")!=t.getInt("60sFaction")) {rival=other;break;}
            }
            if(rival!=null) {
                npc.setTarget(rival);
                if(npc.tickCount%20==0 && npc.getVehicle() instanceof OceanEventVesselEntity boat && boat.getFirstPassenger()==npc) boat.moveToward(rival.position(),.07);
                if(npc.distanceToSqr(rival)<20*20 && npc.hasLineOfSight(rival) && now%60==0) rival.hurt(npc.damageSources().mobAttack(npc),3);
                return true;
            }
            if(r.getInt("spawned")>=2 && r.getInt("arrivals")==0) {
                r.putBoolean("rivalryEnded",true);r.putBoolean("alliedWon",r.getBoolean("rivalryAccepted") && t.getInt("60sFaction")==r.getInt("alliedFaction"));r.putInt("waves",r.getInt("wave"));
            }
            if(r.getBoolean("rivalryAccepted") && t.getInt("60sFaction")==r.getInt("alliedFaction")) {npc.setTarget(null);return true;}
        }
        if(r.getInt("type")==47 && r.getBoolean("rivalryAccepted") && t.getInt("60sFaction")==r.getInt("alliedFaction")) {npc.setTarget(null);return true;}
        if(npc.getHealth()<npc.getMaxHealth()*.25 && npc.pirateRole()==PirateRole.SCAVENGER) {
            if(npc.getTarget()!=null) {
                Vec3 away=npc.position().subtract(npc.getTarget().position()).normalize().scale(8).add(npc.position());
                if(npc.tickCount%20==0 && npc.getVehicle() instanceof OceanEventVesselEntity boat) boat.moveToward(away,.08);
                else AiWorkBudget.navigate(l,npc,away,1.1);
            }
            npc.setTarget(null);return true;
        }
        return t.contains("60sSignalAt") || t.contains("60sRepairAt");
    }
    public static void captainDied(ServerLevel l,SixtySecondsNpcEntity npc) {
        if(npc.pirateRole()!=PirateRole.CAPTAIN || !npc.getPersistentData().hasUUID(OceanEventDirector.EVENT)) return;
        var r=OceanEventDirector.record(l,npc.getPersistentData().getUUID(OceanEventDirector.EVENT));
        r.putInt("waves",r.getInt("wave"));r.putBoolean("signalBroken",true);
    }
}
