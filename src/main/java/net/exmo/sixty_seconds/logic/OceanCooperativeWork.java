package net.exmo.sixty_seconds.logic;

import java.util.*;
import net.exmo.sixty_seconds.entity.OceanEventVesselEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;

/** Independent, saved work stations for a small set of encounters. Costs belong to each job. */
public final class OceanCooperativeWork {
    public static final int WORK=100, VALVE=101, UNAVAILABLE=102;
    private static final UUID SESSION=UUID.randomUUID();
    public record Task(int node,int step,boolean diving,String text) {}
    private static final List<Task> WRECK=List.of(new Task(0,1,false,"wreck_surface"),new Task(2,2,true,"wreck_dive"));
    private static final List<Task> CRANE=List.of(new Task(0,1,false,"crane_brace"),new Task(1,2,false,"crane_recover"));
    private static final List<Task> CONTROLS=List.of(new Task(0,1,false,"control_main"),new Task(1,1,false,"control_east"),new Task(2,1,false,"control_west"));
    private OceanCooperativeWork() {}
    static List<Task> tasks(CompoundTag r) {
        return switch(r.getInt("type")) {case 2->WRECK;case 4->CRANE;case 95,97->CONTROLS;default->List.of();};
    }
    static void initialize(CompoundTag r) {
        if(!tasks(r).isEmpty()) {r.putInt("cooperativeVersion",1);r.put("cooperativeWork",new CompoundTag());}
    }
    static boolean active(CompoundTag r) {return r.getInt("cooperativeVersion")==1 && r.getInt("step")==1 && !tasks(r).isEmpty();}
    static CompoundTag job(CompoundTag r,Task task) {return r.getCompound("cooperativeWork").getCompound(Integer.toString(task.node()));}
    static Task task(CompoundTag r,int node) {return tasks(r).stream().filter(t->t.node()==node).findFirst().orElse(null);}
    static boolean working(CompoundTag r) {return tasks(r).stream().anyMatch(t->job(r,t).hasUUID("worker"));}
    static boolean owns(CompoundTag r,UUID worker) {return tasks(r).stream().anyMatch(t->job(r,t).hasUUID("worker") && job(r,t).getUUID("worker").equals(worker));}
    static boolean available(CompoundTag r,Task task,UUID worker) {
        var j=job(r,task);return active(r) && !j.getBoolean("done") && !j.hasUUID("worker") && !owns(r,worker);
    }
    static boolean reserve(CompoundTag r,Task task,UUID worker,UUID scene,String team,String cost,int count,long now,UUID session) {
        if(!available(r,task,worker)) return false;
        var j=new CompoundTag();j.putUUID("worker",worker);j.putUUID("jobScene",scene);j.putUUID("session",session);
        j.putString("team",team);j.putString("escrowItem",cost);j.putInt("escrowCount",count);j.putLong("lastTick",now);
        r.getCompound("cooperativeWork").put(Integer.toString(task.node()),j);return true;
    }
    static int duration(CompoundTag r,Task t) {return Math.max(1,OceanEventDefinition.get(r.getInt("type")).steps().get(t.step()).seconds())*20;}
    static boolean advance(CompoundTag r,Task t,long now,UUID session) {
        var j=job(r,t);if(!j.hasUUID("worker") || !j.hasUUID("session") || !session.equals(j.getUUID("session"))) return false;
        long gap=now-j.getLong("lastTick");int elapsed=gap>=0 && gap<=40?(int)Math.min(20,gap):0;
        j.putLong("lastTick",now);j.putInt("workTicks",Math.min(duration(r,t),j.getInt("workTicks")+elapsed));
        return j.getInt("workTicks")>=duration(r,t);
    }
    static boolean complete(CompoundTag r,Task t) {
        var j=job(r,t);if(j.getBoolean("done") || !j.hasUUID("worker") || j.getInt("workTicks")<duration(r,t)) return false;
        String team=j.getString("team");j.remove("escrowItem");j.remove("escrowCount");j.remove("worker");j.remove("jobScene");
        j.putBoolean("done",true);OceanEventDirector.contribute(r,team,"cooperative/"+t.node(),1);return true;
    }
    static boolean ready(CompoundTag r) {return active(r) && tasks(r).stream().allMatch(t->job(r,t).getBoolean("done"));}
    static boolean takeEffect(CompoundTag r,Task t) {
        var j=job(r,t);if(!j.getBoolean("done") || j.getBoolean("applied")) return false;
        if(r.getInt("type")==4 && t.step()==2 && !job(r,CRANE.getFirst()).getBoolean("applied")) return false;
        j.putBoolean("applied",true);return true;
    }
    static boolean commit(CompoundTag r) {
        if(!ready(r)) return false;r.putInt("step",r.getInt("type")==2 || r.getInt("type")==4?3:2);return true;
    }
    static void cancel(CompoundTag refunds,CompoundTag r,Task t) {
        var j=job(r,t);if(j.getBoolean("done")) return;
        OceanEventDirector.cancelEscrow(refunds,j);r.getCompound("cooperativeWork").remove(Integer.toString(t.node()));
    }
    static void cancelAll(CompoundTag refunds,CompoundTag r,String team) {
        for(var t:tasks(r)) if(team==null || team.equals(job(r,t).getString("team"))) cancel(refunds,r,t);
    }
    static int operation(CompoundTag r,int node,UUID worker) {
        var t=task(r,node);if(t==null || !available(r,t,worker)) return UNAVAILABLE;
        return r.getInt("type")==95 || r.getInt("type")==97?VALVE:WORK;
    }
    static boolean missingStation(CompoundTag r,Task t) {
        return t.node()>0 && r.getInt("sceneCursor")>t.node()
                && r.getCompound("entities").getAllKeys().stream().noneMatch(key->key.startsWith("scene"+t.node()+"/"));
    }
    static Component detail(CompoundTag r) {
        var text=Component.translatable("sea.coop.intro");
        for(var t:tasks(r)) {
            var j=job(r,t);BlockPos at=t.node()==0?OceanEventGameplay.center(r):OceanEventGameplay.node(r,t.node());
            if(t.diving()) at=at.below(5);
            var state=Component.translatable(j.getBoolean("done")?"sea.coop.done":j.hasUUID("worker")?"sea.coop.busy":missingStation(r,t)?"sea.coop.blocked":"sea.coop.waiting");
            text.append("\n").append(Component.translatable("sea.coop.station",Component.translatable("sea.coop."+t.text()),at.getX(),at.getY(),at.getZ(),state));
            var step=OceanEventDefinition.get(r.getInt("type")).steps().get(t.step());
            if(!step.item().isEmpty()) text.append("\n").append(Component.translatable("sea.ui.cost",step.count(),OceanEventGameplay.item(step.item()).getDescription()));
        }
        if(r.getInt("type")==95 || r.getInt("type")==97) text.append("\n").append(Component.translatable("sea.coop.setting",Math.floorMod(r.getInt("seed")+7,3)+1));
        return text;
    }
    static void action(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventVesselEntity scene,int action,int choice,long now) {
        var refunds=OceanEventDirector.table(l,"refunds");
        if(action==8) {
            for(var t:tasks(r)) {var j=job(r,t);if(j.hasUUID("worker") && j.getUUID("worker").equals(p.getUUID())) cancel(refunds,r,t);}
            return;
        }
        if(action!=7 || !active(r)) return;
        var t=task(r,scene.node());
        if(t==null || !available(r,t,p.getUUID())) {p.displayClientMessage(Component.translatable("sea.coop.unavailable"),true);return;}
        if(t.diving() && !p.isUnderWater()) {p.displayClientMessage(Component.translatable("sea.coop.dive"),true);return;}
        var d=OceanEventDefinition.get(r.getInt("type"));var step=d.steps().get(t.step());
        if(OceanEventGameplay.begin(l,p,r,d,step,choice,now)!=OceanEventGameplay.Result.CONTINUE) return;
        String cost=OceanEventServices.cost(r,d,step);
        if(!cost.isEmpty() && !OceanEventGameplay.consume(p,OceanEventGameplay.item(cost),step.count())) {
            p.displayClientMessage(Component.translatable("sea.ui.missing"),true);return;
        }
        reserve(r,t,p.getUUID(),scene.getUUID(),OceanEventDirector.teamKey(p),cost,step.count(),now,SESSION);
    }
    static void tick(ServerLevel l,UUID id,CompoundTag r,long now) {
        if(!active(r)) return;
        for(var t:tasks(r)) {
            var j=job(r,t);if(!j.hasUUID("worker")) continue;
            var p=l.getServer().getPlayerList().getPlayer(j.getUUID("worker"));
            var e=j.hasUUID("jobScene")?l.getEntity(j.getUUID("jobScene")):null;
            if(p==null || p.serverLevel()!=l || !OceanEventDirector.eligible(p) || !OceanEventDirector.participating(r,p)
                    || !j.getString("team").equals(OceanEventDirector.teamKey(p))
                    || !(e instanceof OceanEventVesselEntity s) || s.isRemoved() || s.node()!=t.node() || !id.equals(s.eventId())
                    || p.distanceToSqr(e)>144 || t.diving() && !p.isUnderWater() || !j.hasUUID("session") || !SESSION.equals(j.getUUID("session"))) {
                cancel(OceanEventDirector.table(l,"refunds"),r,t);continue;
            }
            if(!advance(r,t,now,SESSION) || !complete(r,t)) continue;
            p.displayClientMessage(Component.translatable("sea.coop.completed",Component.translatable("sea.coop."+t.text())),false);
            // Preserve repair-before-lifting, while allowing completed repairs to stabilize the crane immediately.
            var d=OceanEventDefinition.get(r.getInt("type"));
            for(var work:tasks(r)) {
                if(takeEffect(r,work)) OceanEventGameplay.complete(l,p,r,d,d.steps().get(work.step()),now);
            }
            commit(r);
            if(e instanceof OceanEventVesselEntity scene) OceanEventDirector.open(p,scene);
        }
    }
}
