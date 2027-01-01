package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.registry.ModItems;
import net.exmo.sixty_seconds.island.SixtySecondsIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import java.util.*;

/** Round-scoped team memory and independent follow-up contracts, saved with encounters. */
public final class OceanVoyageProgress {
    private OceanVoyageProgress() {}
    public static CompoundTag memory(ServerLevel level,String team) {
        if(!SixtySeconds.isOcean(level)) return new CompoundTag();
        var ledger=OceanEventDirector.ledger(level,team);if(!ledger.contains("voyage")) ledger.put("voyage",new CompoundTag());return ledger.getCompound("voyage");
    }
    public static void note(ServerPlayer p,String fact) {
        if(!SixtySeconds.isOcean(p.serverLevel()) || !EncounterState.playing(p.serverLevel()) || !SixtySecondsMonsterEntity.isValidPrey(p)) return;
        remember(memory(p.serverLevel(),OceanEventDirector.teamKey(p)),fact,EncounterState.data(p.serverLevel()).dayNumber);
    }
    public static void remember(CompoundTag memory,String fact,int day) {
        if(fact.length()>128) return;
        if(!memory.contains("fact/"+fact) && memory.getAllKeys().stream().filter(k->k.startsWith("fact/")).count()>=512) {
            // Island knowledge and contracts have independent budgets. Evict the oldest fact only.
            memory.getAllKeys().stream().filter(k->k.startsWith("fact/")).min(Comparator.comparingInt(memory::getInt)).ifPresent(memory::remove);
        }
        memory.putInt("fact/"+fact,Math.max(1,day));
    }
    public static int relevance(CompoundTag memory,String fact,int day) {
        if(!memory.contains("fact/"+fact)) return 0;
        int age=Math.max(0,day-memory.getInt("fact/"+fact));return Math.max(0,4-age);
    }
    public static int linkedWeight(CompoundTag memory,String id,int day) {
        String fact=switch(id) {
            case "ocean_rescue_return","wandering_doctor","begging_survivor","share_meds","bandage_swap","fight_mediate"->"rescue_success";
            case "ocean_missing_crew","missing_search","flare_signal","bloody_trail","amnesiac"->"event_failed";
            case "ocean_ruin_research","map_fragment","radio_tower","blackmarket_info","found_radio","fix_watch","hidden_cellar","armory_ruins"->"structure";
            case "ocean_filter_cache","chemical_plant","medicine_dealer","herbalist","alcohol_meds","plastic_trade"->"polluted";
            case "ocean_storm_debrief","patch_wall","roof_reinforce","fix_transformer","battery_dealer","water_peddler","cold_bath"->"weather";
            case "ocean_pirate_routes","night_patrol","ammo_trader","deserters_offer","ammo_food","military_truck","gunpowder_trap"->"pirate";
            case "ocean_harbor_contract","trade_caravan","barter_stranger","scrap_dealer","tool_smith","scavenger_camp","seed_merchant"->"island";
            case "ocean_species_survey","fishing_rod","trap_check","story_share"->"observed";
            default->"";
        };
        if(fact.isEmpty()) return 1;
        String place=switch(id) {
            case "military_truck","ammo_trader","armory_ruins"->"island/MILITARY";
            case "chemical_plant","ocean_filter_cache"->"island/NUCLEAR";
            case "seed_merchant"->"island/RECLAIMED_FARM";
            case "fix_transformer","battery_dealer"->"island/WIND_FARM";
            case "trade_caravan","ocean_harbor_contract"->"island/SALT_DOCK";
            default->"";
        };
        return 1+Math.max(relevance(memory,fact,day),place.isEmpty()?0:relevance(memory,place,day));
    }
    public static void outcome(ServerLevel level,CompoundTag event,boolean complete) {
        for(String team:event.getCompound("teams").getAllKeys()) outcomeForTeam(level,event,complete,team);
    }
    public static void outcomeForTeam(ServerLevel level,CompoundTag event,boolean complete,String team) {
            int day=EncounterState.data(level).dayNumber;var def=OceanEventDefinition.get(event.getInt("type"));
            String mark="memoryRecorded/"+team;if(event.getBoolean(mark)) return;event.putBoolean(mark,true);
            var m=memory(level,team);remember(m,complete?(event.getBoolean("partial")?"event_partial":"event_success"):"event_failed",day);
            remember(m,"category/"+def.category(),day);
            if(def.category()==1 && complete && !event.getBoolean("partial")) remember(m,"rescue_success",day);
            if(def.pirate()) remember(m,"pirate",day);
            if(def.hasWeather()) remember(m,"weather",day);
    }
    public static boolean openContract(ServerPlayer p,String chain,int informationEvent) {
        var m=memory(p.serverLevel(),OceanEventDirector.teamKey(p));
        if(m.getInt("contract/"+chain)!=0) return false;
        BlockPos target=SixtySecondsIslands.informationTarget(p.serverLevel(),p.blockPosition(),informationEvent);
        if(target==null) {p.displayClientMessage(Component.translatable("sea.voyage.no_target"),false);return false;}
        m.putInt("contract/"+chain,1);m.putLong("target/"+chain,target.asLong());
        showContract(p,m,chain);return true;
    }
    public static void journal(ServerPlayer p) {
        if(!SixtySeconds.isOcean(p.serverLevel())) return;
        var m=memory(p.serverLevel(),OceanEventDirector.teamKey(p));
        p.displayClientMessage(Component.translatable("sea.voyage.journal"),false);
        for(String chain:List.of("rescue","research","trade")) showContract(p,m,chain);
        p.displayClientMessage(Component.translatable("sea.voyage.relationships",m.getInt("rescueBond"),m.getInt("research"),m.getInt("tradeTrust")),false);
        OceanTitanInvestigation.show(p);
    }
    private static void showContract(ServerPlayer p,CompoundTag m,String chain) {
        int state=m.getInt("contract/"+chain);var target=BlockPos.of(m.getLong("target/"+chain));
        p.displayClientMessage(Component.translatable("sea.voyage.contract",Component.translatable("sea.voyage.chain."+chain),
                Component.translatable("sea.voyage.state."+state),state==0?"—":target.getX()+", "+target.getY()+", "+target.getZ()),false);
    }
    public static boolean resolveChoice(ServerPlayer p,String id,int option) {
        if(!SixtySeconds.isOcean(p.serverLevel())) return false;
        var m=memory(p.serverLevel(),OceanEventDirector.teamKey(p));
        int day=EncounterState.data(p.serverLevel()).dayNumber;
        if(option!=1) {
            OceanEventGameplay.give(p,new ItemStack(ModItems.SIXTY_SECONDS_SCRAP,2));
            p.displayClientMessage(Component.translatable("sea.voyage.declined"),false);return true;
        }
        String chain=switch(id) {case "ocean_rescue_return","ocean_missing_crew"->"rescue";case "ocean_ruin_research","ocean_species_survey"->"research";case "ocean_harbor_contract","ocean_pirate_routes"->"trade";default->"";};
        if(!chain.isEmpty()) {
            if(m.getInt("contract/"+chain)==0) {
                // Verify a real target before taking supplies. Missing knowledge has an immediate alternative reward.
                int event=chain.equals("research")?67:chain.equals("rescue")?24:74;
                if(SixtySecondsIslands.informationTarget(p.serverLevel(),p.blockPosition(),event)==null) {
                    OceanEventGameplay.give(p,new ItemStack(chain.equals("research")?ModItems.FILTER_MEMBRANE.get():ModItems.SIXTY_SECONDS_MEDICINE,2));
                    p.displayClientMessage(Component.translatable("sea.voyage.alternative"),false);return true;
                }
                if(!pay(p,ModItems.SIXTY_SECONDS_CANNED_FOOD,1)) return false;
                openContract(p,chain,event);
            } else {
                if(!pay(p,ModItems.SIXTY_SECONDS_SCRAP,4)) return false;
                OceanEventGameplay.give(p,new ItemStack(chain.equals("research")?ModItems.FILTER_MEMBRANE.get():ModItems.SIXTY_SECONDS_ELECTRONICS,2));
            }
            String relationship=chain.equals("rescue")?"rescueBond":chain.equals("research")?"research":"tradeTrust";
            m.putInt(relationship,Math.min(20,m.getInt(relationship)+1));
        } else {
            if(!pay(p,ModItems.SIXTY_SECONDS_SCRAP,4)) return false;
            if(id.equals("ocean_filter_cache")) OceanEventGameplay.give(p,new ItemStack(ModItems.FILTER_MEMBRANE.get(),3));
            else {
                var stats=net.exmo.sixty_seconds.component.SixtySecondsStatsComponent.KEY.get(p);
                stats.sanity=OceanEventGameplay.restoreStat(stats.sanity,stats.sanityMax,8);stats.sync();
                OceanEventGameplay.give(p,new ItemStack(ModItems.SIXTY_SECONDS_DUCT_TAPE,2));
            }
        }
        remember(m,"choice/"+id,day);
        p.displayClientMessage(Component.translatable("sea.voyage.accepted"),false);return true;
    }
    private static boolean pay(ServerPlayer p,Item item,int count) {
        int available=0;for(var stack:p.getInventory().items) if(stack.is(item)) available+=stack.getCount();
        if(available<count) {p.displayClientMessage(Component.translatable("sea.voyage.cost",count,item.getDescription()),true);return false;}
        for(var stack:p.getInventory().items) if(stack.is(item) && count>0) {int n=Math.min(count,stack.getCount());stack.shrink(n);count-=n;}
        return true;
    }
    public static void choiceOutcome(ServerPlayer p,String event) {
        if(!SixtySeconds.isOcean(p.serverLevel())) return;
        note(p,"choice/"+event);
        if(Set.of("begging_survivor","share_meds","wandering_doctor","missing_search","flare_signal").contains(event)) {
            note(p,"rescue_success");var m=memory(p.serverLevel(),OceanEventDirector.teamKey(p));m.putInt("rescueBond",Math.min(20,m.getInt("rescueBond")+1));
        }
        if(Set.of("map_fragment","radio_tower","blackmarket_info","found_radio").contains(event)) note(p,"structure");
        if(Set.of("trade_caravan","barter_stranger","scrap_dealer").contains(event)) note(p,"island");
    }
    public static boolean firstObservation(ServerPlayer p,int species) {
        var m=memory(p.serverLevel(),OceanEventDirector.teamKey(p));String key="species/"+species;
        if(m.getBoolean(key)) return false;m.putBoolean(key,true);
        note(p,"observed");m.putInt("research",Math.min(20,m.getInt("research")+1));return true;
    }
    public static void tick(ServerLevel level) {
        if(!SixtySeconds.isOcean(level) || !EncounterState.playing(level) || level.getGameTime()%20!=0) return;
        for(var p:level.players()) {
            if(!SixtySecondsMonsterEntity.isValidPrey(p)) continue;
            SixtySecondsIslands.recordStructureVisit(p);
            var m=memory(level,OceanEventDirector.teamKey(p));
            for(String chain:List.of("rescue","research","trade")) {
                if(m.getInt("contract/"+chain)!=1) continue;
                var target=BlockPos.of(m.getLong("target/"+chain));
                if(!target.closerToCenterThan(p.position(),12)) continue;
                if(chain.equals("research") && !OceanEquipment.diving(p)) {
                    if(level.getGameTime()%200==0) p.displayClientMessage(Component.translatable("sea.voyage.need_diving"),true);continue;
                }
                m.putInt("contract/"+chain,2); // Before delivery: no repeat claims or lost mission-item dependency.
                Item reward=chain.equals("research")?ModItems.SIXTY_SECONDS_BLUEPRINT:chain.equals("rescue")?ModItems.SIXTY_SECONDS_MEDICINE:ModItems.SIXTY_SECONDS_ELECTRONICS;
                OceanEventGameplay.give(p,new ItemStack(reward,chain.equals("research")?1:3));
                p.displayClientMessage(Component.translatable("sea.voyage.completed",Component.translatable("sea.voyage.chain."+chain)),false);
            }
        }
    }
}
