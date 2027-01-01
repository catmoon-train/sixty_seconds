package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;

/** Exposure comes from the saved biome, so server effects and vanilla water tint agree. */
public final class OceanPollutionSystem {
    private OceanPollutionSystem() {}
    public static boolean protectedBySuit(ServerPlayer player) {
        return OceanEquipment.hazmat(player);
    }
    public static double nuclearMultiplier(ServerPlayer player) {
        if(protectedBySuit(player) || player.level().dimension()!=SixtySeconds.OCEAN_DIMENSION) return 1;
        var island=SixtySecondsIslands.owner(player.serverLevel(),player.blockPosition());
        return island!=null && island.type==SixtySecondsIsland.Type.NUCLEAR && island.isOnIsland(player.blockPosition()) ? 2.5 : 1;
    }
    public static void landed(ServerPlayer player,SixtySecondsIsland island) {
        if(island.type!=SixtySecondsIsland.Type.NUCLEAR || protectedBySuit(player)) return;
        String key="60sRadiationWarned/"+island.seed+"/"+island.centerX+"/"+island.centerZ;
        if(player.getPersistentData().getBoolean(key)) return;
        player.getPersistentData().putBoolean(key,true);
        player.displayClientMessage(Component.translatable("message.sixty_seconds.nuclear.warning"),true);
    }
    public static void tick(ServerPlayer player,SixtySecondsStatsComponent stats) {
        var level=player.serverLevel(); var tag=player.getPersistentData();
        if(player.isCreative() || player.isSpectator() || level.dimension()!=SixtySeconds.OCEAN_DIMENSION || !EncounterState.playing(level)) {
            tag.remove("60sWaterRegion");return;
        }
        BlockPos at=player.blockPosition();
        boolean wet=level.getFluidState(at).is(FluidTags.WATER) || level.getFluidState(BlockPos.containing(player.getEyePosition())).is(FluidTags.WATER);
        var type=WaterPollution.fromBiome(level.getBiome(at));
        // Boat passengers see the same warning as swimmers but are not immersed.
        if(type==null && player.isPassenger()) {
            int sea=OceanGeneration.of(level).seaY();
            if(Math.abs(player.getY()-sea)<5) type=WaterPollution.fromBiome(level.getBiome(at.atY(sea-2)));
        }
        String region=type==null || !wet && !player.isPassenger() ? "" : type.id();
        if(!region.equals(tag.getString("60sWaterRegion"))) {
            tag.putString("60sWaterRegion",region);
            if(!region.isEmpty()) player.displayClientMessage(Component.translatable("message.sixty_seconds.pollution.enter",
                    Component.translatable(type.translation())),true);
        }
        if(type==null || !wet) return;
        if(level.getGameTime()%200==0) OceanVoyageProgress.note(player,"polluted");
        long now=level.getGameTime(); boolean suit=protectedBySuit(player);
        if(now%200==0) {
            // One persisted fractional counter prevents relogging or boundary hopping from discarding doses.
            double exact=tag.getDouble("60sWaterDose")+type.dose*(suit?.15:1)*SixtySecondsDifficulty.pollutionMultiplier(SixtySecondsDifficulty.get(level))/6;
            int dose=(int)exact; tag.putDouble("60sWaterDose",exact-dose);
            stats.pollution=Math.min(stats.pollutionMax,stats.pollution+dose);
            if(!suit) switch(type.hazard) {
                case DEHYDRATION,HEAT -> stats.thirst=Math.max(0,stats.thirst-1);
                case HUNGER -> stats.hunger=Math.max(0,stats.hunger-1);
                case DREAD,RADIATION -> stats.sanity=Math.max(0,stats.sanity-1);
                case ACID,BLEEDING -> {
                    stats.health=Math.max(1,stats.health-1);
                }
                default -> {}
            }
            stats.sync();
        }
        if(suit || now%40!=0) return;
        var effect=switch(type.hazard) {
            case RADIATION,DISEASE,POISON -> MobEffects.POISON;
            case SUFFOCATION,WEAKNESS -> MobEffects.WEAKNESS;
            case NAUSEA,TREMOR -> MobEffects.CONFUSION;
            case FATIGUE -> MobEffects.DIG_SLOWDOWN;
            case DARKNESS,DREAD -> MobEffects.DARKNESS;
            case COLD,SLOWNESS -> MobEffects.MOVEMENT_SLOWDOWN;
            case HUNGER -> MobEffects.HUNGER;
            default -> null;
        };
        if(effect!=null) player.addEffect(new MobEffectInstance(effect,65,type.dose>=4?1:0,true,false,true));
        if(type.hazard==WaterPollution.Hazard.SUFFOCATION && now%100==0) player.setAirSupply(Math.max(0,player.getAirSupply()-15));
        if(type.hazard==WaterPollution.Hazard.COLD) player.setTicksFrozen(Math.min(130,player.getTicksFrozen()+15));
    }
}
