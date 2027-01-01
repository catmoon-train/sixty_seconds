package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.entity.*;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.*;
import java.util.*;

/** Optional, prepared challenges use a real surveyed seabed site and the normal safe-spawn checks. */
public final class OceanTitanInvestigation {
    private OceanTitanInvestigation() {}
    public static void show(ServerPlayer p) {
        if(!eligible(p)) return;
        p.displayClientMessage(Component.translatable("sea.challenge.offer"),false);
        for(var v:OceanTitanEntity.Variant.values()) p.displayClientMessage(Component.literal("[")
                .append(Component.translatable(v.nameKey())).append("]").withStyle(s->s.withColor(net.minecraft.ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/60s island investigate "+v.id))),false);
        var m=OceanVoyageProgress.memory(p.serverLevel(),OceanEventDirector.teamKey(p));
        if(m.getInt("titanInvestigation")>0) {
            var at=BlockPos.of(m.getLong("titanSite"));p.displayClientMessage(Component.translatable("sea.challenge.site",at.getX(),at.getZ()),false);
            p.displayClientMessage(Component.translatable("sea.challenge.accept").withStyle(s->s.withColor(net.minecraft.ChatFormatting.GOLD)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/60s island challenge"))),false);
        }
    }
    private static boolean eligible(ServerPlayer p) {
        return SixtySeconds.isOcean(p.serverLevel()) && EncounterState.playing(p.serverLevel()) && SixtySecondsMonsterEntity.isValidPrey(p);
    }
    public static int investigate(ServerPlayer p,int species) {
        if(!eligible(p)) return 0;
        var m=OceanVoyageProgress.memory(p.serverLevel(),OceanEventDirector.teamKey(p));
        if(m.getInt("titanInvestigation")>=2) {p.displayClientMessage(Component.translatable("sea.challenge.once"),false);return 0;}
        if(m.getInt("titanInvestigation")==0) {
            var site=SixtySecondsIslands.informationTarget(p.serverLevel(),p.blockPosition(),67);
            if(site==null) {p.displayClientMessage(Component.translatable("sea.voyage.no_target"),false);return 0;}
            m.putLong("titanSite",site.asLong());m.putInt("titanInvestigation",1);
        }
        m.putInt("titanSpecies",Math.clamp(species,0,9));show(p);return 1;
    }
    public static int challenge(ServerPlayer p) {
        if(!eligible(p) || RoundTimeStop.paused(p.serverLevel())) return 0;
        var l=p.serverLevel();var rules=EncounterState.rules(l);var day=EncounterState.data(l).dayNumber;
        var m=OceanVoyageProgress.memory(l,OceanEventDirector.teamKey(p));
        if(m.getInt("titanInvestigation")!=1 || day<=3 || !rules.pve() || !rules.ocean() || !OceanEquipment.diving(p)
                || !OceanPopulation.loadedBosses(l).isEmpty() || OceanEventWeather.globalHazard(l) || !OceanEventDirector.active(l).isEmpty()) {
            p.displayClientMessage(Component.translatable("sea.challenge.preparation"),false);return 0;
        }
        var site=BlockPos.of(m.getLong("titanSite"));
        if(!site.closerToCenterThan(p.position(),96)) {p.displayClientMessage(Component.translatable("sea.challenge.site",site.getX(),site.getZ()),false);return 0;}
        if(!has(p,ModItems.SIXTY_SECONDS_SCRAP,6) || !has(p,ModItems.SIXTY_SECONDS_CANNED_FOOD,2)) {p.displayClientMessage(Component.translatable("sea.challenge.cost"),false);return 0;}
        String slot="titan/"+l.dimension().location();
        var book=EncounterState.book(l);
        if(book.hasUUID(slot) && l.getEntity(book.getUUID(slot))==null) {
            // Natural ocean actors expire on day change. Preserve an unloaded actor's current-day slot.
            if(!book.contains(slot+"/day") && !book.contains(slot+"/observedDay")) book.putInt(slot+"/observedDay",day);
            int ownedDay=book.contains(slot+"/day")?book.getInt(slot+"/day"):book.getInt(slot+"/observedDay");
            if(ownedDay>=day) {p.displayClientMessage(Component.translatable("sea.challenge.occupied"),false);return 0;}
            book.remove(slot);book.remove(slot+"/day");book.remove(slot+"/observedDay");
        }
        if(l.getGameTime()<m.getLong("titanRetry")) return 0;m.putLong("titanRetry",l.getGameTime()+200);
        if(!AiWorkBudget.take(l,TickWorkBudget.Work.SUMMON)) return 0;
        var species=OceanTitanEntity.Variant.byId(m.getInt("titanSpecies"));
        int sea=OceanGeneration.of(l).seaY();
        for(int i=0;i<12;i++) {
            double angle=i*Math.PI/6;var at=BlockPos.containing(site.getX()+Math.cos(angle)*36,sea-18,site.getZ()+Math.sin(angle)*36);
            if(!l.hasChunksAt(at.offset(-12,-12,-12),at.offset(12,12,12))) continue;
            var boss=OceanCreatureSpawner.spawnTitan(l,at,species,1,true);if(boss==null) continue;
            OceanEventGameplay.consume(p,ModItems.SIXTY_SECONDS_SCRAP,6);OceanEventGameplay.consume(p,ModItems.SIXTY_SECONDS_CANNED_FOOD,2);
            m.putInt("titanInvestigation",2);m.putUUID("titanChallenge",boss.getUUID());
            boss.getPersistentData().putBoolean("60sOptionalChallenge",true);
            return 1;
        }
        p.displayClientMessage(Component.translatable("sea.challenge.safe_water"),false);return 0;
    }
    private static boolean has(ServerPlayer p,net.minecraft.world.item.Item item,int count) {
        int have=0;for(var stack:p.getInventory().items) if(stack.is(item)) have+=stack.getCount();return have>=count;
    }
}
