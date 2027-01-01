package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.content.entity.*;
import net.exmo.sixty_seconds.entity.OceanEventVesselEntity;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;

/** Explicit capabilities; a roof is never equivalent to a sealed filter or radiation shield. */
public final class OceanWeatherProtection {
    private OceanWeatherProtection() {}
    public record Exposure(boolean rain,boolean impact,boolean sun,boolean filter,boolean sealed,
                           boolean warm,boolean insulated,boolean anchored,boolean shielded,boolean refuge) {}
    public static boolean carries(ServerPlayer p,net.minecraft.world.item.Item i) {return p.getMainHandItem().is(i)||p.getOffhandItem().is(i);}
    public static Exposure sample(ServerLevel l,ServerPlayer p,net.minecraft.nbt.CompoundTag event) {
        boolean roof=!l.canSeeSky(p.blockPosition().above()),refuge=false;
        if(event.hasUUID("shelter") && l.getEntity(event.getUUID("shelter")) instanceof OceanEventVesselEntity raft)
            refuge=Math.abs(p.getY()-raft.getY())<3 && p.distanceToSqr(raft)<3.5*3.5;
        Entity vehicle=p.getRootVehicle();
        boolean canopy=vehicle!=p && vehicle.getPersistentData().getBoolean("60sCanopy");
        boolean closed=vehicle instanceof SixtySecondsRvEntity rv && rv.weatherHatchClosed();
        boolean interior=vehicle instanceof SixtySecondsRvEntity rv && (rv.seatOccupant(0)==p.getId() || rv.seatOccupant(1)==p.getId());
        boolean filtered=vehicle instanceof SixtySecondsRvEntity rv && rv.hasPart(SixtySecondsRvPart.SEALED_FILTER_CABIN) && closed && interior;
        boolean shield=vehicle instanceof SixtySecondsRvEntity rv && rv.hasPart(SixtySecondsRvPart.SHIELDED_CABIN) && closed && interior;
        boolean warm=vehicle instanceof SixtySecondsRvEntity rv && rv.hasPart(SixtySecondsRvPart.THERMAL_CABIN) && closed && interior;
        boolean insulated=vehicle instanceof SixtySecondsRvEntity rv && rv.hasPart(SixtySecondsRvPart.INSULATED_CABIN) && closed && interior;
        boolean mask=p.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SIXTY_SECONDS_GAS_MASK);
        boolean anchor=vehicle!=p && vehicle.getPersistentData().contains("60sAnchorAt");
        return new Exposure(roof||canopy||refuge,roof||refuge,roof||canopy||refuge,filtered||mask||refuge||OceanEquipment.hazmat(p),
                filtered||refuge||OceanEquipment.hybrid(p),warm||refuge||carries(p,ModItems.SEA_WARM_WRAP.get()),
                insulated||refuge||vehicle.getPersistentData().getBoolean("60sGrounded")||carries(p,ModItems.SEA_GROUNDING_KIT.get()),anchor||refuge,shield||refuge,refuge);
    }
    public static boolean protects(String profile,Exposure e) {
        return switch(profile) {
            case "regional_waterspout","regional_hail"->e.impact() || e.sealed() || e.refuge();
            case "regional_gale","regional_squall_line"->e.impact() || e.anchored() || e.sealed() || e.refuge();
            case "regional_rainstorm"->e.rain() || e.sealed() || e.refuge();
            case "regional_thunderzone"->e.impact() || e.insulated() || e.sealed() || e.refuge();
            case "regional_whirlpool"->e.anchored() || e.sealed() || e.refuge();
            case "regional_drift_ice"->e.warm() || e.sealed() || e.refuge();
            case "regional_geothermal_steam"->e.sun() || e.warm() || e.sealed() || e.refuge();
            case "regional_ashfall"->e.filter() || e.sealed() || e.refuge();
            case "salt_squall" -> e.rain() || e.sealed();
            case "oil_vapor","smog","acid_fog","spore_fog","toxic_spore","ash_fall","ember_storm" -> e.filter();
            case "ferro_magnetic_squall","electromagnetic_storm","blood_moon","blackout_dome","echo_rain","radiation_leak" -> e.shielded() || e.refuge();
            case "static_sea_fog","thunderstorm","spark_rain" -> e.insulated();
            case "rime_sea_fog","cold_snap","frost_rain" -> e.warm();
            case "countercurrent_gust","tidal_surge" -> e.anchored();
            case "brine_steam_veil","heat_wave","solar_flare" -> e.sun() || e.warm();
            case "crystal_storm","hail" -> e.impact();
            default -> profile.endsWith("rain") ? e.rain() : e.refuge();
        };
    }
    /** Sneak use installs real equipment. Empty-hand RV use still opens its console. */
    public static boolean install(ServerPlayer p,Entity target) {
        if(!net.exmo.sixty_seconds.SixtySeconds.isOcean(p.serverLevel())) return false;
        if(!p.isShiftKeyDown() || p.distanceToSqr(target)>36) return false;
        if(!(target instanceof net.minecraft.world.entity.vehicle.Boat || target instanceof SixtySecondsVehicleEntity)) return false;
        if(target instanceof SixtySecondsRvEntity rv && !rv.canUse(p)) return false;
        if(target instanceof OceanEventVesselEntity ev && ev.raider()) return false;
        var held=p.getMainHandItem(); var tag=target.getPersistentData();
        if(held.is(ModItems.SEA_CANOPY.get())) {
            if(!tag.getBoolean("60sCanopy")) {held.shrink(1);tag.putBoolean("60sCanopy",true);}
        } else if(held.is(ModItems.SEA_ANCHOR.get())) {
            if(tag.contains("60sAnchorAt")) {tag.remove("60sAnchorAt");OceanEventGameplay.give(p,new net.minecraft.world.item.ItemStack(ModItems.SEA_ANCHOR.get()));}
            else {held.shrink(1);tag.putLong("60sAnchorAt",target.blockPosition().asLong());}
        } else if(held.is(ModItems.SEA_GROUNDING_KIT.get())) {
            if(!tag.getBoolean("60sGrounded")) {held.shrink(1);tag.putBoolean("60sGrounded",true);}
        } else if(held.isEmpty() && !(target instanceof SixtySecondsRvEntity) && tag.contains("60sAnchorAt")) {tag.remove("60sAnchorAt");OceanEventGameplay.give(p,new net.minecraft.world.item.ItemStack(ModItems.SEA_ANCHOR.get()));}
        else if(held.isEmpty() && target instanceof OceanEventVesselEntity vessel && tag.hasUUID("60sTowOwner")) vessel.detachTow();
        else return false;
        p.displayClientMessage(Component.translatable("sea.play.mount_state",tag.getBoolean("60sCanopy"),tag.contains("60sAnchorAt"),target instanceof SixtySecondsRvEntity rv && rv.weatherHatchClosed()),true);
        return true;
    }
    public static void tickMount(Entity e) {
        if(e.level().dimension()!=net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION) return;
        if(e.level().isClientSide() || !e.getPersistentData().contains("60sAnchorAt")) return;
        Vec3 at=Vec3.atCenterOf(BlockPos.of(e.getPersistentData().getLong("60sAnchorAt")));
        if(e.position().subtract(at).horizontalDistanceSqr()>16) {e.getPersistentData().remove("60sAnchorAt");return;}
        Vec3 velocity=e.getDeltaMovement();
        e.setDeltaMovement(velocity.x*.15,velocity.y,velocity.z*.15);
    }
}
