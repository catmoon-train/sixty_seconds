package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySecondsPhase;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** One chat plus one actionbar per damage episode; repair rearms the notice. Saved with the round. */
public final class SixtySecondsRepairNotices {
    private SixtySecondsRepairNotices() {}
    public static void repaired(ServerLevel level,int team,String object,boolean full) {
        if(full) SixtySecondsState.get(level).encounters.getCompound("repairNotices").getCompound("t"+team).remove(object);
    }
    public static boolean firstDamage(CompoundTag state,String key,boolean damaged) {
        if(!damaged) {state.remove(key);return false;}
        if(state.getBoolean(key)) return false;state.putBoolean(key,true);return true;
    }
    private static void addRepair(List<Component> chat,List<Component> bars,String object,Object...args) {
        chat.add(Component.translatable("sea.repair."+object+"_notice",args));
        bars.add(Component.translatable("sea.repair."+object+"_actionbar"));
    }
    public static void tick(ServerLevel level) {
        var data=SixtySecondsState.get(level);
        if(data.phase!=SixtySecondsPhase.DAY || level.getGameTime()%20!=0) return;
        if(!data.encounters.contains("repairNotices")) data.encounters.put("repairNotices",new CompoundTag());
        var notices=data.encounters.getCompound("repairNotices");
        for(var team:data.teams.values()) {
            var online=level.players().stream().filter(p->team.members.contains(p.getUUID())).toList();
            if(online.isEmpty()) continue;
            String key="t"+team.teamId;
            if(!notices.contains(key)) notices.put(key,new CompoundTag());var state=notices.getCompound(key);
            List<Component> fresh=new ArrayList<>(),bars=new ArrayList<>();
            if(firstDamage(state,"shelter",team.doorHp<team.doorMaxHp || team.doorBroken)) addRepair(fresh,bars,"shelter",team.doorHp,team.doorMaxHp);
            var rv=SixtySecondsRvSystem.getTeamRv(level,team);
            if(rv!=null && rv.isRescueBoat()) {
                if(firstDamage(state,"hull",rv.vehicleHealth()<rv.maxVehicleHealth())) addRepair(fresh,bars,"hull",rv.vehicleHealth(),rv.maxVehicleHealth());
                if(firstDamage(state,"hatch",rv.hatchHealth()<100)) addRepair(fresh,bars,"hatch",rv.hatchHealth());
            }
            if(rv!=null && rv.isRescueBoat() && firstDamage(state,"fuel",rv.fuelTicks()<=0)) {
                fresh.add(Component.translatable("sea.boat.emergency"));bars.add(Component.translatable("sea.boat.emergency_actionbar"));
            }
            if(fresh.isEmpty()) continue;
            MutableComponent actionbar=Component.empty();
            for(var message:bars) {if(!actionbar.getString().isEmpty()) actionbar.append(" ");actionbar.append(message);}
            for(var p:online) {for(var message:fresh) p.displayClientMessage(message.copy().withStyle(net.minecraft.ChatFormatting.GOLD),false);p.displayClientMessage(actionbar,true);}
        }
    }
}
