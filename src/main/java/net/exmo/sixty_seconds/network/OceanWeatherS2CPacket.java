package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OceanWeatherS2CPacket(String profile,int theme,double x,double y,double z,int radius,int remaining,boolean sheltered,String dimension,long signalClock,int realSource) implements CustomPacketPayload {
    public OceanWeatherS2CPacket(String profile,int theme,double x,double y,double z,int radius,int remaining,boolean sheltered,String dimension) {
        this(profile,theme,x,y,z,radius,remaining,sheltered,dimension,0,-1);
    }
    public static final Type<OceanWeatherS2CPacket> TYPE=new Type<>(SixtySeconds.id("sea_weather"));
    public static final StreamCodec<RegistryFriendlyByteBuf,OceanWeatherS2CPacket> CODEC=StreamCodec.ofMember(
            (p,b)->{b.writeUtf(p.profile,64);b.writeInt(p.theme);b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);b.writeVarInt(p.radius);b.writeVarInt(p.remaining);b.writeBoolean(p.sheltered);b.writeUtf(p.dimension,256);b.writeLong(p.signalClock);b.writeVarInt(p.realSource);},
            b->new OceanWeatherS2CPacket(b.readUtf(64),b.readInt(),b.readDouble(),b.readDouble(),b.readDouble(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readUtf(256),b.readLong(),b.readVarInt()));
    public Type<? extends CustomPacketPayload> type() {return TYPE;}
}
