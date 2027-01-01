package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.*;
import net.exmo.sixty_seconds.entity.OceanFaunaEntity;
import net.exmo.sixty_seconds.network.SixtySecondsEndGamePayload;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Contract tests for the revised clock, safety gates, causal memory and repair notice lifecycle. */
public final class OceanUpgradeCheck {
    private static int assertions;
    private static void require(boolean value,String message) {assertions++;if(!value) throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        clock();memory();ecology();notices();assets();
        System.out.println("PASS: "+assertions+" ocean upgrade assertions; clock parity, migration, causal choices, ecology, repair episodes and equipment assets.");
    }
    private static void clock() {
        for(int daytime=5400;daytime<=7200;daytime+=180) {
            var data=new SixtySecondsState.Data();data.phase=SixtySecondsPhase.DAY;data.daytimeTicks=daytime;
            int total=SixtySecondsDayCycle.totalTicks(data);long start=40000;data.phaseEndTick=start+total;
            int[] counts=new int[4];
            for(int elapsed=0;elapsed<total;elapsed++) {
                var phase=SixtySecondsDayCycle.subPhase(data,start+elapsed);counts[phase.ordinal()]++;
                require(phase==SixtySecondsDayCycle.subPhaseByRemaining(total-elapsed,daytime),"HUD/server phase mismatch");
                require(SixtySecondsDayCycle.subPhaseRemaining(data,start+elapsed)==SixtySecondsDayCycle.subPhaseRemainingByRemaining(total-elapsed,daytime),"HUD phase deadline differs");
                require(SixtySecondsDayCycle.elapsed(data,start+elapsed)==elapsed,"elapsed changed");
                require(SixtySecondsDayCycle.isSleepWindow(data,start+elapsed)==(elapsed>=total-900),"sleep duration changed");
            }
            require(total==15000,"difficulty changed the 12.5 minute total");
            require(counts[0]==SixtySecondsDayCycle.morningTicks(daytime) && counts[1]==SixtySecondsDayCycle.daylightTicks(daytime)
                    && counts[2]*5==counts[1]*2 && counts[3]==10200-daytime,"phase ratio or original night changed");
            double scale=(15000-counts[3])/(1200+daytime*1.4);
            require(Math.abs(counts[0]-1200*scale)<=4 && Math.abs(counts[1]-daytime*scale)<=2.51,"pre-night proportions changed beyond tick rounding");
            int oldTotal=SixtySecondsDayCycle.legacyTotalTicks(daytime);
            for(int remaining=0;remaining<=oldTotal;remaining++) {
                long migrated=SixtySecondsDayCycle.migrateRemaining(remaining,daytime);
                require(migrated>=remaining && migrated<=15000,"migration removed remaining time");
                int oldElapsed=oldTotal-remaining;
                var oldPhase=oldElapsed<1200?SixtySecondsDayCycle.SubPhase.MORNING:oldElapsed<1200+daytime?SixtySecondsDayCycle.SubPhase.DAYTIME
                        :remaining>10200-daytime?SixtySecondsDayCycle.SubPhase.TWILIGHT:SixtySecondsDayCycle.SubPhase.NIGHT;
                require(SixtySecondsDayCycle.subPhaseByRemaining(migrated,daytime)==oldPhase,"migration skipped or replayed a phase");
                if(remaining<=10200-daytime) require(migrated==remaining,"migration changed night/sleep deadline");
            }
            int night=10200-daytime;
            require(SixtySecondsDayCycle.legacyTwilightExtension(night,daytime)==0,"old night replayed twilight");
            require(SixtySecondsDayCycle.legacyTwilightExtension(night+1,daytime)==daytime*2/5,"old daytime lost extra time");
            require(SixtySecondsDayCycle.legacyTwilightExtension(300,daytime)==0,"old forced sleep deadline moved");
        }
        require(SixtySecondsDayCycle.DAY_TOTAL_TICKS==15000 && SixtySecondsDayCycle.morningTicks(7200)==1276
                && SixtySecondsDayCycle.daylightTicks(7200)==7660 && SixtySecondsDayCycle.twilightTicks(7200)==3064,"base day must be 12.5 minutes");
        for(int min:new int[]{4,8,10,12,15}) {
            require(OceanEventPolicy.effectiveMinDay(min,7)>=4 && OceanEventPolicy.effectiveMinDay(min,7)<=7,"short game blocks content or bypasses protection");
            require(OceanEventPolicy.effectiveMinDay(min,15)==min && OceanEventPolicy.effectiveMinDay(min,-1)==min,"long/endless pacing changed");
        }
        require(OceanEventRules.dailyCap(3)==1 && OceanEventRules.dailyCap(4)==2,"early quota protection");
        var exhausted=new CompoundTag();exhausted.putInt("day",4);exhausted.putInt("used",2);require(!OceanEventRules.quota(exhausted,4),"second quota is unbounded");
    }
    private static void memory() {
        var memory=new CompoundTag();
        for(String id:List.of("night_patrol","map_fragment","chemical_plant","trade_caravan","ocean_rescue_return")) require(OceanVoyageProgress.linkedWeight(memory,id,5)==1,"unearned history bias");
        OceanVoyageProgress.remember(memory,"pirate",5);
        require(OceanVoyageProgress.linkedWeight(memory,"night_patrol",5)>OceanVoyageProgress.linkedWeight(memory,"map_fragment",5),"existing pirate choice not linked");
        OceanVoyageProgress.remember(memory,"structure",5);require(OceanVoyageProgress.linkedWeight(memory,"map_fragment",5)>1,"existing map choice not linked");
        OceanVoyageProgress.remember(memory,"island/NUCLEAR",5);require(OceanVoyageProgress.linkedWeight(memory,"chemical_plant",5)>1,"specific island ignored");
        require(OceanVoyageProgress.linkedWeight(memory,"night_patrol",9)==1,"history never decays");
        var restored=memory.copy();require(OceanVoyageProgress.linkedWeight(restored,"chemical_plant",6)==4,"memory persistence copy changed weight");
        var missing=new CompoundTag();missing.putInt("lastEncounterDay",1);OceanEventRules.plan(missing,3,new java.util.Random(4096));
        require(missing.getInt("window")>=0,"missed-day recovery opportunity absent");
        int window=missing.getInt("window");OceanEventRules.plan(missing,3,new Random(90));require(missing.getInt("window")==window,"relog rerolled daily plan");
        for(int day=1;day<=3;day++) for(var def:OceanEventDefinition.all()) {
            var context=new OceanEventPolicy.Context(day,true,true,false,true,4,20,64,0,7);
            if(def.danger()>0 || def.harmfulWeather()) require(!OceanEventPolicy.rejection(def,context,new CompoundTag()).isEmpty(),"compressed story bypassed early safety");
        }
        var team=new CompoundTag();var context=new OceanEventPolicy.Context(7,true,true,false,true,4,20,64,-1,7);
        int baseline=OceanEventPolicy.categoryWeight(4,context,team);team.put("voyage",memory);require(OceanEventPolicy.categoryWeight(4,context,team)==baseline,"expired category memory applied");
        OceanVoyageProgress.remember(memory,"category/4",7);team.put("voyage",memory);require(OceanEventPolicy.categoryWeight(4,context,team)>baseline,"category memory cancels inside category");
        var crowded=new CompoundTag();
        for(int i=0;i<600;i++) crowded.putBoolean("known/"+i,true);
        OceanVoyageProgress.remember(crowded,"weather",4);
        require(OceanVoyageProgress.relevance(crowded,"weather",4)==4,"island knowledge exhausted causal memory");
        for(int i=0;i<520;i++) OceanVoyageProgress.remember(crowded,"sample/"+i,i+1);
        require(crowded.getAllKeys().stream().filter(k->k.startsWith("fact/")).count()==512 && crowded.getBoolean("known/599"),"fact eviction damaged island knowledge");
        var slots=new CompoundTag();var actor=new CompoundTag();UUID id=UUID.randomUUID(),other=UUID.randomUUID();
        actor.putString(EncounterState.SLOT,"titan/ocean");slots.putUUID("titan/ocean",other);
        EncounterState.releaseSlot(slots,actor,id);require(slots.hasUUID("titan/ocean"),"old actor freed replacement slot");
        EncounterState.releaseSlot(slots,actor,other);require(!slots.hasUUID("titan/ocean"),"confirmed retirement leaked boss slot");
    }
    private static void ecology() {
        for(var species:List.of(OceanFaunaEntity.Variant.MANTA_RAY,OceanFaunaEntity.Variant.SEAHORSE,OceanFaunaEntity.Variant.STARFISH,OceanFaunaEntity.Variant.NAUTILUS)) {
            require(!OceanEcology.attacks(species,false,1) && !OceanEcology.attacks(species,true,1),"peaceful species attacks");
        }
        require(!OceanEcology.attacks(OceanFaunaEntity.Variant.IRON_CRAB,false,4),"crab hunts passersby");
        require(OceanEcology.attacks(OceanFaunaEntity.Variant.IRON_CRAB,true,4) && !OceanEcology.attacks(OceanFaunaEntity.Variant.IRON_CRAB,true,121),"crab retaliation radius");
        require(OceanEcology.attacks(OceanFaunaEntity.Variant.JELLYFISH,false,1) && !OceanEcology.attacks(OceanFaunaEntity.Variant.JELLYFISH,false,4),"contact hazard differs from species rule");
        require(OceanEcology.attacks(OceanFaunaEntity.Variant.BARRACUDA,false,100),"predator lost hunting behavior");
        require(OceanNightRaid.crewLimit(1)==2 && OceanNightRaid.crewLimit(4)==4 && OceanNightRaid.crewLimit(100)<=6,"ocean pirate budget");
        require(SixtySecondsSleepSystem.outdoorHealthLoss(false)>SixtySecondsSleepSystem.outdoorHealthLoss(true),"outdoor punishment not greater");
        UUID id=UUID.randomUUID();
        require(new SixtySecondsEndGamePayload.PlayerResult(id,"p",true,true,true,0,true).category()==SixtySecondsEndGamePayload.StatusCategory.EVACUATED,"evacuee counted as dead");
        require(new SixtySecondsEndGamePayload.PlayerResult(id,"p",false,false,false,0,true).category()==SixtySecondsEndGamePayload.StatusCategory.SURVIVED,"survivor group");
        require(new SixtySecondsEndGamePayload.PlayerResult(id,"p",true,false,false,0,false).category()==SixtySecondsEndGamePayload.StatusCategory.DEAD,"dead group");
        var offline=new CompoundTag();offline.putInt("Health",120);
        require(SixtySecondsSaveManager.snapshotResult(id,"p",offline,0,1,false,true).category()==SixtySecondsEndGamePayload.StatusCategory.SURVIVED,"disconnect treated as death");
        require(SixtySecondsSaveManager.snapshotResult(id,"p",offline,3,1,true,true).category()==SixtySecondsEndGamePayload.StatusCategory.EVACUATED,"offline evacuee missing");
        require(SixtySecondsSaveManager.snapshotResult(id,"p",offline,3,1,false,true).category()==SixtySecondsEndGamePayload.StatusCategory.DEAD,"offline spectator counted alive");
    }
    private static void notices() {
        var state=new CompoundTag();require(!SixtySecondsRepairNotices.firstDamage(state,"hull",false),"full repair notice");
        require(SixtySecondsRepairNotices.firstDamage(state,"hull",true),"first damage notice absent");
        for(int i=0;i<600;i++) require(!SixtySecondsRepairNotices.firstDamage(state,"hull",true),"repeated actionbar/chat");
        var restored=state.copy();require(!SixtySecondsRepairNotices.firstDamage(restored,"hull",true),"reload repeated notice");
        require(SixtySecondsRepairNotices.firstDamage(state,"hatch",true),"hull hides hatch notice");
        require(!SixtySecondsRepairNotices.firstDamage(state,"hull",false) && SixtySecondsRepairNotices.firstDamage(state,"hull",true),"repaired episode did not rearm");
    }
    private static void assets() throws Exception {
        Path root=Path.of(".").toAbsolutePath();while(!Files.isDirectory(root.resolve("src/main/resources"))) root=root.getParent();
        Path assets=root.resolve("src/main/resources/assets/sixty_seconds");
        for(String name:List.of("diving_hazmat_helmet","diving_hazmat_chestplate","diving_hazmat_leggings","diving_hazmat_boots","marine_hull_patch","marine_hatch_patch")) {
            var icon=ImageIO.read(assets.resolve("textures/item/"+name+".png").toFile());require(icon.getWidth()==32 && icon.getHeight()==32,"item icon dimensions");
            require(Files.readString(assets.resolve("models/item/"+name+".json")).contains("sixty_seconds:item/"+name),"item model wrong texture");
            for(String lang:List.of("en_us","zh_cn","zh_tw")) require(Files.readString(assets.resolve("lang/"+lang+".json")).contains("item.sixty_seconds."+name),"missing equipment translation");
        }
        for(int layer=1;layer<=2;layer++) {var image=ImageIO.read(assets.resolve("textures/models/armor/diving_hazmat_layer_"+layer+".png").toFile());require(image.getWidth()==64 && image.getHeight()==32,"armor UV dimensions");}
    }
}
