package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.weather.RegionalWeatherType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Local warning / cosmetic impact only. A server LightningBolt can still alter copper even when visualOnly. */
public record RegionalWeatherImpactS2CPacket(String dimension,int region,RegionalWeatherType kind,double x,double y,double z,int delay) implements CustomPacketPayload {
    public RegionalWeatherImpactS2CPacket {
        if(dimension==null || dimension.length()>256 || kind==null || !Double.isFinite(x+y+z) || Math.abs(x)>30_000_000
                || Math.abs(z)>30_000_000 || y< -64 || y>1024 || delay<0 || delay>60
                || kind!=RegionalWeatherType.HAIL && kind!=RegionalWeatherType.THUNDERZONE && kind!=RegionalWeatherType.GEOTHERMAL_STEAM)
            throw new IllegalArgumentException("Weather impact");
    }
    public static final Type<RegionalWeatherImpactS2CPacket> TYPE=new Type<>(SixtySeconds.id("regional_impact"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RegionalWeatherImpactS2CPacket> CODEC=StreamCodec.ofMember(
            (p,b)->{b.writeUtf(p.dimension,256);b.writeVarInt(p.region);b.writeVarInt(p.kind.ordinal());b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);b.writeVarInt(p.delay);},
            b->{String dimension=b.readUtf(256);int region=b.readVarInt(),kind=b.readVarInt();if(kind<0 || kind>=RegionalWeatherType.values().length) throw new IllegalArgumentException("Impact kind");
                return new RegionalWeatherImpactS2CPacket(dimension,region,RegionalWeatherType.values()[kind],b.readDouble(),b.readDouble(),b.readDouble(),b.readVarInt());});
    public Type<? extends CustomPacketPayload> type() {return TYPE;}
}
