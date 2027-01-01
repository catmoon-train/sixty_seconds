package net.exmo.sixty_seconds.logic;

import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** Restart, economy eligibility, hazard caps and selection fairness regressions. */
public final class OceanGameplayCheck {
    private static int assertions;
    private static void require(boolean value,String label) {assertions++;if(!value) throw new AssertionError(label);}
    public static void main(String[] args) {
        var shares=new CompoundTag();var teams=new CompoundTag();teams.putBoolean("t1",true);teams.putBoolean("t2",true);shares.put("teams",teams);
        require(OceanEventDirector.reserveTeamClaim(shares,"t1"),"first team share");
        shares=shares.copy();
        require(!OceanEventDirector.reserveTeamClaim(shares,"t1"),"duplicate team share after save");
        require(OceanEventDirector.reserveTeamClaim(shares,"t2"),"other team blocked by first claimant");
        require(!OceanEventDirector.reserveTeamClaim(shares,"t3"),"non-participant share");
        var legacy=shares.copy();legacy.putBoolean("claimed",true);
        legacy.getCompound("teams").putBoolean("t4",true);
        require(!OceanEventDirector.reserveTeamClaim(legacy,"t4"),"legacy global reward duplicated");
        require(!OceanEventServices.rescueItem(0).equals(OceanEventServices.rescueItem(1))
                && !OceanEventServices.rescueItem(1).equals(OceanEventServices.rescueItem(2)),"rescue identities have identical needs");
        int wins=0,losses=0;
        for(int seed=-50;seed<100;seed++) for(int raise=1;raise<=2;raise++) {
            var auction=new CompoundTag();auction.putInt("seed",seed);int previous=2;boolean ended=false;
            for(int round=1;round<=3;round++) {
                var result=OceanEventServices.bid(auction,raise);
                require(result.equals(OceanEventServices.bid(auction.copy(),raise)),"auction rerolled after save");
                require(result.round()==round && result.bid()>previous,"auction failed to advance");
                require(result.won()?result.bid()>result.rival():result.rival()>result.bid(),"auction winner does not match bids");
                auction.putInt("auctionRound",result.round());auction.putInt("auctionBid",result.bid());auction.putInt("auctionRival",result.rival());
                auction=auction.copy();previous=result.bid();
                if(result.ended()) {ended=true;if(result.won()) wins++;else losses++;break;}
            }
            require(ended,"auction exceeds three rounds");
        }
        require(wins>0 && losses>0,"auction has no win/loss variation");
        var mooring=new CompoundTag();
        require(OceanEventServices.releaseMooring(mooring,400),"mooring cannot release");
        mooring=mooring.copy();
        require(!OceanEventServices.releaseMooring(mooring,1000) && mooring.getLong("freeRepairUntil")==1600,"repair window extended after save or repeated release");
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        var snapshot=new CompoundTag();
        GlobalWeatherState.capture(snapshot,"ACID_RAIN",1800,13000,2);
        require(GlobalWeatherState.remaining(snapshot.copy(),13600)==1200,"weather restart lost remaining duration");
        require(snapshot.getInt("decisionDay")==2,"consumed forecast not retained");
        require(GlobalWeatherState.remaining(snapshot,14800)==0,"expired weather revived");
        require(GlobalWeatherState.remaining(snapshot,1)==0,"foreign clock accepted");
        GlobalWeatherState.capture(snapshot,null,0,14000,2);
        require(!snapshot.contains("type") && snapshot.getInt("decisionDay")==2,"clear weather decision was erased");
        var rain=new CompoundTag();rain.putBoolean("rainOwned",true);rain.putBoolean("ownedThunder",true);rain.putLong("rainDeadline",1000);
        require(OceanWorldRain.matches(rain.copy(),800,200,true,true),"owned rain cycle not recognized after snapshot");
        require(!OceanWorldRain.matches(rain,800,600,true,true),"later rain command would be overwritten");
        require(!OceanWorldRain.matches(rain,800,200,true,false),"later thunder command would be overwritten");
        require(!OceanWorldRain.matches(rain,800,200,false,true),"later clear command would be overwritten");
        var hull=new net.minecraft.world.phys.AABB(-3.25,0,-3.25,3.25,2.2,3.25);
        var engine=new net.minecraft.world.phys.Vec3(0,.975,-2.94);
        require(net.exmo.sixty_seconds.entity.OceanEventVesselEntity.sternHit(hull,engine,new net.minecraft.world.phys.Vec3(0,1,-8),new net.minecraft.world.phys.Vec3(0,1,0)),"stern shot missed visible engine");
        require(!net.exmo.sixty_seconds.entity.OceanEventVesselEntity.sternHit(hull,engine,new net.minecraft.world.phys.Vec3(0,1,8),new net.minecraft.world.phys.Vec3(0,1,-8)),"bow shot pierced hull to damage engine");
        require(!net.exmo.sixty_seconds.entity.OceanEventVesselEntity.sternHit(hull,engine,new net.minecraft.world.phys.Vec3(8,1,0),new net.minecraft.world.phys.Vec3(-8,1,0)),"side shot damaged stern engine");
        require(net.exmo.sixty_seconds.content.entity.SixtySecondsRvPart.MARINE_MOD.ordinal()==20 && net.exmo.sixty_seconds.content.entity.SixtySecondsRvPart.LAND_DRIVE.ordinal()==21,"existing module mask compatibility changed");
        for(var role:net.exmo.sixty_seconds.entity.PirateRole.values()) if(role.ranged()) {
            var gun=new CompoundTag();int initial=role==net.exmo.sixty_seconds.entity.PirateRole.GRENADIER?3:18;gun.putInt("60sPirateAmmo",initial);PirateCombat.reload(gun,role);
            int shots=0;
            while(gun.getInt("60sPirateAmmo")>0) {
                if(gun.getInt("60sPirateClip")==0) {require(!PirateCombat.consumeRound(gun),"empty magazine fired");PirateCombat.reload(gun,role);}
                require(PirateCombat.consumeRound(gun),"loaded weapon failed to fire");shots++;gun=gun.copy();
                require(gun.getInt("60sPirateClip")<=PirateCombat.magazine(role),"magazine exceeds role capacity");
            }
            PirateCombat.reload(gun,role);require(shots==initial && !PirateCombat.consumeRound(gun) && gun.getInt("60sPirateClip")==0,"reload restored spent ammunition");
        }
        for(int seed=0;seed<100;seed++) {
            var auction=new CompoundTag();auction.putInt("type",28);auction.putInt("seed",seed);
            for(int choice=0;choice<3;choice++) {int yield=OceanEventGameplay.tradeQuantity(auction,choice);require(yield>=2 && yield<=7,"auction outside inspected range");require(yield==OceanEventGameplay.tradeQuantity(auction.copy(),choice),"auction rerolled after snapshot");}
        }
        for(var origin:SixtySecondsHealthSystem.InjurySource.values()) require(SixtySecondsHealthSystem.receivesMonsterBoost(origin)
                ==(origin==SixtySecondsHealthSystem.InjurySource.MONSTER),"non-monster weather amplification");
        var roof=new OceanWeatherProtection.Exposure(true,true,true,false,false,false,false,false,false,false);
        require(OceanWeatherProtection.protects("acid_rain",roof),"roof does not block rain");
        for(String profile:List.of("oil_vapor","static_sea_fog","radiation_leak","cold_snap","frost_rain"))
            require(!OceanWeatherProtection.protects(profile,roof),"ordinary roof became universal protection: "+profile);
        var filter=new OceanWeatherProtection.Exposure(false,false,false,true,true,false,false,false,false,false);
        require(OceanWeatherProtection.protects("oil_vapor",filter),"sealed filter does not filter oil");
        require(!OceanWeatherProtection.protects("radiation_leak",filter),"filter incorrectly blocks radiation");
        for(int danger=0;danger<=3;danger++) for(String stat:List.of("health","pollution","hunger","thirst","sanity")) {
            var exposure=new CompoundTag();int cap=OceanWeatherMechanics.cap(danger,stat),sum=0;
            for(int i=0;i<100;i++) {
                int delta=OceanWeatherMechanics.reserve(exposure,stat,3,cap);sum+=delta;
                require(delta>=0 && sum<=cap,"weather cumulative loss exceeded cap");
                if(i==50) exposure=exposure.copy();
            }
            require(sum==cap,"weather budget did not survive continuation");
        }
        for(long t=0;t<2400;t++) require(!(OceanWeatherMechanics.pulse(t,240,100,60) && t%240<100),"steam hit inside warning window");
        var team=new CompoundTag();
        var late=new OceanEventPolicy.Context(30,true,true,false,true,4,8,30,3);
        require(OceanEventPolicy.rejection(OceanEventDefinition.get(29),late,team).equals("no_rescue_debt"),"repayment without rescue");
        team.putInt("rescues",1);
        require(OceanEventPolicy.rejection(OceanEventDefinition.get(29),late,team).isEmpty(),"rescue repayment unreachable");
        team.putInt("repaid",1);
        require(!OceanEventPolicy.rejection(OceanEventDefinition.get(29),late,team).isEmpty(),"rescue debt repaid twice");
        OceanEventPolicy.consume(team,30,OceanEventDefinition.get(46),700000);
        require(team.getInt("used")==1 && team.getInt("majorDay")==30,"event consumption lost major cooldown");
        require(OceanEventPolicy.rejection(OceanEventDefinition.get(45),new OceanEventPolicy.Context(32,true,true,false,true,4,8,30,0),team).equals("major_cooldown"),"high threat cooldown shorter than two full days");
        var random=new Random(271030);int rare=0,combat=0;int[] categories=new int[10];
        for(int i=0;i<60000;i++) {
            var ledger=new CompoundTag();ledger.putInt("rescues",1);
            var d=OceanEventPolicy.choose(late,ledger,random);
            require(d!=null,"empty qualified pool");if(d.danger()==3) rare++;
            if(d.steps().stream().anyMatch(s->s.operation()==OceanEventDefinition.Operation.COMBAT)) combat++;
            categories[d.category()]++;
            int day=i%3+1;
            var early=OceanEventPolicy.choose(new OceanEventPolicy.Context(day,true,true,false,true,1,0,5,0),new CompoundTag(),random);
            require(early!=null && early.danger()==0 && !early.harmfulWeather(),"early game escalation");
            var ordinary=OceanEventPolicy.choose(new OceanEventPolicy.Context(30,true,true,false,false,1,4,20,0),new CompoundTag(),random);
            require(ordinary!=null && ordinary.danger()<2 && !ordinary.hasWeather(),"full ocean pool leaked into ordinary expedition");
        }
        require(rare<=3300,"ultra-danger weight exceeded five percent tolerance");
        require(combat<30000,"forced combat exceeds half the pool");
        for(int n:categories) require(n>0,"unreachable event category");
        require(OceanEventPolicy.crewCap(new OceanEventPolicy.Context(1,true,true,false,true,8,9,20,0))<=2,"participants bypassed early crew cap");
        System.out.println("PASS: "+assertions+" assertions; restart, source attribution, protection matrix, cumulative budgets, history, 60000 contextual selections.");
    }
}
