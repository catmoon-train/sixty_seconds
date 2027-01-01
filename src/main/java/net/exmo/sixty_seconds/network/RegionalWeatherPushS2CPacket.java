package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A server-authorized impulse for a vehicle whose movement is simulated by its driver. */
public record RegionalWeatherPushS2CPacket(int entity,float x,float y,float z,float yaw,float speed,float ceiling,boolean windDriven,int ticks) implements CustomPacketPayload {
    public RegionalWeatherPushS2CPacket(int entity,float x,float y,float z,float yaw,float speed) {this(entity,x,y,z,yaw,speed,32767);}
    public RegionalWeatherPushS2CPacket(int entity,float x,float y,float z,float yaw,float speed,float ceiling) {this(entity,x,y,z,yaw,speed,ceiling,false,12);}
    public RegionalWeatherPushS2CPacket {
        if(!Float.isFinite(x+y+z+yaw+speed+ceiling) || Math.abs(x)>.21 || Math.abs(z)>.21 || Math.abs(y)>.13
                || Math.abs(yaw)>12 || speed<.4 || speed>1 || ceiling< -64 || ceiling>32767 || ticks<1 || ticks>40) throw new IllegalArgumentException("Weather impulse");
    }
    public static final Type<RegionalWeatherPushS2CPacket> TYPE=new Type<>(SixtySeconds.id("regional_push"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RegionalWeatherPushS2CPacket> CODEC=StreamCodec.ofMember(
            (p,b)->{b.writeVarInt(p.entity);b.writeFloat(p.x);b.writeFloat(p.y);b.writeFloat(p.z);b.writeFloat(p.yaw);b.writeFloat(p.speed);b.writeFloat(p.ceiling);b.writeBoolean(p.windDriven);b.writeVarInt(p.ticks);},
            b->new RegionalWeatherPushS2CPacket(b.readVarInt(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readBoolean(),b.readVarInt()));
    public Type<? extends CustomPacketPayload> type() {return TYPE;}
}
