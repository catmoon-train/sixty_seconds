package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.*;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** 不启动游戏世界，验证真实定义、配额、来源约束及大样本抽签。 */
public final class OceanEventCheck {
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
    public static void main(String[] args) {
        long start=System.nanoTime();var defs=OceanEventDefinition.all();require(defs.size()==100,"catalog count");
        int[] categories=new int[10];Set<List<OceanEventDefinition.Step>> signatures=new HashSet<>();
        for(var d:defs) {
            categories[d.category()]++;require(signatures.add(d.steps()),"duplicated event tasks "+d.id());
            require(d.steps().size()>=3,"incomplete task "+d.id());
            require(OceanEventWeather.allowed(d.weather(),d.id()),"source mapping "+d.id());
            require(OceanSceneKind.from(d.scene()).key().equals(d.scene()),"unknown scene "+d.scene());
            for(var step:d.steps()) require(step.seconds()>0 && step.seconds()<=30,"unbounded job");
        }
        for(int count:categories) require(count==10,"category count");
        for(String weather:OceanEventWeather.EXCLUSIVE) {
            require(!OceanEventWeather.allowed(weather,0),"missing source accepted");
            require(!OceanEventWeather.allowed(weather,42),"pirate forged source accepted");
            require(defs.stream().filter(d->d.weather().equals(weather)).count()==1,"weather has multiple sources");
        }
        var random=new Random(920711);int[] selected=new int[100];int early=0,combat=0;
        for(int iteration=0;iteration<100000;iteration++) {
            int day=iteration%30+1;
            var d=OceanEventDefinition.choose(day,true,true,false,Set.of(),random);
            require(d!=null && d.minDay()<=day,"invalid selection");selected[d.id()-1]++;
            if(day<=3) {early++;require(d.danger()==0 && !d.harmfulWeather(),"early dangerous event");}
            if(d.steps().stream().anyMatch(s->s.operation()==OceanEventDefinition.Operation.COMBAT)) combat++;
            var safe=OceanEventDefinition.choose(day,false,false,true,Set.of(),random);
            require(safe!=null && safe.danger()==0 && !safe.harmfulWeather(),"PvE/weather/major gates");
        }
        for(int i=0;i<100;i++) require(selected[i]>0,"unreachable event "+(i+1));
        require(combat<50000,"forced combat over half of selections");
        for(int day=1;day<=30;day++) {
            var ledger=new CompoundTag();OceanEventRules.plan(ledger,day,new Random(day));var copy=ledger.copy();
            OceanEventRules.plan(ledger,day,new Random(999));require(ledger.equals(copy),"plan rerolled");
            for(int n=0;n<OceanEventRules.dailyCap(day);n++) {require(OceanEventRules.quota(ledger,day),"quota lost");OceanEventRules.consume(ledger,day,1,n*10000L);}
            require(!OceanEventRules.quota(ledger,day),"daily quota overflow");
            ledger.putLong("end",10000);require(!OceanEventRules.cooldown(ledger,15999),"cooldown short");
            require(OceanEventRules.cooldown(ledger,16000),"cooldown never expires");
            require(OceanEventRules.recent(ledger,day+2,1) && !OceanEventRules.recent(ledger,day+3,1),"repeat history");
            require(OceanEventRules.waves(day)>=1 && OceanEventRules.waves(day)<=4,"wave limit");
            require(OceanEventRules.aliveCap(day)<=8 && OceanEventRules.totalCap(day)<=16,"crew limit");
            require(ledger.copy().equals(ledger),"snapshot roundtrip");
            for(int wave=0;wave<4;wave++) for(int role=0;role<3;role++) {
                var chosen=PirateRole.choose(day,wave,role,net.minecraft.util.RandomSource.create(day*100L+role));
                require(chosen.minDay<=day,"early weapon");
            }
        }
        require(PirateRole.byKey("bad")==PirateRole.SCAVENGER,"role fallback");
        var refunds=new CompoundTag();var job=new CompoundTag();var worker=UUID.randomUUID();
        job.putUUID("worker",worker);job.putString("escrowItem","minecraft:iron_ingot");job.putInt("escrowCount",2);job.putLong("jobEnd",200);
        OceanEventDirector.cancelEscrow(refunds,job);OceanEventDirector.cancelEscrow(refunds,job);
        require(refunds.getCompound(worker.toString()).getInt("minecraft:iron_ingot")==2,"duplicate escrow refund");
        job.putUUID("worker",worker);job.putString("escrowItem","minecraft:redstone");job.putInt("escrowCount",3);
        OceanEventDirector.cancelEscrow(refunds,job);
        require(refunds.getCompound(worker.toString()).getInt("minecraft:redstone")==3
                && refunds.getCompound(worker.toString()).getInt("minecraft:iron_ingot")==2,"refund item identity lost");
        require(!job.contains("jobEnd") && !job.contains("escrowCount"),"canceled job retained escrow");
        require(!SixtySecondsEventSystem.allowedOnDay(SixtySecondsEventSystem.EventType.BLOOD_MOON,3),"forecast bypass");
        double ms=(System.nanoTime()-start)/1e6;
        System.out.printf(java.util.Locale.ROOT,"PASS: 100 definitions, 100000 selections, %d protected early selections, %d combat; quota/history/source/role checks; %.1f ms%n",early,combat,ms);
    }
}
