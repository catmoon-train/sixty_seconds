package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.island.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Exposure is sampled from the actual water blocks occupied by the player. */
public final class OceanPollutionSystem {
    private static final String POLLUTION_EFFECT_TAG = "60sPollutionEffect";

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
            tag.remove("60sWaterRegion");
            clearPollutionEffect(player,tag);
            return;
        }

        BlockPos bodyPos=player.blockPosition();
        BlockPos eyePos=BlockPos.containing(player.getEyePosition());
        boolean bodyInWater=level.getFluidState(bodyPos).is(FluidTags.WATER);
        boolean eyeInWater=level.getFluidState(eyePos).is(FluidTags.WATER);
        WaterPollution type=selectContactPollution(bodyInWater, pollutionAt(level,bodyPos), eyeInWater, pollutionAt(level,eyePos));
        String region=type==null ? "" : type.id();
        if(!region.equals(tag.getString("60sWaterRegion"))) {
            tag.putString("60sWaterRegion",region);
            if(!region.isEmpty()) player.displayClientMessage(Component.translatable("message.sixty_seconds.pollution.enter",
                    Component.translatable(type.translation())),true);
        }
        if(type==null) {
            clearPollutionEffect(player,tag);
            return;
        }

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
                case ACID,BLEEDING -> stats.health=Math.max(1,stats.health-1);
                default -> {}
            }
            stats.sync();
        }

        Holder<MobEffect> effect=effectFor(type.hazard);
        if(suit || effect==null) {
            clearPollutionEffect(player,tag);
        } else if(now%40==0) {
            applyPollutionEffect(player,tag,effect,type.dose>=4?1:0);
        }
        if(suit) return;
        if(type.hazard==WaterPollution.Hazard.SUFFOCATION && now%100==0) player.setAirSupply(Math.max(0,player.getAirSupply()-15));
        if(type.hazard==WaterPollution.Hazard.COLD) player.setTicksFrozen(Math.min(130,player.getTicksFrozen()+15));
    }

    private static WaterPollution pollutionAt(ServerLevel level,BlockPos pos) {
        return level.getFluidState(pos).is(FluidTags.WATER) ? WaterPollution.fromBiome(level.getBiome(pos)) : null;
    }

    static WaterPollution selectContactPollution(boolean bodyInWater,WaterPollution bodyType,
                                                  boolean eyeInWater,WaterPollution eyeType) {
        if(eyeInWater && eyeType!=null) return eyeType;
        if(bodyInWater && bodyType!=null) return bodyType;
        return null;
    }

    private static Holder<MobEffect> effectFor(WaterPollution.Hazard hazard) {
        return switch(hazard) {
            case RADIATION,DISEASE,POISON -> MobEffects.POISON;
            case SUFFOCATION,WEAKNESS -> MobEffects.WEAKNESS;
            case NAUSEA,TREMOR -> MobEffects.CONFUSION;
            case FATIGUE -> MobEffects.DIG_SLOWDOWN;
            case DARKNESS,DREAD -> MobEffects.DARKNESS;
            case COLD,SLOWNESS -> MobEffects.MOVEMENT_SLOWDOWN;
            case HUNGER -> MobEffects.HUNGER;
            default -> null;
        };
    }

    private static void applyPollutionEffect(ServerPlayer player,net.minecraft.nbt.CompoundTag tag,
                                             Holder<MobEffect> effect,int amplifier) {
        String id=BuiltInRegistries.MOB_EFFECT.getKey(effect.value()).toString();
        String owned=tag.getString(POLLUTION_EFFECT_TAG);
        if(!owned.isEmpty() && !owned.equals(id)) clearPollutionEffect(player,tag);
        if(id.equals(tag.getString(POLLUTION_EFFECT_TAG))) {
            player.addEffect(new MobEffectInstance(effect,65,amplifier,true,false,true));
        } else if(!player.hasEffect(effect) && player.addEffect(new MobEffectInstance(effect,65,amplifier,true,false,true))) {
            // Do not claim an effect that was already supplied by another source.
            tag.putString(POLLUTION_EFFECT_TAG,id);
        }
    }

    private static void clearPollutionEffect(ServerPlayer player,net.minecraft.nbt.CompoundTag tag) {
        String id=tag.getString(POLLUTION_EFFECT_TAG);
        if(id.isEmpty()) return;
        Holder<MobEffect> effect=switch(id) {
            case "minecraft:poison" -> MobEffects.POISON;
            case "minecraft:weakness" -> MobEffects.WEAKNESS;
            case "minecraft:nausea" -> MobEffects.CONFUSION;
            case "minecraft:mining_fatigue" -> MobEffects.DIG_SLOWDOWN;
            case "minecraft:darkness" -> MobEffects.DARKNESS;
            case "minecraft:slowness" -> MobEffects.MOVEMENT_SLOWDOWN;
            case "minecraft:hunger" -> MobEffects.HUNGER;
            default -> null;
        };
        if(effect!=null) player.removeEffect(effect);
        tag.remove(POLLUTION_EFFECT_TAG);
    }
}