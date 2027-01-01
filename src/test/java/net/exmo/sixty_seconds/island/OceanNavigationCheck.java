package net.exmo.sixty_seconds.island;

import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.io.StringReader;
import java.util.*;

/** Persistent survey knowledge, legacy defaults, island boss ownership and navigation eligibility. */
public final class OceanNavigationCheck {
    private static int assertions;
    private static void require(boolean value,String why) {assertions++;if(!value) throw new AssertionError(why);}
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        for(boolean playing:new boolean[]{false,true}) for(boolean alive:new boolean[]{false,true})
            for(boolean down:new boolean[]{false,true}) for(boolean monster:new boolean[]{false,true}) {
                require(SixtySecondsIslands.evacuationEligible(playing,7,7,alive,down,monster)==(playing && alive && !down && !monster),"evacuation admitted invalid state");
                require(!SixtySecondsIslands.evacuationEligible(playing,6,7,alive,down,monster),"early island evacuation");
                require(!SixtySecondsIslands.evacuationEligible(playing,100,-1,alive,down,monster),"endless mode evacuated by day");
            }
        require(!SixtySecondsIslands.travelEligible(false,false,true,true),"inactive round permits gameplay teleport");
        require(!SixtySecondsIslands.travelEligible(false,true,false,true),"invalid identity permits teleport");
        require(!SixtySecondsIslands.travelEligible(false,true,true,false),"unregistered player permits teleport");
        require(SixtySecondsIslands.travelEligible(false,true,true,true) && SixtySecondsIslands.travelEligible(true,false,false,false),"valid travel/admin inspection rejected");
        require(!SixtySecondsIslands.returnTimingAllowed(100,101,0) && !SixtySecondsIslands.returnTimingAllowed(100,0,101),"ocean branch bypassed return locks");
        require(SixtySecondsIslands.returnTimingAllowed(100,100,100),"return remained locked at deadline");
        require(SixtySecondsIslands.withinReturnRange(.5,.5,BlockPos.ZERO) && !SixtySecondsIslands.withinReturnRange(100000,.5,BlockPos.ZERO),"final return tick ignored arrival distance");
        var book=new CompoundTag();String slot="garrison/test";var id=UUID.randomUUID();book.putUUID(slot,id);
        require(!IslandEncounters.garrisonAvailable(book,slot,20,Map.of()),"unloaded UUID released a boss slot");
        IslandEncounters.releaseGarrison(book,slot,UUID.randomUUID());require(book.hasUUID(slot),"foreign boss released ownership");
        IslandEncounters.releaseGarrison(book,slot,id);require(IslandEncounters.garrisonAvailable(book,slot,20,Map.of()),"confirmed retreat did not release slot");
        require(!IslandEncounters.garrisonAvailable(book,slot,20,Map.of(slot,20)),"confirmed kill cooldown ignored");
        String city="cityBoss/test/0";book.putUUID(city,id);IslandEncounters.releaseGarrison(book,city,id);require(book.hasUUID(city),"one-time city boss respawned");
        checkKnowledge();
        System.out.println("PASS: "+assertions+" navigation assertions; persisted site knowledge, legacy JSON, eligibility and unloaded boss ownership.");
    }
    private static void checkKnowledge() throws Exception {
        var knowledge=new OceanSiteKnowledge();
        var core=new OceanSiteKnowledge.Site("core",-32,36,-32,41,true,true);
        var lighthouse=new OceanSiteKnowledge.Site("lighthouse",120,80,120,330,false,false);
        knowledge.recordChunk(1,List.of(core,lighthouse));
        require(knowledge.nearest(BlockPos.ZERO).equals(core.position()),"negative coordinate core not found");
        require(knowledge.information(BlockPos.ZERO,73).equals(lighthouse.position()),"lighthouse information selected wrong type");
        require(knowledge.information(BlockPos.ZERO,67).equals(core.position()),"seabed information selected land");
        for(int i=0;i<1500;i++) knowledge.recordChunk(100+i,List.of(new OceanSiteKnowledge.Site("far/"+i,10000+i*16,36,10000,41,true,true)));
        require(knowledge.nearest(BlockPos.ZERO).equals(core.position()),"knowledge was evicted with layout caches");
        var gson=new Gson();var saved=new SixtySecondsIslands.SaveData();saved.enabled=true;
        var snapshot=knowledge.snapshot();saved.knownSites=snapshot.sites();saved.surveyedChunks=snapshot.chunks();
        var parsed=SixtySecondsIslands.SaveData.parse(gson,new StringReader(gson.toJson(saved)));
        var restored=new OceanSiteKnowledge();restored.load(parsed.knownSites,parsed.surveyedChunks);
        require(restored.nearest(BlockPos.ZERO).equals(core.position()) && restored.surveyed(1),"restart lost site/chunk metadata");
        require(restored.information(BlockPos.ZERO,73).equals(lighthouse.position()),"restart lost information target");
        var legacy=SixtySecondsIslands.SaveData.parse(gson,new StringReader("{\"enabled\":true,\"islands\":[]}"));
        require(legacy.knownSites.isEmpty() && legacy.surveyedChunks.isEmpty(),"old island metadata requires regeneration");
        var independent=new OceanSiteKnowledge();require(independent.nearest(BlockPos.ZERO)==null,"knowledge leaked into another dimension/world");
        knowledge.recordChunk(1,List.of(new OceanSiteKnowledge.Site("core",9000,36,9000,41,true,true)));
        require(knowledge.nearest(BlockPos.ZERO)==null && restored.nearest(BlockPos.ZERO).equals(core.position()),"updated point left stale bucket or mutated snapshot");
        try {
            var invalid=new SixtySecondsIslands.SaveData();invalid.knownSites=List.of(new OceanSiteKnowledge.Site("bad",Integer.MAX_VALUE,36,0,41,true,true));
            SixtySecondsIslands.SaveData.parse(gson,new StringReader(gson.toJson(invalid)));throw new AssertionError("corrupt point accepted");
        } catch(java.io.IOException expected) {assertions++;}
        // Rebuild an actual previously generated chunk from immutable versioned planning data.
        var world=new OceanGeneration(73,80,0,9);var rebuilt=OceanSiteSurveyor.survey(world,net.minecraft.world.level.ChunkPos.asLong(20,20));
        var rebuiltAgain=OceanSiteSurveyor.survey(world,net.minecraft.world.level.ChunkPos.asLong(20,20));
        require(rebuilt.equals(rebuiltAgain),"legacy index reconstruction depends on cache warmth");
    }
}
