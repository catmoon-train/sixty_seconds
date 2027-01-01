package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.entity.OceanFaunaEntity;
import net.exmo.sixty_seconds.entity.OceanSharkEntity;
import net.exmo.sixty_seconds.weather.RegionalWeatherType;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** Regression of review defects: stat monotonicity/accounting, contextual randomness and explicit admission. */
public final class OceanBugFixCheck {
    private static int assertions;
    private static void require(boolean value,String why) {assertions++;if(!value) throw new AssertionError(why);}
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        for(int maximum:new int[]{100,150,180}) for(int current=0;current<=190;current++)
            for(int amount:new int[]{-10,0,1,20,Integer.MAX_VALUE}) {
                int next=OceanEventGameplay.restoreStat(current,maximum,amount);
                require(next>=current,"healing lowered existing health");
                require(next<=Math.max(current,maximum),"healing exceeded personal maximum");
                if(amount<=0) require(next==current,"nonpositive healing changed a stat");
            }
        var stats=new SixtySecondsStatsComponent(null);
        for(String stat:List.of("hunger","thirst","sanity")) for(int current=0;current<=120;current++)
            for(int used:new int[]{0,4,5}) for(int request:new int[]{-1,0,1,10,100}) {
                var local=new CompoundTag();local.putInt(stat,used);
                stats.hunger=current;stats.thirst=current;stats.sanity=current;
                OceanWeatherMechanics.drain(stats,local,stat,request,5);
                int next=switch(stat) {case "hunger"->stats.hunger;case "thirst"->stats.thirst;default->stats.sanity;};
                require(next<=current && next>=0,"weather added a resource");
                require(current-next==local.getInt(stat)-used,"local budget differs from actual loss");
                if(!stat.equals("sanity")) require(next>=Math.min(15,current),"weather crossed protection floor");
                var shared=new CompoundTag();shared.putInt(stat,4);local=new CompoundTag();
                stats.hunger=current;stats.thirst=current;stats.sanity=current;
                OceanWeatherMechanics.drain(stats,local,shared,stat,request,5);
                next=switch(stat) {case "hunger"->stats.hunger;case "thirst"->stats.thirst;default->stats.sanity;};
                require(current-next==shared.getInt(stat)-4 && current-next==local.getInt(stat),"shared budget lost actual-unit accounting");
                require(next<=current && current-next<=1,"shared budget exceeded remaining allowance");
            }
        checkSelection();checkAdmission();
        for(int day=1;day<=20;day++) {
            for(var shark:OceanSharkEntity.Variant.values()) {
                require(OceanCreatureSpawner.naturalShark(shark,day,true)==OceanSharkEntity.Variant.REEF_SHARK,"low coast lost protection");
                require(OceanCreatureSpawner.naturalShark(shark,day,false)==(day<=3?OceanSharkEntity.Variant.REEF_SHARK:shark),"early strong shark admitted");
            }
            for(var fauna:OceanFaunaEntity.Variant.values()) {
                var selected=OceanCreatureSpawner.naturalFauna(fauna,day);
                require(day>3?selected==fauna:selected==OceanFaunaEntity.Variant.SEAHORSE || selected==OceanFaunaEntity.Variant.STARFISH,"early strong fauna admitted");
            }
        }
        require(!SixtySecondsWinConditions.survivorsSucceeded(false,false),"total loss became success");
        require(SixtySecondsWinConditions.survivorsSucceeded(false,true),"all evacuees lost globally");
        require(SixtySecondsWinConditions.survivorsSucceeded(true,false),"survival victory was changed");
        var evacuation=new net.exmo.sixty_seconds.state.SixtySecondsState.Data();var evacuated=UUID.randomUUID();
        evacuation.helicopterEvacuated.add(evacuated);SixtySecondsHelicopterEvac.recordArrival(evacuation);SixtySecondsHelicopterEvac.recordArrival(evacuation);
        require(evacuation.helicopterArrived && evacuation.helicopterEvacuated.contains(evacuated),"later helicopter arrival erased island evacuation");
        System.out.println("PASS: "+assertions+" ocean defect assertions; stat deltas, theme distribution, independent streams, admission, early protection and evacuation results.");
    }
    private static void checkSelection() {
        int neutral=0,themed=0,weatherOnly=0,both=0,weather=0,event=0;var book=new CompoundTag();book.putInt("rescues",1);
        var plain=new OceanEventPolicy.Context(30,true,true,false,true,4,8,30,-1);
        var theme=new OceanEventPolicy.Context(30,true,true,false,true,4,8,30,0);
        require(OceanEventPolicy.categoryWeight(0,theme,book)==2*OceanEventPolicy.categoryWeight(0,plain,book),"theme multiplier not on category selection");
        for(int i=0;i<20000;i++) {
            if(OceanEventPolicy.choose(plain,book,new Random(i*7135679L)).category()==0) neutral++;
            if(OceanEventPolicy.choose(theme,book,new Random(i*7135679L)).category()==0) themed++;
            var round=new UUID(7135679L*i,271030L*i);int day=i%30+1;
            double e=OceanEventRules.dailyRandom(round,"t0",day,false).nextDouble();
            double w=OceanEventRules.dailyRandom(round,"t0",day,true).nextDouble();
            require(e==OceanEventRules.dailyRandom(round,"t0",day,false).nextDouble(),"event stream changed after restart");
            boolean planned=e<OceanEventRules.dailyChance(day),wet=w<RegionalWeatherType.dailyChance(day,5,.30);
            if(planned) event++;if(wet) weather++;if(planned && wet) both++;if(wet && !planned) weatherOnly++;
        }
        require(themed>neutral*1.4 && themed<neutral*2.1,"theme did not change category distribution");
        require(weatherOnly>500 && both>500 && weather>2000 && event>9000,"weather and encounter still share their first roll");
        require(OceanEventRules.dailyRandom(new UUID(1,2),"t0",5,false).nextLong()!=OceanEventRules.dailyRandom(new UUID(3,2),"t0",5,false).nextLong(),"round high bits ignored");
        System.out.println("Theme category 0: neutral="+neutral+", themed="+themed+"; weather without event="+weatherOnly);
    }
    private static void checkAdmission() {
        var r=new CompoundTag();r.putInt("type",1);r.put("teams",new CompoundTag());var owner=new CompoundTag();var visitor=new CompoundTag();
        require(OceanEventDirector.joinTeam(r,owner,"t0",5,12000,false),"owner cannot reserve encounter");
        require(!r.getCompound("teams").contains("t1") && visitor.getInt("used")==0,"sighting consumed nearby team quota");
        require(OceanEventDirector.joinTeam(r,visitor,"t1",5,12000,false),"explicit join rejected");
        require(visitor.getInt("used")==1 && OceanEventDirector.joinTeam(r,visitor,"t1",5,12001,false) && visitor.getInt("used")==1,"repeated join duplicated quota");
        var exhausted=new CompoundTag();exhausted.putInt("day",5);exhausted.putInt("used",OceanEventRules.dailyCap(5));
        require(!OceanEventDirector.joinTeam(r,exhausted,"t2",5,12000,false),"daily cap bypassed by joining");
        var cooling=new CompoundTag();cooling.putLong("end",11999);
        require(!OceanEventDirector.joinTeam(r,cooling,"t3",5,12000,false),"cooldown bypassed by joining");
        r.putInt("step",OceanEventDefinition.get(1).steps().size());
        require(!OceanEventDirector.joinTeam(r,new CompoundTag(),"t4",5,12000,false),"completed encounter admitted new team");
        require(OceanEventPolicy.crewCap(10,1)==2 && OceanEventPolicy.crewCap(10,4)==5 && OceanEventPolicy.crewCap(2,8)==2,"formal participant scaling changed day caps");
        var refunds=new CompoundTag();var job=new CompoundTag();var worker=UUID.randomUUID();job.putUUID("worker",worker);
        job.putLong("jobEnd",24000);job.putString("escrowItem","minecraft:iron_ingot");job.putInt("escrowCount",2);
        OceanEventDirector.cancelEscrow(refunds,job);OceanEventDirector.cancelEscrow(refunds,job);
        require(!job.contains("jobEnd") && refunds.getCompound(worker.toString()).getInt("minecraft:iron_ingot")==2,"interrupted in-progress job duplicated/lost refund");
    }
}
