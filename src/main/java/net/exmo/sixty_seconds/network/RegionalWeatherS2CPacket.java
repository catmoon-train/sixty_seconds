package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.*;

/** A dimension-scoped complete list, including distant regions for the navigation radar. */
public record RegionalWeatherS2CPacket(String dimension,boolean paused,List<RegionalWeatherRegion> regions) implements CustomPacketPayload {
    public static final int MAX_REGIONS=4;
    public RegionalWeatherS2CPacket {
        if(dimension==null || dimension.length()>256 || regions.size()>MAX_REGIONS) throw new IllegalArgumentException("Regional list");
        regions=List.copyOf(regions);
        if(regions.stream().map(RegionalWeatherRegion::id).distinct().count()!=regions.size()) throw new IllegalArgumentException("Duplicate regional id");
    }
    public static final Type<RegionalWeatherS2CPacket> TYPE=new Type<>(SixtySeconds.id("regional_weather"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RegionalWeatherS2CPacket> CODEC=StreamCodec.ofMember((p,b)->{
        b.writeUtf(p.dimension,256);b.writeBoolean(p.paused);b.writeVarInt(p.regions.size());
        for(var r:p.regions) {
            b.writeVarInt(r.id());b.writeByte(r.type().ordinal());b.writeDouble(r.x());b.writeDouble(r.y());b.writeDouble(r.z());
            b.writeFloat(r.radius());b.writeVarInt(r.age());b.writeVarInt(r.life());b.writeVarInt(r.warning());b.writeInt(r.seed());
            b.writeFloat(r.vx());b.writeFloat(r.vz());b.writeFloat(r.peak());b.writeBoolean(r.sheltered());b.writeBoolean(r.suppressed());
        }
    },b->{
        String dimension=b.readUtf(256);boolean paused=b.readBoolean();int count=b.readVarInt();
        if(count<0 || count>MAX_REGIONS) throw new IllegalArgumentException("Regional count");
        var list=new ArrayList<RegionalWeatherRegion>(count);
        for(int i=0;i<count;i++) {
            int id=b.readVarInt(),type=b.readUnsignedByte();
            if(type>=RegionalWeatherType.values().length) throw new IllegalArgumentException("Regional type");
            list.add(new RegionalWeatherRegion(id,RegionalWeatherType.values()[type],b.readDouble(),b.readDouble(),b.readDouble(),b.readFloat(),
                    b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readInt(),b.readFloat(),b.readFloat(),b.readFloat(),b.readBoolean(),b.readBoolean()));
        }
        return new RegionalWeatherS2CPacket(dimension,paused,list);
    });
    public Type<? extends CustomPacketPayload> type() {return TYPE;}
}
