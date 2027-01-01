package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.entity.OceanEventVesselEntity;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

/** Distinct rescue needs, targeted treatment, bounded bidding and functional utility loads. */
final class OceanEventServices {
    private OceanEventServices() {}
    static String rescueItem(int identity) {
        return switch(Math.floorMod(identity,3)) {
            case 0 -> "sixty_seconds:sixty_seconds_water_small";
            case 1 -> "sixty_seconds:sixty_seconds_bandage";
            default -> "minecraft:paper";
        };
    }
    static String cost(CompoundTag r,OceanEventDefinition d,OceanEventDefinition.Step step) {
        return d.id()==11 && step.operation()==OceanEventDefinition.Operation.RESCUE ? rescueItem(r.getInt("identity")) : step.item();
    }
    static Component detail(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d) {
        var text=Component.empty();
        if(d.id()==11) text.append(Component.translatable("sea.service.rescue."+Math.floorMod(r.getInt("identity"),3)));
        if(d.id()==25) text.append(Component.translatable("sea.service.treatment"));
        if(d.id()==28) text.append(Component.translatable("sea.service.auction",r.getInt("auctionRound"),3,
                Math.max(2,r.getInt("auctionBid")),r.getInt("auctionRival")));
        if(d.id()==32) text.append(Component.translatable("sea.service.loads"));
        if(d.id()==33) {
            long left=Math.max(0,(r.getLong("freeRepairUntil")-OceanEventDirector.clock(l))/20);
            text.append(Component.translatable("sea.service.mooring",left));
        }
        return text;
    }
    record Bid(int round,int bid,int rival,boolean won,boolean ended) {}
    static Bid bid(CompoundTag r,int increment) {
        int round=Math.min(3,r.getInt("auctionRound")+1);
        int offer=Math.max(2,Math.max(r.getInt("auctionBid"),r.getInt("auctionRival")))+Math.clamp(increment,1,2);
        boolean counters=Math.floorMod(r.getInt("seed")+round*17,4)!=0;
        int rival=counters?offer+1:Math.max(0,r.getInt("auctionRival"));
        return new Bid(round,offer,rival,!counters,!counters || round==3);
    }
    static OceanEventGameplay.Result begin(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d,
                                           OceanEventDefinition.Step step,int choice,long now) {
        var op=step.operation();
        if(d.id()==25 && op==OceanEventDefinition.Operation.TRADE) {
            // The consultation is free. Only a successful, targeted treatment is charged.
            r.putInt("step",r.getInt("step")+1);return OceanEventGameplay.Result.HANDLED;
        }
        if(d.id()==25 && op==OceanEventDefinition.Operation.RESCUE) {
            var stats=SixtySecondsStatsComponent.KEY.get(p);
            boolean needed=switch(choice) {case 0 -> stats.health<stats.healthMax;case 1 -> stats.pollution>0;default -> stats.sick;};
            if(!needed) {p.displayClientMessage(Component.translatable("sea.service.no_condition"),true);return OceanEventGameplay.Result.REJECT;}
            if(!OceanEventGameplay.consume(p,ModItems.SIXTY_SECONDS_COIN,2)) return OceanEventGameplay.Result.REJECT;
            if(choice==0) stats.health=Math.min(stats.healthMax,stats.health+20);
            else if(choice==1) {stats.pollution=Math.max(0,stats.pollution-18);p.removeEffect(MobEffects.POISON);}
            else SixtySecondsSicknessSystem.cure(p);
            stats.sync();r.putBoolean("targetedTreatment",true);r.putInt("step",r.getInt("step")+1);
            return OceanEventGameplay.Result.HANDLED;
        }
        if(d.id()==28 && op==OceanEventDefinition.Operation.TRADE) {
            if(r.getInt("auctionRound")>=3 || r.getBoolean("auctionEnded")) return OceanEventGameplay.Result.REJECT;
            if(choice==2) {r.putBoolean("partial",true);r.putBoolean("auctionEnded",true);r.putInt("step",r.getInt("step")+1);return OceanEventGameplay.Result.HANDLED;}
            var result=bid(r,choice+1);
            if(result.won() && !OceanEventGameplay.consume(p,OceanEventGameplay.tradeCurrency(d),result.bid())) {
                p.displayClientMessage(Component.translatable("sea.ui.missing"),true);return OceanEventGameplay.Result.REJECT;
            }
            r.putInt("auctionRound",result.round());r.putInt("auctionBid",result.bid());r.putInt("auctionRival",result.rival());
            if(result.ended()) {
                r.putBoolean("auctionEnded",true);r.putInt("step",r.getInt("step")+1);
                if(result.won()) OceanEventGameplay.give(p,new ItemStack(OceanEventGameplay.offer(r,0),OceanEventGameplay.tradeQuantity(r,0)));
                else r.putBoolean("partial",true);
            }
            return OceanEventGameplay.Result.HANDLED;
        }
        if(d.id()==32 && op==OceanEventDefinition.Operation.CHOOSE) {
            if(!r.getBoolean("powered")) return OceanEventGameplay.Result.REJECT;
            r.putInt("powerLoad",choice);r.putInt("choice",choice);r.putInt("step",r.getInt("step")+1);
            var main=OceanEventGameplay.primary(l,r);
            if(main instanceof OceanEventVesselEntity vessel) vessel.setMechanismOffset((choice+1)*.5F);
            if(choice==0) r.putLong("workLightsUntil",now+1200);
            else if(choice==1) {
                OceanEventGameplay.give(p,new ItemStack(ModItems.SIXTY_SECONDS_WATER_SMALL,2));
                OceanEventGameplay.give(p,new ItemStack(ModItems.SIXTY_SECONDS_CANNED_FOOD,2));
            } else {
                if(main instanceof OceanEventVesselEntity vessel) vessel.repairEngine(20);
                r.putInt("pressure",0);p.displayClientMessage(Component.translatable("sea.service.selftest"),false);
            }
            return OceanEventGameplay.Result.HANDLED;
        }
        return OceanEventGameplay.Result.CONTINUE;
    }
    static void complete(ServerLevel l,ServerPlayer p,CompoundTag r,OceanEventDefinition d,OceanEventDefinition.Step step,long now) {
        if(d.id()==33 && step.operation()==OceanEventDefinition.Operation.VALVE) {
            releaseMooring(r,now);
            var boat=mooredBoat(l,r);
            if(boat!=null) {boat.getPersistentData().remove("60sAnchorAt");boat.detachTow();boat.setMechanismOffset(1);}
        }
    }
    static boolean releaseMooring(CompoundTag r,long now) {
        if(r.getBoolean("mooringReleased")) return false;
        r.putBoolean("mooringReleased",true);r.putLong("freeRepairUntil",now+1200);return true;
    }
    private static OceanEventVesselEntity mooredBoat(ServerLevel l,CompoundTag r) {
        var entities=r.getCompound("entities");
        for(String key:entities.getAllKeys())
            if(l.getEntity(entities.getUUID(key)) instanceof OceanEventVesselEntity boat && boat.node()==1) return boat;
        return null;
    }
    static boolean repairMooring(ServerLevel l,ServerPlayer p,CompoundTag r,long now) {
        String key="mooringRepaired/"+OceanEventDirector.teamKey(p);
        if(now>=r.getLong("freeRepairUntil") || r.getBoolean(key)) return false;
        var vehicle=OceanEventGameplay.vehicle(l,p);
        if(vehicle==null || vehicle.vehicleHealth()>=vehicle.maxVehicleHealth()) return false;
        vehicle.setVehicleHealth(Math.min(vehicle.maxVehicleHealth(),vehicle.vehicleHealth()+24));r.putBoolean(key,true);
        return true;
    }
    static void tick(ServerLevel l,CompoundTag r,java.util.List<ServerPlayer> people,long now) {
        if(r.getInt("type")==33) {
            var boat=mooredBoat(l,r);
            if(boat!=null) {
                if(r.getBoolean("mooringReleased")) {
                    boat.getPersistentData().remove("60sAnchorAt");
                    boat.moveToward(OceanEventGameplay.destination(r),.04);
                } else boat.getPersistentData().putLong("60sAnchorAt",boat.blockPosition().asLong());
            }
        }
        if(now<r.getLong("workLightsUntil")) {
            var source=OceanEventGameplay.primary(l,r);if(source==null) return;
            for(var player:people) if(player.distanceToSqr(source)<24*24)
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,100,0,true,false,true));
            if(AiWorkBudget.take(l,TickWorkBudget.Work.PARTICLE_PACKET)) l.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                    source.getX(),source.getY()+4,source.getZ(),4,2,.2,2,.01);
        }
    }
}
